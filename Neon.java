package com.blackholedeath;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Неоновый стиль интерфейса: тёмные скруглённые панели с цветной подсветкой. */
final class Neon {
	static final int BG = 0xFF0A141B;
	static final int ROW = 0xFF0F1D26;
	static final int ROW_HOVER = 0xFF15303D;
	static final int CYAN = 0xFF2FE6FF;
	static final int MAGENTA = 0xFFFF4FD8;
	static final int GREEN = 0xFF4DFFA8;
	static final int PURPLE = 0xFFB45CFF;
	static final int ORANGE = 0xFFFFA13D;
	static final int TEXT = 0xFFEAF6FF;
	static final int DIM = 0xFF7F98A6;

	private Neon() { }

	/** Прямоугольник со скруглёнными углами (радиус до 4). */
	static void rrect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if (r <= 0) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		for (int i = 0; i < r; i++) {
			int inset = r - (int) Math.round(Math.sqrt(r * r - (r - i - 0.5) * (r - i - 0.5)));
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
		}
		g.fill(x, y + r, x + w, y + h - r, color);
	}

	/** Панель с неоновой окантовкой: свечение снаружи, тонкая яркая линия, тёмная заливка. */
	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
		rrect(g, x - 2, y - 2, w + 4, h + 4, 6, withAlpha(accent, 38));
		rrect(g, x - 1, y - 1, w + 2, h + 2, 5, withAlpha(accent, 150));
		rrect(g, x, y, w, h, 4, withAlpha(BG, 255));
	}

	/** Общая прозрачность интерфейса (для плавного появления меню). 1 = обычная. */
	static float fade = 1f;

	static int withAlpha(int c, int a) {
		int aa = Math.round(a * fade);
		return (Math.max(0, Math.min(255, aa)) << 24) | (c & 0xFFFFFF);
	}

	/** Умножает альфа-канал цвета на k. */
	static int mulA(int c, float k) {
		int a = Math.round(((c >>> 24) & 255) * k * fade);
		return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF);
	}

	/** Цвет RGB из настроек (индекс цвета, яркость) в виде ARGB. */
	static int pick(int idx, long now) {
		int[] c = Settings.color(idx, now, 1f);
		return 0xFF000000 | (c[0] << 16) | (c[1] << 8) | c[2];
	}
}
