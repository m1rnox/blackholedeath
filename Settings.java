package com.blackholedeath;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;

/** Все настройки мода. Файл: .minecraft/config/blackholedeath.properties */
final class Settings {
	enum Death {
		OFF("Выкл"), BLACK_HOLE("Чёрная дыра"), SHAHED("Шахед"), AIR_BLAST("Взрыв в воздухе"), BURN("Сожжение");
		final String label;

		Death(String label) {
			this.label = label;
		}
	}

	enum Aura {
		OFF("Выкл"), GLOW("Свечение"), ORBS("Орбы"), TENTACLES("Щупальца"), RINGS("Кольца");
		final String label;

		Aura(String label) {
			this.label = label;
		}
	}

	enum Back {
		OFF("Выкл"), PHOENIX("Крылья феникса"), CRYSTAL("Кристальные крылья"), ANGEL("Крылья ангела"), RUNES("Круг рун");
		final String label;

		Back(String label) {
			this.label = label;
		}
	}

	enum Jump {
		OFF("Выкл"), CIRCLE("Круг"), STAR("Звезда"), SATAN("Круг сатаны"), SNOWFLAKE("Снежинка"), LOTUS("Лотос");
		final String label;

		Jump(String label) {
			this.label = label;
		}
	}

	enum Skin {
		NONE("Обычный"), SHREK("Шрек"), YODA("Йода"), MINION("Миньон"), REPO("R.E.P.O.");
		final String label;

		Skin(String label) {
			this.label = label;
		}
	}

	enum Mark {
		OFF("Выкл"), CRYSTALS("Кристаллы"), BOLTS("Молнии"), STARS("Звёзды"), RINGS("Кольца");
		final String label;

		Mark(String label) {
			this.label = label;
		}
	}

	enum HitFx {
		OFF("Выкл"), PHOTO("Неон: звёзды и кольцо"), SPARKS("Неоновые искры"), CUBES("Неоновые кубики"),
		SPIRAL("Неоновая спираль"), WAVES("Неоновые волны"), LIGHTNING("Молния RTX (как на видео)");
		final String label;

		HitFx(String label) {
			this.label = label;
		}
	}

	enum BlockOutline {
		OFF("Выкл"), LINES("Неоновая рамка"), GLOW("Свечение"), CORNERS("Уголки"), FILL("Стеклянные грани"), DOTS("Бегущие огни");
		final String label;

		BlockOutline(String label) {
			this.label = label;
		}
	}

	enum AirFx {
		OFF("Выкл"), CRYSTALS("Кристаллы-контуры (как на видео)"), CUBES("Кубики-контуры"), STARS("Звёзды"),
		FIREFLIES("Светлячки"), SNOW("Снег"), EMBERS("Искры вверх");
		final String label;

		AirFx(String label) {
			this.label = label;
		}
	}

	static final String[] COLOR_NAMES = {
		"Красный", "Оранжевый", "Жёлтый", "Зелёный", "Голубой", "Синий", "Фиолетовый", "Розовый", "Белый", "Радужный"
	};
	private static final float[] COLOR_HUE = {0f, 28f, 55f, 125f, 185f, 225f, 275f, 325f, 0f};
	static final float[] LEVELS = {0.4f, 0.6f, 0.8f, 1.0f, 1.3f, 1.6f};
	static final float[] SIZES = {0.5f, 0.75f, 1.0f, 1.3f, 1.6f, 2.0f};
	static final int[] BOLTS = {4, 8, 16, 24, 32};
	static final float[] DARK = {0f, 0.3f, 0.6f, 0.8f};

	/** Режим «Ваниль»: все визуалы и звуки мода выключены, настройки спрятаны в backup. */
	static boolean vanilla = false;
	private static Properties backup;
	/** Шейдеры (экранные): 0 выкл, 1 низкие, 2 средние, 3 высокие. */
	static int shaderLevel = 0;
	static final String[] SHADER_NAMES = {"Выкл", "Низкие", "Средние", "Высокие"};
	/** Холодный сине-фиолетовый тон «как на видео» (иначе нейтральный). */
	static boolean shaderCold = true;
	/** Туман: 0 выкл, 1 лёгкий, 2 средний, 3 густой. */
	static int fogLevel = 0;
	static final String[] FOG_NAMES = {"Выкл", "Лёгкий", "Средний", "Густой"};
	// дождь (вкладка «Дождь»)
	static boolean rainOn = false;
	/** Темнота во время дождя: 0 слабая, 1 средняя, 2 сильная. */
	static int rainDark = 2;
	static final String[] RAIN_DARK_NAMES = {"Слабая", "Средняя", "Сильная"};
	/** Тучи: 0 выкл, 1 мало, 2 средне, 3 много. */
	static int rainClouds = 2;
	static final String[] RAIN_CLOUD_NAMES = {"Выкл", "Лёгкие", "Плотные", "Огромные"};
	/** Авто-оптимизация дождя: сама снижает число капель и слоёв туч, если FPS проседает. */
	static boolean rainOpt = true;
	/** Капли: 0 выкл, 1 редкий, 2 средний, 3 ливень. */
	static int rainDrops = 2;
	static final String[] RAIN_DROP_NAMES = {"Выкл", "Редкий", "Средний", "Ливень"};
	static boolean rainBolts = true;
	/** Как часто бьют молнии: 0 редко, 1 средне, 2 часто. */
	static int rainBoltFreq = 1;
	static final String[] RAIN_FREQ_NAMES = {"Редко", "Средне", "Часто"};
	/** Яркость вспышки молнии: 0 мягкая, 1 средняя, 2 яркая. */
	static int rainFlash = 1;
	static final String[] RAIN_FLASH_NAMES = {"Мягкая", "Средняя", "Яркая"};
	/** Гром приходит позже вспышки, как в жизни (иначе звук и вспышка совпадают). */
	static boolean rainThunderDelay = false;
	static float rainVol = 0.8f;
	static float thunderVol = 0.8f;
	static final float[] RAIN_VOLS = {0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f};
	// смерть
	static Death death = Death.BLACK_HOLE;
	static boolean onlyMyKills = false;
	static boolean sound = true;
	static float holeScale = 1.0f;
	static float darkness = 0.6f;
	static int bolts = 16;
	// шляпы и обводка
	static boolean hats = true;
	static boolean knifeOn = false;
	static boolean knifeHands = true;
	/** Звуки ударов ножа: по существу, по стене, критический. */
	static boolean knifeHitSounds = true;
	/** Показ скорости игрока под прицелом. */
	static boolean knifeSpeed = false;
	/** Единицы скорости: 0 блоков/с, 1 км/ч, 2 единицы CS2 в секунду. */
	static int speedUnit = 0;
	static final String[] SPEED_UNITS = {"блоков/с", "км/ч", "ед. CS2/с"};
	static int knifeSel = 6;
	static final String[] SWORD_IDS = {"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"};
	static final String[] SWORD_NAMES = {"Деревянный меч", "Каменный меч", "Медный меч", "Железный меч", "Золотой меч", "Алмазный меч", "Незеритовый меч"};
	/** Какой нож стоит на каком мече (пусто = обычный меч). */
	static final String[] knifeMap = {"", "", "", "", "", "", ""};
	static float knifeSize = 1.0f;
	/** Кирки (клюшка «Драйвер» вместо топора): вкл/выкл, на какой топор какая кирка, размер, руки, звуки. */
	static boolean pickOn = false;
	static boolean pickHands = true;
	static boolean pickSounds = true;
	static int pickSel = 3;
	/** Что кирка заменяет: 0..6 топоры (дерево, камень, медь, железо, золото, алмаз, незерит), 7..13 кирки в том же порядке. */
	static final String[] pickMap = {"", "", "", "", "", "", "", "", "", "", "", "", "", ""};
	static boolean pickMineSnd = true;
	/** Громкость звуков ломания по кругу (1 = как в оригинальной записи; игра не даёт звучать громче одной записи). */
	static float pickMineVol = 1.0f;
	static final float[] MINE_VOLS = {0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f};
	/** Раз в 50 секунд персонаж осматривает кирку (вращает, перехватывает руками). */
	static boolean pickInspect = true;
	/** Круг-мишень на грани блока, на который смотрите (как в Fortnite). */
	static boolean pickRing = true;
	/** Нарастающий звук добычи — только когда ломаешь блок, глядя на круг-мишень. */
	/** Размер круга-мишени (множитель). */
	static float pickRingSize = 0.75f;
	static final float[] RING_SIZES = {0.5f, 0.75f, 1.0f, 1.5f, 2.0f};
	static boolean pickMineRing = true;
	/** Звук удара кирки по блоку при постукивании. */
	static boolean pickHitSnd = false;
	static boolean pickDeathFx = true;
	/** Яркость кирки (множитель света). */
	static float pickBright = 1.4f;
	static final float[] PICK_BRIGHTS = {0.8f, 1.0f, 1.2f, 1.4f, 1.7f, 2.0f, 2.5f};
	/** Детализация модели: 0 авто, 1 лёгкая, 2 средняя, 3 высокая, 4 максимум. */
	static int pickDetail = 0;
	static final String[] PICK_DETAIL_NAMES = {"Авто (по скорости игры)", "Лёгкая (7 тыс. треугольников)", "Средняя (16 тыс.)", "Высокая (37 тыс.)", "Максимум 4K (94 тыс.)"};
	static float pickSize = 1.0f;
	/** Скорость доставания и скорость удара кирки (отдельно), качество модели и отражения окружающего мира. */
	static float pickSpeed = 1.0f;
	static float pickSwingSpeed = 1.0f;
	static boolean pickReflect = true;
	static final float[] PICK_SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f};
	static final String[] AXE_NAMES = {"Деревянный топор", "Каменный топор", "Медный топор", "Железный топор", "Золотой топор", "Алмазный топор", "Незеритовый топор",
			"Деревянная кирка", "Каменная кирка", "Медная кирка", "Железная кирка", "Золотая кирка", "Алмазная кирка", "Незеритовая кирка"};
	static final float[] KNIFE_SIZES = {0.6f, 0.8f, 1.0f, 1.25f, 1.5f, 2.0f};
	static boolean arrowShahed = true;
	static boolean arrowLanding = false;
	static float arrowDelay = 1.5f;
	static final float[] ARROW_DELAYS = {0f, 0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f, 5.0f};
	static boolean backFirstPerson = false;
	static boolean maceFx = true;
	static boolean skyStars = false, skyOrbs = false, skyAurora = false, skyRibbons = false, skySpiral = false, skyMeteors = false;
	static int skyColor = 0;
	static int skyAmount = 1;
	static int meteorRate = 1;
	static final float[] METEOR_PERIOD = {9f, 4.5f, 2f};
	static final String[] METEOR_NAMES = {"Редко", "Средне", "Часто"};
	static boolean hatPlayer = true;
	static boolean hatClear = false;
	static float hatMobSize = 1.0f;
	static float hatPlayerSize = 1.0f;
	static final float[] HAT_SIZES = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
	static Aura aura = Aura.GLOW;
	static int auraColor = 9;
	static float auraBright = 1.0f;
	static float auraSize = 1.0f;
	// спина
	static Back back = Back.OFF;
	static int backColor = 0;
	static float backBright = 1.0f;
	static float backSize = 1.0f;
	// прыжок
	static Jump jump = Jump.CIRCLE;
	static int jumpColor = 4;
	static float jumpBright = 1.0f;
	static float jumpSize = 1.0f;
	/** Сколько кругов оставлять после прыжков (1, 3, 5 или 10). */
	static int jumpTrail = 3;
	static final int[] TRAILS = {1, 3, 5, 10};
	// скин
	static Skin skin = Skin.NONE;
	// PvP
	static boolean hpBar = true;
	static Mark mark = Mark.CRYSTALS;
	static int markColor = 4;
	static int markSeconds = 2;
	static final int[] MARK_SECONDS = {1, 2, 3, 5};
	static HitFx hitFx = HitFx.PHOTO;
	static int hitFxColor = 3;
	/** Размер блока здоровья: 0 мини, 1 малый, 2 обычный. */
	static int hpSize = 1;
	static final String[] HP_SIZE_NAMES = {"Мини", "Малый", "Обычный"};
	/** Прозрачные мечи (переключает предметную модель через скрытую клавишу). */
	static boolean glassSword = true;
	// обводка блока, на который смотрите
	static BlockOutline blockOutline = BlockOutline.LINES;
	static int blockOutlineColor = 9;
	static int outlineWidth = 1;
	static final String[] WIDTH_NAMES = {"Тонкая", "Средняя", "Толстая"};
	// частицы в воздухе
	static AirFx airFx = AirFx.OFF;
	static int airColor = 6;
	static int airAmount = 1;
	static int airSize = 1;
	static final String[] AMOUNT_NAMES = {"Мало", "Средне", "Много"};
	static final String[] AIRSIZE_NAMES = {"Маленькие", "Средние", "Крупные"};
	// эмоции: битовая маска включённых в колесо (8 эмоций)
	static int emoteMask = 0xFF;
	// графика: 0 низкое, 1 среднее, 2 высокое
	static int quality = 1;
	static final String[] QUALITY_NAMES = {"Низкое (максимум FPS)", "Среднее", "Высокое"};
	private static final float[] DETAIL = {0.65f, 1.0f, 1.5f};
	static final int[] HAT_DIST = {20, 32, 44};

	/** Множитель детализации 3D-моделей. */
	static float detail() {
		return DETAIL[Math.max(0, Math.min(2, quality))];
	}

	/** Множитель количества частиц. */
	static float particles() {
		return quality == 0 ? 0.35f : quality == 1 ? 0.65f : 1.0f;
	}

	private Settings() { }

	/** RGB 0..255 для выбранного цвета. */
	static int[] color(int idx, long now, float bright) {
		int[] rgb;
		if (idx >= 9) {
			rgb = Gfx.hsvToRgb((now % 6000L) / 6000f, 0.85f, 1f);
		} else if (idx == 8) {
			rgb = new int[] {255, 255, 255};
		} else {
			rgb = Gfx.hsvToRgb(COLOR_HUE[Math.max(0, idx)] / 360f, 0.9f, 1f);
		}
		return new int[] {
			Math.min(255, Math.round(rgb[0] * bright)),
			Math.min(255, Math.round(rgb[1] * bright)),
			Math.min(255, Math.round(rgb[2] * bright))
		};
	}

	static <E extends Enum<E>> E next(E cur, E[] all) {
		return all[(cur.ordinal() + 1) % all.length];
	}

	static float next(float cur, float[] arr) {
		int best = 0;
		for (int i = 0; i < arr.length; i++) {
			if (Math.abs(arr[i] - cur) < Math.abs(arr[best] - cur)) {
				best = i;
			}
		}
		return arr[(best + 1) % arr.length];
	}

	static int next(int cur, int[] arr) {
		int idx = 0;
		for (int i = 0; i < arr.length; i++) {
			if (arr[i] == cur) {
				idx = i;
			}
		}
		return arr[(idx + 1) % arr.length];
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("blackholedeath.properties");
	}

	static void load() {
		Properties p = new Properties();
		Path f = file();
		if (Files.exists(f)) {
			try (InputStream in = Files.newInputStream(f)) {
				p.load(in);
			} catch (IOException ignored) {
				// значения по умолчанию
			}
		}
		vanilla = bool(p, "vanilla", false);
		backup = null;
		Properties src = p;
		if (vanilla) {
			// режим «Ваниль» был включён: настоящие настройки лежат в копии bak.*
			Properties bk = new Properties();
			for (String k : p.stringPropertyNames()) {
				if (k.startsWith("bak.")) {
					bk.setProperty(k.substring(4), p.getProperty(k));
				}
			}
			if (bk.isEmpty()) {
				vanilla = false;
			} else {
				backup = bk;
				src = bk;
			}
		}
		apply(src);
		if (vanilla) {
			applyOff();
		}
		save();
	}

	/** Берёт значения настроек из набора (то, чего в наборе нет, остаётся как было). */
	private static void apply(Properties p) {
		death = enumOf(Death.values(), p.getProperty("death"), death);
		onlyMyKills = bool(p, "onlyMyKills", onlyMyKills);
		sound = bool(p, "sound", sound);
		holeScale = flt(p, "holeScale", holeScale);
		darkness = flt(p, "darkness", darkness);
		bolts = (int) flt(p, "bolts", bolts);
		hats = bool(p, "hats", hats);
		knifeOn = bool(p, "knifeOn", knifeOn);
		knifeHands = bool(p, "knifeHands", knifeHands);
		knifeHitSounds = bool(p, "knifeHitSounds", knifeHitSounds);
		knifeSpeed = bool(p, "knifeSpeed", knifeSpeed);
		speedUnit = Math.max(0, Math.min(2, (int) flt(p, "speedUnit", speedUnit)));
		knifeSel = Math.max(0, Math.min(SWORD_IDS.length - 1, (int) flt(p, "knifeSel", knifeSel)));
		for (int i = 0; i < SWORD_IDS.length; i++) {
			knifeMap[i] = p.getProperty("knife_" + SWORD_IDS[i], "");
		}
		knifeSize = flt(p, "knifeSize", knifeSize);
		pickOn = bool(p, "pickOn", pickOn);
		pickHands = bool(p, "pickHands", pickHands);
		pickSounds = bool(p, "pickSounds", pickSounds);
		pickSize = flt(p, "pickSize", pickSize);
		pickSpeed = Math.max(0.3f, Math.min(4f, flt(p, "pickSpeed", pickSpeed)));
		pickSwingSpeed = Math.max(0.3f, Math.min(4f, flt(p, "pickSwingSpeed", pickSwingSpeed)));
		pickDetail = Math.max(0, Math.min(4, (int) flt(p, "pickDetail", pickDetail)));
		pickBright = Math.max(0.5f, Math.min(3f, flt(p, "pickBright", pickBright)));
		pickMineSnd = bool(p, "pickMineSnd", pickMineSnd);
		pickMineVol = Math.max(0.05f, Math.min(1f, flt(p, "pickMineVol", pickMineVol)));
		pickInspect = bool(p, "pickInspect", pickInspect);
		pickRing = bool(p, "pickRing", pickRing);
		pickMineRing = bool(p, "pickMineRing", pickMineRing);
		pickRingSize = Math.max(0.3f, Math.min(3f, flt(p, "pickRingSize", pickRingSize)));
		pickHitSnd = bool(p, "pickHitSndV2", pickHitSnd);
		pickDeathFx = bool(p, "pickDeathFx", pickDeathFx);
		pickReflect = bool(p, "pickReflect", pickReflect);
		pickSel = Math.max(0, Math.min(pickMap.length - 1, (int) flt(p, "pickSel", pickSel)));
		for (int i = 0; i < pickMap.length; i++) {
			pickMap[i] = p.getProperty((i < SWORD_IDS.length ? "pick_" : "pickp_") + SWORD_IDS[i % SWORD_IDS.length], "");
		}
		arrowShahed = bool(p, "arrowShahed", arrowShahed);
		arrowLanding = bool(p, "arrowLanding", arrowLanding);
		arrowDelay = flt(p, "arrowDelay", arrowDelay);
		backFirstPerson = bool(p, "backFirstPerson", backFirstPerson);
		maceFx = bool(p, "maceFx", maceFx);
		skyStars = bool(p, "skyStars", skyStars);
		skyOrbs = bool(p, "skyOrbs", skyOrbs);
		skyAurora = bool(p, "skyAurora", skyAurora);
		skyRibbons = bool(p, "skyRibbons", skyRibbons);
		skySpiral = bool(p, "skySpiral", skySpiral);
		skyMeteors = bool(p, "skyMeteors", skyMeteors);
		skyColor = (int) flt(p, "skyColor", skyColor);
		skyAmount = Math.max(0, Math.min(2, (int) flt(p, "skyAmount", skyAmount)));
		meteorRate = Math.max(0, Math.min(2, (int) flt(p, "meteorRate", meteorRate)));
		hatPlayer = bool(p, "hatPlayer", hatPlayer);
		hatClear = bool(p, "hatClear", hatClear);
		hatMobSize = flt(p, "hatMobSize", hatMobSize);
		hatPlayerSize = flt(p, "hatPlayerSize", hatPlayerSize);
		aura = enumOf(Aura.values(), p.getProperty("aura"), aura);
		auraColor = (int) flt(p, "auraColor", auraColor);
		auraBright = flt(p, "auraBright", auraBright);
		auraSize = flt(p, "auraSize", auraSize);
		back = enumOf(Back.values(), p.getProperty("back"), back);
		backColor = (int) flt(p, "backColor", backColor);
		backBright = flt(p, "backBright", backBright);
		backSize = flt(p, "backSize", backSize);
		jump = enumOf(Jump.values(), p.getProperty("jump"), jump);
		jumpColor = (int) flt(p, "jumpColor", jumpColor);
		jumpBright = flt(p, "jumpBright", jumpBright);
		jumpSize = flt(p, "jumpSize", jumpSize);
		jumpTrail = (int) flt(p, "jumpTrail", jumpTrail);
		skin = enumOf(Skin.values(), p.getProperty("skin"), skin);
		quality = Math.max(0, Math.min(2, (int) flt(p, "quality", quality)));
		hpBar = bool(p, "hpBar", hpBar);
		mark = enumOf(Mark.values(), p.getProperty("mark"), mark);
		markColor = (int) flt(p, "markColor", markColor);
		markSeconds = (int) flt(p, "markSeconds", markSeconds);
		emoteMask = (int) flt(p, "emoteMask", emoteMask);
		hitFx = enumOf(HitFx.values(), p.getProperty("hitFx"), hitFx);
		hitFxColor = (int) flt(p, "hitFxColor", hitFxColor);
		hpSize = Math.max(0, Math.min(2, (int) flt(p, "hpSize", hpSize)));
		glassSword = bool(p, "glassSword", glassSword);
		blockOutline = enumOf(BlockOutline.values(), p.getProperty("blockOutline"), blockOutline);
		blockOutlineColor = (int) flt(p, "blockOutlineColor", blockOutlineColor);
		outlineWidth = Math.max(0, Math.min(2, (int) flt(p, "outlineWidth", outlineWidth)));
		airFx = enumOf(AirFx.values(), p.getProperty("airFx"), airFx);
		airColor = (int) flt(p, "airColor", airColor);
		airAmount = Math.max(0, Math.min(2, (int) flt(p, "airAmount", airAmount)));
		airSize = Math.max(0, Math.min(2, (int) flt(p, "airSize", airSize)));
		shaderLevel = Math.max(0, Math.min(3, (int) flt(p, "shaderLevel", shaderLevel)));
		shaderCold = bool(p, "shaderCold", shaderCold);
		fogLevel = Math.max(0, Math.min(3, (int) flt(p, "fogLevel", fogLevel)));
		rainOn = bool(p, "rainOn", rainOn);
		rainDark = Math.max(0, Math.min(2, (int) flt(p, "rainDark", rainDark)));
		rainClouds = Math.max(0, Math.min(3, (int) flt(p, "rainClouds", rainClouds)));
		rainDrops = Math.max(0, Math.min(3, (int) flt(p, "rainDrops", rainDrops)));
		rainOpt = bool(p, "rainOpt", rainOpt);
		rainBolts = bool(p, "rainBolts", rainBolts);
		rainBoltFreq = Math.max(0, Math.min(2, (int) flt(p, "rainBoltFreq", rainBoltFreq)));
		rainFlash = Math.max(0, Math.min(2, (int) flt(p, "rainFlash", rainFlash)));
		rainThunderDelay = bool(p, "rainThunderDelay", rainThunderDelay);
		rainVol = Math.max(0.05f, Math.min(1f, flt(p, "rainVol", rainVol)));
		thunderVol = Math.max(0.05f, Math.min(1f, flt(p, "thunderVol", thunderVol)));
	}

	/** Выключает всё, что мод меняет в игре (сами значения цветов, размеров и т.д. не трогает). */
	private static void applyOff() {
		death = Death.OFF;
		hats = false;
		hatPlayer = false;
		knifeOn = false;
		knifeSpeed = false;
		pickOn = false;
		arrowShahed = false;
		maceFx = false;
		sound = false;
		aura = Aura.OFF;
		back = Back.OFF;
		jump = Jump.OFF;
		skin = Skin.NONE;
		hpBar = false;
		mark = Mark.OFF;
		hitFx = HitFx.OFF;
		glassSword = false;
		blockOutline = BlockOutline.OFF;
		airFx = AirFx.OFF;
		skyStars = false;
		skyOrbs = false;
		skyAurora = false;
		skyRibbons = false;
		skySpiral = false;
		skyMeteors = false;
		emoteMask = 0;
		shaderLevel = 0;
		fogLevel = 0;
		rainOn = false;
	}

	/**
	 * Режим «Ваниль»: одной кнопкой выключает все визуалы и звуки мода. Прежние настройки запоминаются
	 * (и сохраняются в файл), при обратном включении возвращаются в точности как были.
	 */
	static void setVanilla(boolean on) {
		if (on == vanilla) {
			return;
		}
		if (on) {
			backup = toProps();
			vanilla = true;
			applyOff();
			try {
				// убрать то, что уже летает/играет прямо сейчас
				Pvp.reset();
				Emotes.reset();
				DeathFx.reset();
				JumpFx.reset();
			} catch (RuntimeException ignored) {
				// не критично
			}
		} else {
			if (backup != null) {
				apply(backup);
			}
			backup = null;
			vanilla = false;
		}
		save();
	}

	private static Properties toProps() {
		Properties p = new Properties();
		p.setProperty("death", death.name());
		p.setProperty("onlyMyKills", String.valueOf(onlyMyKills));
		p.setProperty("sound", String.valueOf(sound));
		p.setProperty("holeScale", String.valueOf(holeScale));
		p.setProperty("darkness", String.valueOf(darkness));
		p.setProperty("bolts", String.valueOf(bolts));
		p.setProperty("hats", String.valueOf(hats));
		p.setProperty("knifeOn", String.valueOf(knifeOn));
		p.setProperty("knifeHands", String.valueOf(knifeHands));
		p.setProperty("knifeHitSounds", String.valueOf(knifeHitSounds));
		p.setProperty("knifeSpeed", String.valueOf(knifeSpeed));
		p.setProperty("speedUnit", String.valueOf(speedUnit));
		p.setProperty("knifeSel", String.valueOf(knifeSel));
		for (int i = 0; i < SWORD_IDS.length; i++) {
			p.setProperty("knife_" + SWORD_IDS[i], knifeMap[i]);
		}
		p.setProperty("knifeSize", String.valueOf(knifeSize));
		p.setProperty("pickOn", String.valueOf(pickOn));
		p.setProperty("pickHands", String.valueOf(pickHands));
		p.setProperty("pickSounds", String.valueOf(pickSounds));
		p.setProperty("pickSize", String.valueOf(pickSize));
		p.setProperty("pickSpeed", String.valueOf(pickSpeed));
		p.setProperty("pickSwingSpeed", String.valueOf(pickSwingSpeed));
		p.setProperty("pickDetail", String.valueOf(pickDetail));
		p.setProperty("pickBright", String.valueOf(pickBright));
		p.setProperty("pickMineSnd", String.valueOf(pickMineSnd));
		p.setProperty("pickMineVol", String.valueOf(pickMineVol));
		p.setProperty("pickInspect", String.valueOf(pickInspect));
		p.setProperty("pickRing", String.valueOf(pickRing));
		p.setProperty("pickMineRing", String.valueOf(pickMineRing));
		p.setProperty("pickRingSize", String.valueOf(pickRingSize));
		p.setProperty("pickHitSndV2", String.valueOf(pickHitSnd));
		p.setProperty("pickDeathFx", String.valueOf(pickDeathFx));
		p.setProperty("pickReflect", String.valueOf(pickReflect));
		p.setProperty("pickSel", String.valueOf(pickSel));
		for (int i = 0; i < pickMap.length; i++) {
			p.setProperty((i < SWORD_IDS.length ? "pick_" : "pickp_") + SWORD_IDS[i % SWORD_IDS.length], pickMap[i]);
		}
		p.setProperty("arrowShahed", String.valueOf(arrowShahed));
		p.setProperty("arrowLanding", String.valueOf(arrowLanding));
		p.setProperty("arrowDelay", String.valueOf(arrowDelay));
		p.setProperty("backFirstPerson", String.valueOf(backFirstPerson));
		p.setProperty("maceFx", String.valueOf(maceFx));
		p.setProperty("skyStars", String.valueOf(skyStars));
		p.setProperty("skyOrbs", String.valueOf(skyOrbs));
		p.setProperty("skyAurora", String.valueOf(skyAurora));
		p.setProperty("skyRibbons", String.valueOf(skyRibbons));
		p.setProperty("skySpiral", String.valueOf(skySpiral));
		p.setProperty("skyMeteors", String.valueOf(skyMeteors));
		p.setProperty("skyColor", String.valueOf(skyColor));
		p.setProperty("skyAmount", String.valueOf(skyAmount));
		p.setProperty("meteorRate", String.valueOf(meteorRate));
		p.setProperty("hatPlayer", String.valueOf(hatPlayer));
		p.setProperty("hatClear", String.valueOf(hatClear));
		p.setProperty("hatMobSize", String.valueOf(hatMobSize));
		p.setProperty("hatPlayerSize", String.valueOf(hatPlayerSize));
		p.setProperty("aura", aura.name());
		p.setProperty("auraColor", String.valueOf(auraColor));
		p.setProperty("auraBright", String.valueOf(auraBright));
		p.setProperty("auraSize", String.valueOf(auraSize));
		p.setProperty("back", back.name());
		p.setProperty("backColor", String.valueOf(backColor));
		p.setProperty("backBright", String.valueOf(backBright));
		p.setProperty("backSize", String.valueOf(backSize));
		p.setProperty("jump", jump.name());
		p.setProperty("jumpColor", String.valueOf(jumpColor));
		p.setProperty("jumpBright", String.valueOf(jumpBright));
		p.setProperty("jumpSize", String.valueOf(jumpSize));
		p.setProperty("jumpTrail", String.valueOf(jumpTrail));
		p.setProperty("skin", skin.name());
		p.setProperty("quality", String.valueOf(quality));
		p.setProperty("hpBar", String.valueOf(hpBar));
		p.setProperty("mark", mark.name());
		p.setProperty("markColor", String.valueOf(markColor));
		p.setProperty("markSeconds", String.valueOf(markSeconds));
		p.setProperty("emoteMask", String.valueOf(emoteMask));
		p.setProperty("hitFx", hitFx.name());
		p.setProperty("hitFxColor", String.valueOf(hitFxColor));
		p.setProperty("hpSize", String.valueOf(hpSize));
		p.setProperty("glassSword", String.valueOf(glassSword));
		p.setProperty("blockOutline", blockOutline.name());
		p.setProperty("blockOutlineColor", String.valueOf(blockOutlineColor));
		p.setProperty("outlineWidth", String.valueOf(outlineWidth));
		p.setProperty("airFx", airFx.name());
		p.setProperty("airColor", String.valueOf(airColor));
		p.setProperty("airAmount", String.valueOf(airAmount));
		p.setProperty("airSize", String.valueOf(airSize));
		p.setProperty("shaderLevel", String.valueOf(shaderLevel));
		p.setProperty("shaderCold", String.valueOf(shaderCold));
		p.setProperty("fogLevel", String.valueOf(fogLevel));
		p.setProperty("rainOn", String.valueOf(rainOn));
		p.setProperty("rainDark", String.valueOf(rainDark));
		p.setProperty("rainClouds", String.valueOf(rainClouds));
		p.setProperty("rainDrops", String.valueOf(rainDrops));
		p.setProperty("rainOpt", String.valueOf(rainOpt));
		p.setProperty("rainBolts", String.valueOf(rainBolts));
		p.setProperty("rainBoltFreq", String.valueOf(rainBoltFreq));
		p.setProperty("rainFlash", String.valueOf(rainFlash));
		p.setProperty("rainThunderDelay", String.valueOf(rainThunderDelay));
		p.setProperty("rainVol", String.valueOf(rainVol));
		p.setProperty("thunderVol", String.valueOf(thunderVol));
		return p;
	}

	static void save() {
		Properties p = toProps();
		p.setProperty("vanilla", String.valueOf(vanilla && backup != null));
		if (vanilla && backup != null) {
			for (String k : backup.stringPropertyNames()) {
				p.setProperty("bak." + k, backup.getProperty(k));
			}
		}
		try (OutputStream os = Files.newOutputStream(file())) {
			p.store(os, "Black Hole Death. Меню настроек открывается клавишей I");
		} catch (IOException ignored) {
			// не критично
		}
	}

	private static boolean bool(Properties p, String k, boolean def) {
		String v = p.getProperty(k);
		return v == null ? def : Boolean.parseBoolean(v.trim());
	}

	private static float flt(Properties p, String k, float def) {
		String v = p.getProperty(k);
		if (v == null) {
			return def;
		}
		try {
			return Float.parseFloat(v.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static <E extends Enum<E>> E enumOf(E[] all, String name, E def) {
		if (name == null) {
			return def;
		}
		for (E e : all) {
			if (e.name().equals(name.trim())) {
				return e;
			}
		}
		return def;
	}
}
