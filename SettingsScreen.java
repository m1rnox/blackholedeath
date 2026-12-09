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
	private static int page = 0;
	private static final String[] TABS = {"Смерть", "Обводка", "Спина", "Прыжок", "PvP", "Эмоции", "Скин / FPS"};
	private static final int[] ACCENT = {Neon.CYAN, Neon.MAGENTA, Neon.GREEN, Neon.PURPLE, Neon.ORANGE, Neon.CYAN, Neon.MAGENTA};

	private static final class Item {
		final String label;
		final Supplier<String> value;
		final Supplier<Boolean> toggle;
		final Supplier<Integer> swatch;
		final Runnable action;
		int x, y, w, h;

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
	private int pages = 1;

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
			}
			case 4 -> {
				l.add(toggle("Здоровье цели под прицелом", () -> Settings.hpBar, () -> Settings.hpBar = !Settings.hpBar));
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
				l.add(new Item("Мечи: прозрачное стекло с неоновой обводкой (встроено в мод)", null, null, null, null));
			}
			case 5 -> {
				l.add(new Item("Зажмите B, двиньте мышью, отпустите B. Смотреть танец: F5.", null, null, null, null));
				for (int i = 0; i < Emotes.NAMES.length; i++) {
					final int bit = 1 << i;
					final String nm = Emotes.NAMES[i];
					l.add(toggle("Эмоция: " + nm, () -> (Settings.emoteMask & bit) != 0, () -> Settings.emoteMask ^= bit));
				}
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
		this.clearWidgets();
		items.clear();
		tabRects.clear();

		pw = Math.min(this.width - 16, 660);
		ph = Math.min(this.height - 16, 400);
		px = (this.width - pw) / 2;
		py = (this.height - ph) / 2;
		int side = Math.min(150, pw / 4);
		cx0 = px + side + 18;
		cy0 = py + 44;
		cw = pw - side - 30;
		ch = ph - 44 - 50;

		// вкладки
		int th = Math.min(34, (ph - 100) / TABS.length);
		for (int i = 0; i < TABS.length; i++) {
			final int idx = i;
			int ty = py + 44 + i * (th + 4);
			tabRects.add(new int[] {px + 10, ty, side, th});
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				tab = idx;
				page = 0;
				build();
			}).bounds(px + 10, ty, side, th).build());
		}

		// строки
		List<Item> all = tabItems();
		int rh = Math.max(24, Math.min(34, ch / 6 - 6)), gap = 6;
		int perPage = Math.max(1, (ch + gap) / (rh + gap));
		pages = Math.max(1, (all.size() + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));
		for (int i = page * perPage; i < Math.min(all.size(), (page + 1) * perPage); i++) {
			Item it = all.get(i);
			it.x = cx0;
			it.y = cy0 + (i - page * perPage) * (rh + gap);
			it.w = cw;
			it.h = rh;
			items.add(it);
			if (it.action != null) {
				this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
					it.action.run();
					Settings.save();
				}).bounds(it.x, it.y, it.w, it.h).build());
			}
		}

		// листание
		int by = py + ph - 38;
		prevRect = new int[] {cx0, by, 36, 26};
		nextRect = new int[] {cx0 + 44, by, 36, 26};
		if (pages > 1) {
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				page = (page + pages - 1) % pages;
				build();
			}).bounds(prevRect[0], prevRect[1], prevRect[2], prevRect[3]).build());
			this.addRenderableWidget(Button.builder(Component.literal(""), b -> {
				page = (page + 1) % pages;
				build();
			}).bounds(nextRect[0], nextRect[1], nextRect[2], nextRect[3]).build());
		}
		doneRect = new int[] {px + pw - 150, by, 136, 26};
		this.addRenderableWidget(Button.builder(Component.literal(""), b -> this.onClose())
				.bounds(doneRect[0], doneRect[1], doneRect[2], doneRect[3]).build());
	}

	// ------------------------------------------------------------------ рисование

	private static boolean in(int[] r, int mx, int my) {
		return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
	}

	/** Закрашиваем кнопку Minecraft под нашей отрисовкой. */
	private static void cover(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, Neon.BG);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		long now = System.nanoTime() / 1_000_000L;
		int accent = ACCENT[Math.max(0, Math.min(tab, ACCENT.length - 1))];

		// затемнение и главная панель
		g.fill(0, 0, this.width, this.height, 0xE6040810);
		Neon.panel(g, px, py, pw, ph, accent);

		// заголовок с неоновой тенью
		String title = "BLACK HOLE DEATH";
		g.text(this.font, title, px + 15, py + 13, Neon.withAlpha(Neon.MAGENTA, 255), false);
		g.text(this.font, title, px + 14, py + 12, Neon.CYAN, false);
		String sub = "настройки  [I]";
		g.text(this.font, sub, px + pw - 14 - this.font.width(sub), py + 12, Neon.DIM, false);
		g.fill(px + 10, py + 30, px + pw - 10, py + 31, Neon.withAlpha(accent, 170));

		// вкладки
		for (int i = 0; i < tabRects.size(); i++) {
			int[] r = tabRects.get(i);
			cover(g, r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2);
			boolean sel = i == tab;
			boolean hov = in(r, mouseX, mouseY);
			int ac = ACCENT[i];
			Neon.rrect(g, r[0], r[1], r[2], r[3], 4, sel ? Neon.withAlpha(ac, 255) : Neon.withAlpha(ac, hov ? 140 : 70));
			Neon.rrect(g, r[0] + 1, r[1] + 1, r[2] - 2, r[3] - 2, 3, sel ? Neon.withAlpha(ac, 70) : (hov ? Neon.ROW_HOVER : Neon.ROW));
			int tx = r[0] + 10;
			g.text(this.font, TABS[i], tx, r[1] + (r[3] - 8) / 2, sel ? 0xFFFFFFFF : Neon.TEXT, sel);
		}

		// строки
		for (Item it : items) {
			cover(g, it.x - 1, it.y - 1, it.w + 2, it.h + 2);
			boolean hov = it.action != null && mouseX >= it.x && mouseX < it.x + it.w && mouseY >= it.y && mouseY < it.y + it.h;
			int ty = it.y + (it.h - 8) / 2;
			if (it.action == null) {
				// пояснение
				Neon.rrect(g, it.x, it.y, it.w, it.h, 4, Neon.withAlpha(accent, 40));
				Neon.rrect(g, it.x + 1, it.y + 1, it.w - 2, it.h - 2, 3, Neon.ROW);
				g.text(this.font, it.label, it.x + 12, ty, Neon.DIM, false);
				continue;
			}
			Neon.rrect(g, it.x, it.y, it.w, it.h, 4, Neon.withAlpha(accent, hov ? 230 : 90));
			Neon.rrect(g, it.x + 1, it.y + 1, it.w - 2, it.h - 2, 3, hov ? Neon.ROW_HOVER : Neon.ROW);
			g.text(this.font, it.label, it.x + 12, ty, Neon.TEXT, false);
			String val = it.value == null ? "" : it.value.get();
			int vw = this.font.width(val);
			if (it.toggle != null) {
				boolean on = it.toggle.get();
				int sw = 38, sh = 16, sx = it.x + it.w - sw - 12, sy = it.y + (it.h - sh) / 2;
				int ac = on ? Neon.GREEN : 0xFF3A4652;
				Neon.rrect(g, sx - 1, sy - 1, sw + 2, sh + 2, 5, Neon.withAlpha(ac, on ? 120 : 80));
				Neon.rrect(g, sx, sy, sw, sh, 4, on ? Neon.withAlpha(Neon.GREEN, 70) : 0xFF121C25);
				int kx = on ? sx + sw - sh + 2 : sx + 2;
				Neon.rrect(g, kx, sy + 2, sh - 4, sh - 4, 3, on ? Neon.GREEN : Neon.DIM);
			} else {
				int vx = it.x + it.w - 12 - vw;
				if (it.swatch != null) {
					int c = Neon.pick(it.swatch.get(), now);
					g.fill(vx - 20, it.y + (it.h - 12) / 2 - 1, vx - 6, it.y + (it.h + 12) / 2 + 1, Neon.withAlpha(c, 120));
					g.fill(vx - 19, it.y + (it.h - 12) / 2, vx - 7, it.y + (it.h + 12) / 2, c);
				}
				g.text(this.font, val, vx, ty, accent, false);
			}
		}

		// страницы
		if (pages > 1) {
			drawSmall(g, prevRect, "<", mouseX, mouseY, accent);
			drawSmall(g, nextRect, ">", mouseX, mouseY, accent);
			g.text(this.font, (page + 1) + " / " + pages, nextRect[0] + 48, nextRect[1] + 9, Neon.DIM, false);
		}
		cover(g, doneRect[0] - 1, doneRect[1] - 1, doneRect[2] + 2, doneRect[3] + 2);
		boolean dh = in(doneRect, mouseX, mouseY);
		Neon.rrect(g, doneRect[0], doneRect[1], doneRect[2], doneRect[3], 4, Neon.withAlpha(Neon.GREEN, dh ? 255 : 160));
		Neon.rrect(g, doneRect[0] + 1, doneRect[1] + 1, doneRect[2] - 2, doneRect[3] - 2, 3, dh ? Neon.withAlpha(Neon.GREEN, 70) : Neon.ROW);
		String done = "Готово";
		g.text(this.font, done, doneRect[0] + (doneRect[2] - this.font.width(done)) / 2, doneRect[1] + 9, 0xFFFFFFFF, true);
	}

	private void drawSmall(GuiGraphicsExtractor g, int[] r, String s, int mx, int my, int accent) {
		cover(g, r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2);
		boolean h = in(r, mx, my);
		Neon.rrect(g, r[0], r[1], r[2], r[3], 4, Neon.withAlpha(accent, h ? 255 : 120));
		Neon.rrect(g, r[0] + 1, r[1] + 1, r[2] - 2, r[3] - 2, 3, h ? Neon.ROW_HOVER : Neon.ROW);
		g.text(this.font, s, r[0] + (r[2] - this.font.width(s)) / 2, r[1] + 9, 0xFFFFFFFF, false);
	}
}
