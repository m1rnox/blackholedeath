package com.blackholedeath;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Меню настроек в неоновом стиле (клавиша I). Нажатия обрабатывают обычные кнопки Minecraft,
 * а поверх них рисуется неоновый интерфейс, поэтому всё работает так же надёжно, как стандартные кнопки.
 */
public class SettingsScreen extends Screen {
	private static int tab = 0;
	private static int scroll = 0;
	private static int tabScroll = 0;
	private static final String[] TABS = {"Смерть", "Обводка", "Спина", "Прыжок", "PvP", "Эмоции", "Частицы", "Небо", "Стрелы", "Ножи", "Кирки", "Скин / FPS", "Шейдеры", "Дождь", "Снег", "Сбросить"};
	private static final int KNIFE_TAB = 9;
	private static final int PICK_TAB = 10;
	private static final int SHADER_TAB = 12;
	private static final int RAIN_TAB = 13;
	private static final int SNOW_TAB = 14;
	private static final int RESET_TAB = 15;
	private static final int BLUE = 0xFF6C9CFF;
	private static final int RED = 0xFFFF5470;
	private static final int[] ACCENT = {Neon.CYAN, Neon.MAGENTA, Neon.GREEN, Neon.PURPLE, Neon.ORANGE, Neon.CYAN, Neon.GREEN, Neon.PURPLE, Neon.ORANGE, Neon.CYAN, Neon.ORANGE, Neon.MAGENTA, Neon.PURPLE, BLUE, Neon.CYAN, RED};

	private static final class Item {
		final String label;
		final Supplier<String> value;
		final Supplier<Boolean> toggle;
		final Supplier<Integer> swatch;
		final Runnable action;
		int x, y, w, h;
		String iconId;
		Supplier<Boolean> selFn;

		Item(String label, Supplier<String> value, Supplier<Boolean> toggle, Supplier<Integer> swatch, Runnable action) {
			this.label = label;
			this.value = value;
			this.toggle = toggle;
			this.swatch = swatch;
			this.action = action;
		}
	}

	private final List<Item> items = new ArrayList<>();
	private final List<int[]> tabRects = new ArrayList<>();
	private int px, py, pw, ph, cx0, cy0, cw, ch;
	private int[] doneRect = new int[4], prevRect = new int[4], nextRect = new int[4];
	private int total = 0, shown = 0, perPageNow = 1, tabVis = 99, tabColRight = 0;
	private boolean ensureTab = true;
	private final java.util.Map<String, Float> anim = new java.util.HashMap<>();
	private long openNs = System.nanoTime(), lastNs = System.nanoTime(), rowStartNs = System.nanoTime();
	private float dt = 0.016f;

	public SettingsScreen() {
		super(Component.literal("Настройки эффектов"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		build();
	}

	// ------------------------------------------------------------------ содержимое вкладок

	private static Item choice(String label, Supplier<String> value, Runnable action) {
		return new Item(label, value, null, null, action);
	}

	private static Item toggle(String label, Supplier<Boolean> on, Runnable action) {
		return new Item(label, () -> on.get() ? "ВКЛ" : "ВЫКЛ", on, null, action);
	}

	private static Item color(String label, Supplier<Integer> idx, Supplier<String> name, Runnable action) {
		return new Item(label, name, null, idx, action);
	}

	private static String pct(float v) {
		return Math.round(v * 100) + "%";
	}

	private List<Item> tabItems() {
		List<Item> l = new ArrayList<>();
		if (Settings.vanilla && tab != RESET_TAB && tab != SNOW_TAB) {
			l.add(new Item("Включён режим «Ваниль»: все визуалы и звуки мода выключены.", null, null, null, null));
			l.add(new Item("Ваши настройки сохранены. Они вернутся, как только включите визуалы обратно.", null, null, null, null));
			l.add(choice("Включить визуалы обратно", () -> "ВКЛЮЧИТЬ", () -> {
				Settings.setVanilla(false);
				build();
			}));
			return l;
		}
		switch (tab) {
			case 0 -> {
				l.add(choice("Эффект смерти", () -> Settings.death.label,
						() -> Settings.death = Settings.next(Settings.death, Settings.Death.values())));
				l.add(choice("Для кого", () -> Settings.onlyMyKills ? "только мои убийства" : "все мобы",
						() -> Settings.onlyMyKills = !Settings.onlyMyKills));
				l.add(toggle("Звук", () -> Settings.sound, () -> Settings.sound = !Settings.sound));
				l.add(choice("Чёрная дыра: размер", () -> "x" + Settings.holeScale,
						() -> Settings.holeScale = Settings.next(Settings.holeScale, Settings.SIZES)));
				l.add(choice("Чёрная дыра: затемнение экрана", () -> pct(Settings.darkness),
						() -> Settings.darkness = Settings.next(Settings.darkness, Settings.DARK)));
				l.add(choice("Чёрная дыра: молний", () -> String.valueOf(Settings.bolts),
						() -> Settings.bolts = Settings.next(Settings.bolts, Settings.BOLTS)));
			}
			case 1 -> {
				l.add(toggle("Радужные шляпы на мобах", () -> Settings.hats, () -> Settings.hats = !Settings.hats));
				l.add(toggle("Шляпа на игроке (видна от 3-го лица)", () -> Settings.hatPlayer, () -> Settings.hatPlayer = !Settings.hatPlayer));
				l.add(choice("Вид шляпы", () -> Settings.hatClear ? "прозрачная" : "обычная",
						() -> Settings.hatClear = !Settings.hatClear));
				l.add(choice("Размер шляпы на мобах", () -> "x" + Settings.hatMobSize,
						() -> Settings.hatMobSize = Settings.next(Settings.hatMobSize, Settings.HAT_SIZES)));
				l.add(choice("Размер шляпы на игроке", () -> "x" + Settings.hatPlayerSize,
						() -> Settings.hatPlayerSize = Settings.next(Settings.hatPlayerSize, Settings.HAT_SIZES)));
				l.add(choice("Обводка игрока", () -> Settings.aura.label,
						() -> Settings.aura = Settings.next(Settings.aura, Settings.Aura.values())));
				l.add(color("Цвет обводки", () -> Settings.auraColor, () -> Settings.COLOR_NAMES[Settings.auraColor % Settings.COLOR_NAMES.length],
						() -> Settings.auraColor = (Settings.auraColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Яркость обводки", () -> pct(Settings.auraBright),
						() -> Settings.auraBright = Settings.next(Settings.auraBright, Settings.LEVELS)));
				l.add(choice("Размер обводки", () -> "x" + Settings.auraSize,
						() -> Settings.auraSize = Settings.next(Settings.auraSize, Settings.SIZES)));
			}
			case 2 -> {
				l.add(choice("На спине", () -> Settings.back.label,
						() -> Settings.back = Settings.next(Settings.back, Settings.Back.values())));
				l.add(toggle("Видно от 1-го лица (краем зрения)", () -> Settings.backFirstPerson, () -> Settings.backFirstPerson = !Settings.backFirstPerson));
				l.add(choice("Цвет", () -> Settings.backColor == 0 ? "оригинальный" : Settings.COLOR_NAMES[(Settings.backColor - 1) % Settings.COLOR_NAMES.length],
						() -> Settings.backColor = (Settings.backColor + 1) % (Settings.COLOR_NAMES.length + 1)));
				l.add(choice("Яркость", () -> pct(Settings.backBright),
						() -> Settings.backBright = Settings.next(Settings.backBright, Settings.LEVELS)));
				l.add(choice("Размер", () -> "x" + Settings.backSize,
						() -> Settings.backSize = Settings.next(Settings.backSize, Settings.SIZES)));
			}
			case 3 -> {
				l.add(choice("Круг при приземлении", () -> Settings.jump.label,
						() -> Settings.jump = Settings.next(Settings.jump, Settings.Jump.values())));
				l.add(color("Цвет", () -> Settings.jumpColor, () -> Settings.COLOR_NAMES[Settings.jumpColor % Settings.COLOR_NAMES.length]
								+ (Settings.jump == Settings.Jump.SATAN ? " (сатана - красный)" : ""),
						() -> Settings.jumpColor = (Settings.jumpColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Яркость", () -> pct(Settings.jumpBright),
						() -> Settings.jumpBright = Settings.next(Settings.jumpBright, Settings.LEVELS)));
				l.add(choice("Размер (макс. 1.3 блока)", () -> "x" + Settings.jumpSize,
						() -> Settings.jumpSize = Settings.next(Settings.jumpSize, Settings.SIZES)));
				l.add(choice("Длина следа (сколько кругов остаётся)", () -> Settings.jumpTrail + (Settings.jumpTrail == 1 ? " круг" : " кругов"),
						() -> Settings.jumpTrail = Settings.next(Settings.jumpTrail, Settings.TRAILS)));
			}
			case 4 -> {
				l.add(toggle("Эпичная анимация: убийство булавой с 1 удара", () -> Settings.maceFx, () -> Settings.maceFx = !Settings.maceFx));
				l.add(toggle("Здоровье цели под прицелом", () -> Settings.hpBar, () -> Settings.hpBar = !Settings.hpBar));
				l.add(choice("Размер блока здоровья", () -> Settings.HP_SIZE_NAMES[Settings.hpSize],
						() -> Settings.hpSize = (Settings.hpSize + 1) % 3));
				l.add(choice("Метка при ударе", () -> Settings.mark.label,
						() -> Settings.mark = Settings.next(Settings.mark, Settings.Mark.values())));
				l.add(color("Цвет метки", () -> Settings.markColor, () -> Settings.COLOR_NAMES[Settings.markColor % Settings.COLOR_NAMES.length],
						() -> Settings.markColor = (Settings.markColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Сколько держится метка", () -> Settings.markSeconds + " сек",
						() -> {
							int i = 0;
							for (int k = 0; k < Settings.MARK_SECONDS.length; k++) {
								if (Settings.MARK_SECONDS[k] == Settings.markSeconds) {
									i = k;
								}
							}
							Settings.markSeconds = Settings.MARK_SECONDS[(i + 1) % Settings.MARK_SECONDS.length];
						}));
				l.add(choice("Частицы при ударе", () -> Settings.hitFx.label,
						() -> Settings.hitFx = Settings.next(Settings.hitFx, Settings.HitFx.values())));
				l.add(color("Цвет частиц", () -> Settings.hitFxColor, () -> Settings.COLOR_NAMES[Settings.hitFxColor % Settings.COLOR_NAMES.length],
						() -> Settings.hitFxColor = (Settings.hitFxColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Меч", () -> Settings.glassSword ? "прозрачный (стекло)" : "обычный",
						() -> Settings.glassSword = !Settings.glassSword));
				l.add(choice("Обводка блока: форма", () -> Settings.blockOutline.label,
						() -> Settings.blockOutline = Settings.next(Settings.blockOutline, Settings.BlockOutline.values())));
				l.add(color("Обводка блока: цвет", () -> Settings.blockOutlineColor,
						() -> Settings.COLOR_NAMES[Settings.blockOutlineColor % Settings.COLOR_NAMES.length] + (Settings.blockOutlineColor >= 9 ? " (перелив)" : ""),
						() -> Settings.blockOutlineColor = (Settings.blockOutlineColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Обводка блока: толщина", () -> Settings.WIDTH_NAMES[Settings.outlineWidth],
						() -> Settings.outlineWidth = (Settings.outlineWidth + 1) % 3));
			}
			case 5 -> {
				l.add(new Item("Зажмите B, двиньте мышью, отпустите B. Смотреть танец: F5.", null, null, null, null));
				for (int i = 0; i < Emotes.NAMES.length; i++) {
					final int bit = 1 << i;
					final String nm = Emotes.NAMES[i];
					l.add(toggle("Эмоция: " + nm, () -> (Settings.emoteMask & bit) != 0, () -> Settings.emoteMask ^= bit));
				}
			}
			case 6 -> {
				l.add(choice("Частицы в воздухе", () -> Settings.airFx.label,
						() -> Settings.airFx = Settings.next(Settings.airFx, Settings.AirFx.values())));
				l.add(color("Цвет частиц", () -> Settings.airColor, () -> Settings.COLOR_NAMES[Settings.airColor % Settings.COLOR_NAMES.length],
						() -> Settings.airColor = (Settings.airColor + 1) % Settings.COLOR_NAMES.length));
				l.add(choice("Количество", () -> Settings.AMOUNT_NAMES[Settings.airAmount],
						() -> Settings.airAmount = (Settings.airAmount + 1) % 3));
				l.add(choice("Размер частиц", () -> Settings.AIRSIZE_NAMES[Settings.airSize],
						() -> Settings.airSize = (Settings.airSize + 1) % 3));
				l.add(new Item("Частицы летают вокруг вас в воздухе. При слабом ПК выберите «Мало».", null, null, null, null));
			}
			case 7 -> {
				l.add(toggle("Звёзды (мерцающие)", () -> Settings.skyStars, () -> Settings.skyStars = !Settings.skyStars));
				l.add(toggle("Светящиеся шары (боке)", () -> Settings.skyOrbs, () -> Settings.skyOrbs = !Settings.skyOrbs));
				l.add(toggle("Северное сияние", () -> Settings.skyAurora, () -> Settings.skyAurora = !Settings.skyAurora));
				l.add(toggle("Ленты света", () -> Settings.skyRibbons, () -> Settings.skyRibbons = !Settings.skyRibbons));
				l.add(toggle("Спираль из пикселей", () -> Settings.skySpiral, () -> Settings.skySpiral = !Settings.skySpiral));
				l.add(color("Цвет частиц неба", () -> Settings.skyColor == 0 ? 0 : Settings.skyColor - 1,
						() -> Settings.skyColor == 0 ? "естественный" : Settings.COLOR_NAMES[(Settings.skyColor - 1) % Settings.COLOR_NAMES.length],
						() -> Settings.skyColor = (Settings.skyColor + 1) % (Settings.COLOR_NAMES.length + 1)));
				l.add(choice("Количество", () -> Settings.AMOUNT_NAMES[Settings.skyAmount], () -> Settings.skyAmount = (Settings.skyAmount + 1) % 3));
				l.add(toggle("Метеориты (случайно падают)", () -> Settings.skyMeteors, () -> Settings.skyMeteors = !Settings.skyMeteors));
				l.add(choice("Как часто метеориты", () -> Settings.METEOR_NAMES[Settings.meteorRate], () -> Settings.meteorRate = (Settings.meteorRate + 1) % 3));
			}
			case 8 -> {
				l.add(toggle("Шахед и стрелы (вкл/выкл всё)", () -> Settings.arrowShahed, () -> Settings.arrowShahed = !Settings.arrowShahed));
				l.add(choice("Через сколько секунд шахед сбивает стрелу", () -> Settings.arrowDelay <= 0f ? "не сбивать в полёте" : Settings.arrowDelay + " с",
						() -> Settings.arrowDelay = Settings.next(Settings.arrowDelay, Settings.ARROW_DELAYS)));
				l.add(toggle("Шахед прилетает на место, куда упала стрела", () -> Settings.arrowLanding, () -> Settings.arrowLanding = !Settings.arrowLanding));
			}
			case 9 -> {
				l.add(toggle("Ножи CS2 (вкл/выкл всё)", () -> Settings.knifeOn, () -> Settings.knifeOn = !Settings.knifeOn));
				l.add(choice("Для какого меча выбираем нож", () -> Settings.SWORD_NAMES[Settings.knifeSel],
						() -> Settings.knifeSel = (Settings.knifeSel + 1) % Settings.SWORD_IDS.length));
				l.add(toggle("Руки в первом лице (осмотр: клавиша Z)", () -> Settings.knifeHands, () -> Settings.knifeHands = !Settings.knifeHands));
				l.add(toggle("Звуки ударов ножа (моб / стена / крит)", () -> Settings.knifeHitSounds, () -> Settings.knifeHitSounds = !Settings.knifeHitSounds));
				l.add(toggle("Показывать скорость игрока (под прицелом)", () -> Settings.knifeSpeed, () -> Settings.knifeSpeed = !Settings.knifeSpeed));
				l.add(choice("Единицы скорости", () -> Settings.SPEED_UNITS[Settings.speedUnit],
						() -> Settings.speedUnit = (Settings.speedUnit + 1) % Settings.SPEED_UNITS.length));
				l.add(choice("Размер ножа", () -> "x" + Settings.knifeSize,
						() -> Settings.knifeSize = Settings.next(Settings.knifeSize, Settings.KNIFE_SIZES)));
				Item none = choice("Обычный меч (без ножа)", () -> Settings.knifeMap[Settings.knifeSel].isEmpty() ? "ВЫБРАН" : "",
						() -> Settings.knifeMap[Settings.knifeSel] = "");
				none.selFn = () -> Settings.knifeMap[Settings.knifeSel].isEmpty();
				l.add(none);
				for (Knives.Entry e : Knives.all()) {
					Item it = choice(e.name, () -> Settings.knifeMap[Settings.knifeSel].equals(e.id) ? "ВЫБРАН" : "", () -> {
						Settings.knifeMap[Settings.knifeSel] = e.id;
						Settings.knifeOn = true;
					});
					it.iconId = e.id;
					it.selFn = () -> Settings.knifeMap[Settings.knifeSel].equals(e.id);
					l.add(it);
				}
				if (Knives.all().isEmpty()) {
					l.add(new Item("Файл с ножами не найден (knife_pack.bin).", null, null, null, null));
				}
			}
			case PICK_TAB -> {
				l.add(toggle("Кирки (вкл/выкл всё)", () -> Settings.pickOn, () -> Settings.pickOn = !Settings.pickOn));
				l.add(choice("Для какого топора или кирки выбираем модель", () -> Settings.AXE_NAMES[Settings.pickSel],
						() -> Settings.pickSel = (Settings.pickSel + 1) % Settings.pickMap.length));
				l.add(toggle("Руки в первом лице", () -> Settings.pickHands, () -> Settings.pickHands = !Settings.pickHands));
				l.add(toggle("Звуки кирки (доставание, взмах по воздуху, удар)", () -> Settings.pickSounds, () -> Settings.pickSounds = !Settings.pickSounds));
				l.add(toggle("Звуки ломания Fortnite (каждый блок — следующая запись)", () -> Settings.pickMineSnd, () -> Settings.pickMineSnd = !Settings.pickMineSnd));
				l.add(choice("Громкость звуков ломания по кругу", () -> Math.round(Settings.pickMineVol * 100f) + "%",
						() -> {
							Settings.pickMineVol = Settings.next(Settings.pickMineVol, Settings.MINE_VOLS);
							Sounds.previewMine();
						}));
				l.add(toggle("Круг-мишень на блоке (как в Fortnite)", () -> Settings.pickRing, () -> Settings.pickRing = !Settings.pickRing));
				l.add(choice("Размер круга-мишени", () -> "x" + Settings.pickRingSize,
						() -> Settings.pickRingSize = Settings.next(Settings.pickRingSize, Settings.RING_SIZES)));
				l.add(toggle("Звук ломания только при взгляде на круг", () -> Settings.pickMineRing, () -> Settings.pickMineRing = !Settings.pickMineRing));
				l.add(toggle("Звук удара кирки по блоку (постукивание)", () -> Settings.pickHitSnd, () -> Settings.pickHitSnd = !Settings.pickHitSnd));
				l.add(toggle("Осмотр кирки раз в 50 секунд", () -> Settings.pickInspect, () -> Settings.pickInspect = !Settings.pickInspect));
				l.add(toggle("Анимация убийства как в Fortnite", () -> Settings.pickDeathFx, () -> Settings.pickDeathFx = !Settings.pickDeathFx));
				l.add(choice("Размер кирки", () -> "x" + Settings.pickSize,
						() -> Settings.pickSize = Settings.next(Settings.pickSize, Settings.KNIFE_SIZES)));
				l.add(choice("Скорость доставания", () -> "x" + Settings.pickSpeed,
						() -> Settings.pickSpeed = Settings.next(Settings.pickSpeed, Settings.PICK_SPEEDS)));
				l.add(choice("Скорость удара", () -> "x" + Settings.pickSwingSpeed,
						() -> Settings.pickSwingSpeed = Settings.next(Settings.pickSwingSpeed, Settings.PICK_SPEEDS)));
				l.add(toggle("Отражения мира (небо, солнце, свет)", () -> Settings.pickReflect, () -> Settings.pickReflect = !Settings.pickReflect));
				l.add(choice("Детализация модели", () -> Settings.PICK_DETAIL_NAMES[Settings.pickDetail],
						() -> Settings.pickDetail = (Settings.pickDetail + 1) % Settings.PICK_DETAIL_NAMES.length));
				l.add(choice("Яркость кирки", () -> "x" + Settings.pickBright,
						() -> Settings.pickBright = Settings.next(Settings.pickBright, Settings.PICK_BRIGHTS)));
				Item none = choice("Обычный топор (без кирки)", () -> Settings.pickMap[Settings.pickSel].isEmpty() ? "ВЫБРАН" : "",
						() -> Settings.pickMap[Settings.pickSel] = "");
				none.selFn = () -> Settings.pickMap[Settings.pickSel].isEmpty();
				l.add(none);
				for (int pi = 0; pi < Pickaxes.IDS.length; pi++) {
					final String pid = Pickaxes.IDS[pi];
					Item it = choice(Pickaxes.NAMES[pi] + " | Fortnite", () -> Settings.pickMap[Settings.pickSel].equals(pid) ? "ВЫБРАН" : "", () -> {
						Settings.pickMap[Settings.pickSel] = pid;
						Settings.pickOn = true;
					});
					it.selFn = () -> Settings.pickMap[Settings.pickSel].equals(pid);
					l.add(it);
				}
				l.add(new Item("Выберите топор или кирку в строке выше, затем модель. Клюшка держится двумя руками;", null, null, null, null));
				l.add(new Item("при доставании вылетает из-за спины. Если падает FPS: «Детализация» = Лёгкая или Авто.", null, null, null, null));
			}
			case SHADER_TAB -> {
				l.add(choice("Шейдеры (экранные)", () -> Settings.SHADER_NAMES[Settings.shaderLevel],
						() -> Settings.shaderLevel = (Settings.shaderLevel + 1) % Settings.SHADER_NAMES.length));
				l.add(toggle("Холодный тон «как на видео»", () -> Settings.shaderCold, () -> Settings.shaderCold = !Settings.shaderCold));
				l.add(choice("Туман", () -> Settings.FOG_NAMES[Settings.fogLevel],
						() -> Settings.fogLevel = (Settings.fogLevel + 1) % Settings.FOG_NAMES.length));
				l.add(choice("Эффект при ударе", () -> Settings.hitFx.label,
						() -> Settings.hitFx = Settings.next(Settings.hitFx, Settings.HitFx.values())));
				l.add(new Item("Низкие = цвет и виньетка. Средние = + свечение. Высокие = + широкое свечение.", null, null, null, null));
				l.add(new Item(Shaders.statusLine(), null, null, null, null));
				l.add(new Item("Выбери «Молния RTX» в строке «Эффект при ударе» — и бей мобов или игроков.", null, null, null, null));
			}
			case RAIN_TAB -> {
				l.add(toggle("Дождь", () -> Settings.rainOn, () -> Settings.rainOn = !Settings.rainOn));
				l.add(choice("Темнота", () -> Settings.RAIN_DARK_NAMES[Settings.rainDark], () -> Settings.rainDark = (Settings.rainDark + 1) % Settings.RAIN_DARK_NAMES.length));
				l.add(choice("Тучи", () -> Settings.RAIN_CLOUD_NAMES[Settings.rainClouds], () -> Settings.rainClouds = (Settings.rainClouds + 1) % Settings.RAIN_CLOUD_NAMES.length));
				l.add(choice("Капли", () -> Settings.RAIN_DROP_NAMES[Settings.rainDrops], () -> Settings.rainDrops = (Settings.rainDrops + 1) % Settings.RAIN_DROP_NAMES.length));
				l.add(toggle("Авто-оптимизация (подстраивает нагрузку под FPS)", () -> Settings.rainOpt, () -> Settings.rainOpt = !Settings.rainOpt));
				l.add(toggle("Молнии", () -> Settings.rainBolts, () -> Settings.rainBolts = !Settings.rainBolts));
				l.add(choice("Как часто бьют молнии", () -> Settings.RAIN_FREQ_NAMES[Settings.rainBoltFreq], () -> Settings.rainBoltFreq = (Settings.rainBoltFreq + 1) % Settings.RAIN_FREQ_NAMES.length));
				l.add(choice("Яркость вспышки", () -> Settings.RAIN_FLASH_NAMES[Settings.rainFlash], () -> Settings.rainFlash = (Settings.rainFlash + 1) % Settings.RAIN_FLASH_NAMES.length));
				l.add(toggle("Гром позже вспышки (как в жизни)", () -> Settings.rainThunderDelay, () -> Settings.rainThunderDelay = !Settings.rainThunderDelay));
				l.add(choice("Громкость дождя", () -> pct(Settings.rainVol), () -> {
					Settings.rainVol = Settings.next(Settings.rainVol, Settings.RAIN_VOLS);
					RainFx.preview(2);
				}));
				l.add(choice("Громкость грома", () -> pct(Settings.thunderVol), () -> {
					Settings.thunderVol = Settings.next(Settings.thunderVol, Settings.RAIN_VOLS);
					RainFx.preview(0);
				}));
				l.add(new Item("Гроза видна только вам: погода на сервере не меняется. Через ~7 с темнеет.", null, null, null, null));
				l.add(new Item("Вспышка совпадает с ударами грома из записи. Под крышей темнота слабее.", null, null, null, null));
				l.add(new Item(RainFx.optLine(), null, null, null, null));
				l.add(new Item("Если FPS всё равно низкий: «Тучи» = Лёгкие, «Капли» = Редкий, качество графики ниже.", null, null, null, null));
			}
			case SNOW_TAB -> {
				l.add(toggle("Убрать весь снег", SnowPacks::allOn, () -> SnowPacks.setAll(!SnowPacks.allOn())));
				l.add(toggle("Снег на земле и на блоках (слои, снежная трава)", () -> SnowPacks.isOn(0), () -> SnowPacks.toggle(0)));
				l.add(toggle("Снежные блоки (становятся камнем)", () -> SnowPacks.isOn(1), () -> SnowPacks.toggle(1)));
				l.add(toggle("Снегопад (падающий снег)", () -> SnowPacks.isOn(2), () -> SnowPacks.toggle(2)));
				l.add(new Item("Переключение перезагружает текстуры, как F3+T: 2–5 секунд.", null, null, null, null));
				l.add(new Item(SnowPacks.hintLine(), null, null, null, null));
				l.add(new Item(SnowPacks.statusLine(), null, null, null, null));
			}
			case RESET_TAB -> {
				l.add(toggle("Ваниль: выключить ВСЕ визуалы и звуки мода", () -> Settings.vanilla, () -> Settings.setVanilla(!Settings.vanilla)));
				l.add(new Item("Одна кнопка: Minecraft становится ванильным (эффекты, ножи, шляпы, звуки).", null, null, null, null));
				l.add(new Item("Настройки не стираются: включите визуалы обратно, и всё вернётся как было.", null, null, null, null));
				l.add(new Item("Режим запоминается и после перезапуска игры. Горячие клавиши тоже отключаются.", null, null, null, null));
			}
			default -> {
				l.add(choice("Скин (виден только вам)", () -> Settings.skin.label,
						() -> Settings.skin = Settings.next(Settings.skin, Settings.Skin.values())));
				l.add(choice("Качество графики", () -> Settings.QUALITY_NAMES[Settings.quality],
						() -> Settings.quality = (Settings.quality + 1) % 3));
				l.add(new Item("Низкое качество = меньше нагрузки от эффектов и больше FPS.", null, null, null, null));
			}
		}
		return l;
	}

	// ------------------------------------------------------------------ раскладка

	private void build() {
		build(true);
	}

	private void build(boolean animRows) {
		this.clearWidgets();
		items.clear();
		tabRects.clear();
		if (animRows) {
			rowStartNs = System.nanoTime();
		}

		pw = Math.min(this.width - 16, 660);
		ph = Math.min(this.height - 16, 400);
		px = (this.width - pw) / 2;
		py = (this.height - ph) / 2;
		int side = Math.min(150, pw / 4);
		cx0 = px + side + 18;
		cy0 = py + 44;
		cw = pw - side - 30;
		ch = ph - 44 - 50;
		tabColRight = px + 10 + side;

		// вкладки: все помещаются, а если окно маленькое, список вкладок листается колесом мыши
		int avail = ph - 44 - 8;
		int th = Math.max(16, Math.min(34, avail / TABS.length - 4));
		int stepT = th + 4;
		tabVis = Math.max(3, Math.min(TABS.length, (avail + 4) / stepT));
		if (ensureTab) {
			ensureTab = false;
			if (tab < tabScroll) {
				tabScroll = tab;
			} else if (tab >= tabScroll + tabVis) {
				tabScroll = tab - tabVis + 1;
			}
		}
		tabScroll = Math.max(0, Math.min(tabScroll, TABS.length - tabVis));
		for (int i = tabScroll; i < Math.min(TABS.length, tabScroll + tabVis); i++) {
			final int idx = i;
			int ty = py + 44 + (i - tabScroll) * stepT;
			tabRects.add(new int[] {px + 10, ty, side, th, i});
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				tab = idx;
				scroll = 0;
				ensureTab = true;
				build();
			}).bounds(px + 10, ty, side, th).build());
		}

		// строки: колесо мыши (или кнопки < >) сдвигает список вверх и вниз
		List<Item> all = tabItems();
		int rh = Math.max(24, Math.min(34, ch / 6 - 6)), gap = 6;
		int perPage = Math.max(1, (ch + gap) / (rh + gap));
		perPageNow = perPage;
		total = all.size();
		int maxScroll = Math.max(0, total - perPage);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		shown = Math.min(total, scroll + perPage) - scroll;
		for (int i = scroll; i < Math.min(all.size(), scroll + perPage); i++) {
			Item it = all.get(i);
			it.x = cx0;
			it.y = cy0 + (i - scroll) * (rh + gap);
			it.w = (tab == KNIFE_TAB && !Settings.vanilla ? cw - 112 : cw) - (total > perPage ? 8 : 0);
			it.h = rh;
			items.add(it);
			if (it.action != null) {
				this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
					it.action.run();
					Settings.save();
					anim.put("p" + tab + it.label, 1f);
				}).bounds(it.x, it.y, it.w, it.h).build());
			}
		}

		// листание
		int by = py + ph - 38;
		prevRect = new int[] {cx0, by, 36, 26};
		nextRect = new int[] {cx0 + 44, by, 36, 26};
		if (total > perPage) {
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				scroll = Math.max(0, scroll - Math.max(1, perPageNow - 1));
				build(false);
			}).bounds(prevRect[0], prevRect[1], prevRect[2], prevRect[3]).build());
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				scroll = Math.min(Math.max(0, total - perPageNow), scroll + Math.max(1, perPageNow - 1));
				build(false);
			}).bounds(nextRect[0], nextRect[1], nextRect[2], nextRect[3]).build());
		}
		doneRect = new int[] {px + pw - 150, by, 136, 26};
		this.addRenderableWidget(Button.builder(Component.literal(""), b -> this.onClose())
				.bounds(doneRect[0], doneRect[1], doneRect[2], doneRect[3]).build());
	}

	/**
	 * Колесо мыши: над вкладками листает вкладки, над остальным листает строки (по одной).
	 * Без @Override намеренно: если в какой-то версии игры сигнатура другая, метод просто не вызовется, а кнопки < > останутся.
	 */
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY == 0.0) {
			return false;
		}
		int dir = scrollY > 0.0 ? -1 : 1;
		if (mouseX < cx0 - 6) {
			int old = tabScroll;
			tabScroll = Math.max(0, Math.min(TABS.length - tabVis, tabScroll + dir));
			if (old != tabScroll) {
				build(false);
			}
		} else {
			int old = scroll;
			scroll = Math.max(0, Math.min(Math.max(0, total - perPageNow), scroll + dir));
			if (old != scroll) {
				build(false);
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ рисование

	private static boolean in(int[] r, int mx, int my) {
		return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
	}

	/** Плавное приближение значения к цели (speed: 1/сек). */
	private float ease(String key, float target, float speed) {
		float v = anim.getOrDefault(key, target);
		v += (target - v) * Math.min(1f, dt * speed);
		if (Math.abs(target - v) < 0.002f) {
			v = target;
		}
		anim.put(key, v);
		return v;
	}

	private void txt(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean shadow) {
		int c = Neon.mulA(color, 1f);
		if ((c >>> 24) < 10) {
			return;
		}
		g.text(this.font, s, x, y, c, shadow);
	}

	private static int mix(int a, int b, float t) {
		return Gfx.lerpColor(a, b, Math.max(0f, Math.min(1f, t)));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// стандартные кнопки не рисуем: они только принимают нажатия, весь вид рисуем сами
		long nowNs = System.nanoTime();
		dt = Math.max(0.001f, Math.min(0.08f, (nowNs - lastNs) / 1.0e9f));
		lastNs = nowNs;
		long now = nowNs / 1_000_000L;
		float k = Gfx.smooth((nowNs - openNs) / 1.0e9f / 0.28f);
		int oy = Math.round((1f - k) * 18f);
		int accent = ACCENT[Math.max(0, Math.min(tab, ACCENT.length - 1))];
		try {
			Neon.fade = k;
			g.fill(0, 0, this.width, this.height, ((int) (0xE0 * k) << 24) | 0x040810);
			Neon.panel(g, px, py + oy, pw, ph, accent);

			String title = "BLACK HOLE DEATH";
			txt(g, title, px + 15, py + 13 + oy, Neon.MAGENTA, false);
			txt(g, title, px + 14, py + 12 + oy, Neon.CYAN, false);
			String sub = "настройки  [I]";
			txt(g, sub, px + pw - 14 - this.font.width(sub), py + 12 + oy, Neon.DIM, false);
			g.fill(px + 10, py + 30 + oy, px + pw - 10, py + 31 + oy, Neon.withAlpha(accent, 170));

			// вкладки
			for (int ti = 0; ti < tabRects.size(); ti++) {
				int[] r = tabRects.get(ti);
				int i = r[4];
				boolean sel = i == tab;
				boolean hov = in(r, mouseX, mouseY);
				float sv = ease("tab" + i, sel ? 1f : 0f, 14f);
				float hv = ease("th" + i, hov ? 1f : 0f, 16f);
				int ac = ACCENT[i];
				int bw = Math.round(sv * 5f);
				int y = r[1] + oy;
				Neon.rrect(g, r[0], y, r[2], r[3], 4, Neon.withAlpha(ac, Math.round(70 + 185 * Math.max(sv, hv * 0.55f))));
				Neon.rrect(g, r[0] + 1, y + 1, r[2] - 2, r[3] - 2, 3,
						mix(Neon.mulA(Neon.ROW, 1f), Neon.withAlpha(ac, 80), sv) );
				if (bw > 0) {
					Neon.rrect(g, r[0] + 3, y + 5, 3, r[3] - 10, 1, Neon.withAlpha(ac, 255));
				}
				txt(g, TABS[i], r[0] + 10 + Math.round(sv * 5f), y + (r[3] - 8) / 2, sel ? 0xFFFFFFFF : Neon.TEXT, sel);
			}

			// строки
			float rowT = (nowNs - rowStartNs) / 1.0e6f;
			for (int n = 0; n < items.size(); n++) {
				Item it = items.get(n);
				float a = Gfx.smooth((rowT - n * 40f) / 220f);
				if (a <= 0f) {
					continue;
				}
				Neon.fade = k * a;
				int xo = Math.round((1f - a) * 16f);
				int ix = it.x + xo, iy = it.y + oy;
				boolean hov = it.action != null && mouseX >= it.x && mouseX < it.x + it.w && mouseY >= it.y && mouseY < it.y + it.h;
				String key = tab + it.label;
				float hv = ease("h" + key, hov ? 1f : 0f, 16f);
				float pulse = ease("p" + key, 0f, 5f);
				int ty = iy + (it.h - 8) / 2;
				if (it.action == null) {
					Neon.rrect(g, ix, iy, it.w, it.h, 4, Neon.withAlpha(accent, 40));
					Neon.rrect(g, ix + 1, iy + 1, it.w - 2, it.h - 2, 3, Neon.mulA(Neon.ROW, 1f));
					txt(g, it.label, ix + 12, ty, Neon.DIM, false);
					continue;
				}
				Neon.rrect(g, ix, iy, it.w, it.h, 4, Neon.withAlpha(accent, Math.round(90 + 140 * hv + 25 * pulse)));
				Neon.rrect(g, ix + 1, iy + 1, it.w - 2, it.h - 2, 3,
						mix(Neon.mulA(Neon.ROW, 1f), mix(Neon.mulA(Neon.ROW_HOVER, 1f), Neon.withAlpha(accent, 90), pulse), hv));
				int labelX = ix + 12 + Math.round(hv * 2f);
				boolean sel = it.selFn != null && it.selFn.get();
				if (it.iconId != null) {
					int isz = it.h - 4;
					Knives.icon(g, it.iconId, ix + 6, iy + 2, isz);
					labelX += isz + 2;
				}
				if (sel) {
					Neon.rrect(g, ix, iy, 3, it.h, 1, Neon.withAlpha(Neon.GREEN, 255));
				}
				txt(g, it.label, labelX, ty, sel ? Neon.GREEN : Neon.TEXT, false);
				String val = it.value == null ? "" : it.value.get();
				int vw = this.font.width(val);
				if (it.toggle != null) {
					boolean on = it.toggle.get();
					float tv = ease("t" + key, on ? 1f : 0f, 13f);
					int sw = 38, sh = 16, sx = ix + it.w - sw - 12, sy = iy + (it.h - sh) / 2;
					int trackGlow = mix(Neon.withAlpha(0x3A4652, 80), Neon.withAlpha(Neon.GREEN, 120), tv);
					Neon.rrect(g, sx - 1, sy - 1, sw + 2, sh + 2, 5, trackGlow);
					Neon.rrect(g, sx, sy, sw, sh, 4, mix(Neon.mulA(0xFF121C25, 1f), Neon.withAlpha(Neon.GREEN, 70), tv));
					int kx = sx + 2 + Math.round(tv * (sw - sh));
					Neon.rrect(g, kx, sy + 2, sh - 4, sh - 4, 3, mix(Neon.mulA(Neon.DIM, 1f), Neon.mulA(Neon.GREEN, 1f), tv));
				} else {
					int vx = ix + it.w - 12 - vw;
					if (it.swatch != null) {
						int c = Neon.pick(it.swatch.get(), now);
						g.fill(vx - 20, iy + (it.h - 12) / 2 - 1, vx - 6, iy + (it.h + 12) / 2 + 1, Neon.mulA(Neon.withAlpha(c, 120), 1f));
						g.fill(vx - 19, iy + (it.h - 12) / 2, vx - 7, iy + (it.h + 12) / 2, Neon.mulA(c, 1f));
					}
					txt(g, val, vx, ty, accent, false);
				}
			}
			Neon.fade = k;

			// большая картинка выбранного ножа справа
			if (tab == KNIFE_TAB && !Settings.vanilla) {
				String curId = Settings.knifeMap[Settings.knifeSel];
				Knives.Entry se = curId.isEmpty() ? null : Knives.find(curId);
				if (se == null) {
					int bx = cx0 + cw - 104, by0 = cy0 + oy;
					Neon.rrect(g, bx, by0, 104, 128, 5, Neon.withAlpha(accent, 150));
					Neon.rrect(g, bx + 1, by0 + 1, 102, 126, 4, Neon.mulA(Neon.ROW, 1f));
					String t1 = Settings.SWORD_NAMES[Settings.knifeSel];
					txt(g, t1, bx + 52 - this.font.width(t1) / 2, by0 + 50, Neon.TEXT, false);
					txt(g, "без ножа", bx + 52 - this.font.width("без ножа") / 2, by0 + 64, Neon.DIM, false);
				} else {
					int bx = cx0 + cw - 104, by0 = cy0 + oy;
					Neon.rrect(g, bx, by0, 104, 128, 5, Neon.withAlpha(accent, 150));
					Neon.rrect(g, bx + 1, by0 + 1, 102, 126, 4, Neon.mulA(Neon.ROW, 1f));
					Knives.icon(g, se.id, bx + 4, by0 + 2, 96);
					String nm = se.name;
					int bar = nm.indexOf('|');
					String l1 = bar < 0 ? nm : nm.substring(0, bar).trim(), l2 = bar < 0 ? "" : nm.substring(bar + 1).trim();
					String sn = Settings.SWORD_NAMES[Settings.knifeSel];
					txt(g, sn, bx + 52 - this.font.width(sn) / 2, by0 + 93, Neon.DIM, false);
					txt(g, l1, bx + 52 - this.font.width(l1) / 2, by0 + 104, Neon.TEXT, false);
					if (!l2.isEmpty()) {
						txt(g, l2, bx + 52 - this.font.width(l2) / 2, by0 + 115, accent, false);
					}
				}
			}

			// страницы
			if (total > perPageNow) {
				drawSmall(g, prevRect, "<", mouseX, mouseY, accent, oy, "pp");
				drawSmall(g, nextRect, ">", mouseX, mouseY, accent, oy, "pn");
				txt(g, (scroll + 1) + "-" + (scroll + shown) + " / " + total + "  (колесо)", nextRect[0] + 48, nextRect[1] + 9 + oy, Neon.DIM, false);
				// полоса прокрутки справа от строк
				int bx = cx0 + cw - 4, bt = cy0 + oy, bh = Math.max(20, ch);
				g.fill(bx, bt, bx + 3, bt + bh, Neon.withAlpha(accent, 45));
				int th2 = Math.max(12, Math.round(bh * (perPageNow / (float) total)));
				int ty2 = bt + Math.round((bh - th2) * (scroll / (float) Math.max(1, total - perPageNow)));
				g.fill(bx, ty2, bx + 3, ty2 + th2, Neon.withAlpha(accent, 220));
			}
			if (tabVis < TABS.length) {
				int bx = tabColRight + 3, bt = py + 44 + oy;
				int bh = Math.max(20, tabRects.isEmpty() ? 20 : tabRects.get(tabRects.size() - 1)[1] + tabRects.get(tabRects.size() - 1)[3] - (py + 44));
				g.fill(bx, bt, bx + 3, bt + bh, Neon.withAlpha(accent, 45));
				int th2 = Math.max(10, Math.round(bh * (tabVis / (float) TABS.length)));
				int ty2 = bt + Math.round((bh - th2) * (tabScroll / (float) Math.max(1, TABS.length - tabVis)));
				g.fill(bx, ty2, bx + 3, ty2 + th2, Neon.withAlpha(accent, 220));
			}
			boolean dh = in(doneRect, mouseX, mouseY);
			float dv = ease("done", dh ? 1f : 0f, 16f);
			Neon.rrect(g, doneRect[0], doneRect[1] + oy, doneRect[2], doneRect[3], 4, Neon.withAlpha(Neon.GREEN, Math.round(160 + 95 * dv)));
			Neon.rrect(g, doneRect[0] + 1, doneRect[1] + 1 + oy, doneRect[2] - 2, doneRect[3] - 2, 3,
					mix(Neon.mulA(Neon.ROW, 1f), Neon.withAlpha(Neon.GREEN, 70), dv));
			String done = "Готово";
			txt(g, done, doneRect[0] + (doneRect[2] - this.font.width(done)) / 2, doneRect[1] + 9 + oy, 0xFFFFFFFF, true);
		} finally {
			Neon.fade = 1f;
		}
	}

	private void drawSmall(GuiGraphicsExtractor g, int[] r, String s, int mx, int my, int accent, int oy, String key) {
		float hv = ease(key, in(r, mx, my) ? 1f : 0f, 16f);
		Neon.rrect(g, r[0], r[1] + oy, r[2], r[3], 4, Neon.withAlpha(accent, Math.round(120 + 135 * hv)));
		Neon.rrect(g, r[0] + 1, r[1] + 1 + oy, r[2] - 2, r[3] - 2, 3, mix(Neon.mulA(Neon.ROW, 1f), Neon.mulA(Neon.ROW_HOVER, 1f), hv));
		txt(g, s, r[0] + (r[2] - this.font.width(s)) / 2, r[1] + 9 + oy, 0xFFFFFFFF, false);
	}
}
