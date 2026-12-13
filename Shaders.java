package com.blackholedeath;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Экранные шейдеры (пост-обработка кадра): цветокор «как на видео» + свечение.
 * Сами шейдеры лежат в ресурсах мода (assets/blackholedeath/post_effect и shaders/post).
 * Подключаются к игре через GameRenderer; все обращения в try/catch, поэтому при любой ошибке
 * игра не падает, а просто работает запасной вариант (виньетка и лёгкий тон на экране).
 */
final class Shaders {
	private Shaders() { }

	private static final String[] LV = {"low", "mid", "high"};
	private static boolean tried;
	private static boolean ok;
	private static Method setM;
	private static Method clearM;
	private static Field rendererF;
	private static Field idF;
	private static String applied;
	private static long lastPush;
	private static String note = "";

	/** Нашёлся ли способ подключить настоящий экранный шейдер. */
	static boolean available() {
		init();
		return ok;
	}

	static String statusLine() {
		init();
		if (Settings.shaderLevel <= 0) {
			return "Шейдеры выключены.";
		}
		return ok ? "Экранный шейдер подключён к игре." : "Шейдер не подключился (" + note + "). Работает запасной вариант: виньетка и тон.";
	}

	/** Имя эффекта, который сейчас нужен (null = ничего). */
	static String wanted() {
		if (Settings.vanilla || Settings.shaderLevel <= 0) {
			return null;
		}
		int lv = Math.max(1, Math.min(3, Settings.shaderLevel)) - 1;
		return "bhd_" + (Settings.shaderCold ? "cold" : "neutral") + "_" + LV[lv];
	}

	private static void init() {
		if (tried) {
			return;
		}
		tried = true;
		try {
			Class<?> gr = Class.forName("net.minecraft.client.renderer.GameRenderer");
			for (Method m : gr.getDeclaredMethods()) {
				String n = m.getName();
				Class<?>[] pt = m.getParameterTypes();
				if (n.equals("setPostEffect") && pt.length == 1 && pt[0] == Identifier.class) {
					setM = m;
				} else if (n.equals("clearPostEffect") && pt.length == 0) {
					clearM = m;
				}
			}
			if (setM == null) {
				for (Method m : gr.getDeclaredMethods()) {
					Class<?>[] pt = m.getParameterTypes();
					if (m.getName().toLowerCase().contains("posteffect") && pt.length == 1 && pt[0] == Identifier.class
							&& m.getReturnType() == void.class) {
						setM = m;
						break;
					}
				}
			}
			for (Field f : gr.getDeclaredFields()) {
				if (f.getType() == Identifier.class && f.getName().toLowerCase().contains("posteffect")) {
					idF = f;
					idF.setAccessible(true);
				}
			}
			rendererF = Minecraft.class.getDeclaredField("gameRenderer");
			rendererF.setAccessible(true);
			if (setM == null) {
				note = "не найден метод подключения";
				return;
			}
			setM.setAccessible(true);
			if (clearM != null) {
				clearM.setAccessible(true);
			}
			ok = true;
		} catch (Throwable t) {
			note = "ошибка: " + t.getClass().getSimpleName();
			System.err.println("[blackholedeath] shaders unavailable: " + t);
			ok = false;
		}
	}

	/** Вызывать каждый тик клиента. */
	static void tick(Minecraft mc) {
		String w = wanted();
		if (w == null && applied == null) {
			return;
		}
		init();
		if (!ok) {
			applied = null;
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		try {
			Object gr = rendererF.get(mc);
			if (gr == null) {
				return;
			}
			if (w == null) {
				if (clearM != null) {
					clearM.invoke(gr);
				}
				applied = null;
				return;
			}
			boolean need = !Objects.equals(w, applied);
			if (!need) {
				if (idF != null) {
					Object cur = idF.get(gr);
					need = cur == null || !cur.toString().equals("blackholedeath:" + w);
				} else {
					need = now - lastPush > 3000;
				}
			}
			if (need) {
				setM.invoke(gr, Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, w));
				applied = w;
				lastPush = now;
			}
		} catch (Throwable t) {
			note = "ошибка: " + t.getClass().getSimpleName();
			System.err.println("[blackholedeath] shader switch failed: " + t);
			ok = false;
			applied = null;
		}
	}

	// ------------------------------------------------------------ экранный «вид» (виньетка и запасной тон)

	/**
	 * Рисуется поверх мира, но под панелью предметов: тёмные края (виньетка).
	 * Если настоящий шейдер не подключился, добавляется ещё и холодный тон.
	 */
	static void extractLook(GuiGraphicsExtractor g, int w, int h) {
		if (Settings.vanilla || Settings.shaderLevel <= 0) {
			return;
		}
		boolean real = available();
		float strength = Settings.shaderCold ? 0.62f + 0.08f * Settings.shaderLevel : 0.30f + 0.05f * Settings.shaderLevel;
		if (!real && Settings.shaderCold) {
			int ha = 34 + 6 * Settings.shaderLevel;
			g.fill(0, 0, w, h, (ha << 24) | 0x1C2E7A);
		} else if (!real) {
			g.fill(0, 0, w, h, (12 << 24) | 0x101018);
		}
		int layers = 22;
		int ins = Math.round(Math.min(w, h) * 0.30f);
		float a = 1f - (float) Math.pow(1f - strength, 1.0 / layers);
		int ai = Math.max(1, Math.round(a * 255f));
		int col = (ai << 24) | (Settings.shaderCold ? 0x040818 : 0x000000);
		for (int k = 0; k < layers; k++) {
			int i = Math.max(1, Math.round(ins * (layers - k) / (float) layers));
			g.fill(0, 0, w, i, col);
			g.fill(0, h - i, w, h, col);
			g.fill(0, i, i, h - i, col);
			g.fill(w - i, i, w, h - i, col);
		}
		// углы темнее, как у круглой виньетки
		int cs = Math.round(Math.min(w, h) * 0.42f);
		int m = 10;
		float a2 = 1f - (float) Math.pow(1f - strength * 0.55f, 1.0 / m);
		int col2 = (Math.max(1, Math.round(a2 * 255f)) << 24) | (Settings.shaderCold ? 0x040818 : 0x000000);
		for (int k = 0; k < m; k++) {
			int sz = Math.max(1, Math.round(cs * (m - k) / (float) m));
			g.fill(0, 0, sz, sz, col2);
			g.fill(w - sz, 0, w, sz, col2);
			g.fill(0, h - sz, sz, h, col2);
			g.fill(w - sz, h - sz, w, h, col2);
		}
	}
}
