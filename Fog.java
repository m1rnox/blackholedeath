package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Туман: несколько полупрозрачных сфер вокруг камеры. Земля и стены перекрывают дальние сферы,
 * поэтому чем дальше предмет, тем он больше в дымке. Вверх туман редеет, небо остаётся чистым.
 */
final class Fog {
	private Fog() { }

	/** Число слоёв, ближний и дальний радиус, итоговая плотность вдали (0..1) для уровней Лёгкий/Средний/Густой. */
	private static final int[] COUNT = {10, 14, 20};
	private static final float[] R_NEAR = {12f, 8f, 5f};
	private static final float[] R_FAR = {72f, 76f, 80f};
	private static final float[] DENSITY = {0.42f, 0.65f, 0.85f};

	private static float[][] unit;
	private static float[] unitY;
	private static int gridB = -1, gridS = -1;

	private static void grid(int nb, int ns) {
		if (gridB == nb && gridS == ns) {
			return;
		}
		gridB = nb;
		gridS = ns;
		unit = new float[(nb + 1) * (ns + 1)][];
		unitY = new float[(nb + 1) * (ns + 1)];
		for (int i = 0; i <= nb; i++) {
			float lat = -Gfx.PI * 0.5f + Gfx.PI * i / nb;
			float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat);
			for (int j = 0; j <= ns; j++) {
				float lon = Gfx.TAU * j / ns;
				unit[i * (ns + 1) + j] = new float[] {cl * (float) Math.cos(lon), sl, cl * (float) Math.sin(lon)};
				unitY[i * (ns + 1) + j] = sl;
			}
		}
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.vanilla || Settings.fogLevel <= 0) {
			return;
		}
		int lv = Math.max(1, Math.min(3, Settings.fogLevel)) - 1;
		int nb = Settings.quality >= 1 ? 12 : 8, ns = Settings.quality >= 1 ? 24 : 16;
		grid(nb, ns);
		int count = Settings.quality >= 1 ? COUNT[lv] : Math.max(6, COUNT[lv] * 2 / 3);
		float baseA = 1f - (float) Math.pow(1f - DENSITY[lv], 1.0 / count);
		int cr, cg, cb;
		if (Settings.shaderCold) {
			cr = 92;
			cg = 106;
			cb = 158;
		} else {
			cr = 150;
			cg = 160;
			cb = 175;
		}
		float t = now * 0.0004f;
		g.push();
		g.world(cam.x, cam.y, cam.z);
		float[] a = new float[3], b = new float[3], c = new float[3], d = new float[3];
		int[] col = new int[(nb + 1) * (ns + 1)];
		for (int si = count - 1; si >= 0; si--) {
			float r = (R_NEAR[lv] + (R_FAR[lv] - R_NEAR[lv]) * si / (float) (count - 1)) * (1f + 0.035f * Gfx.fsin(t + si * 1.9f));
			for (int k = 0; k < col.length; k++) {
				float y = unitY[k];
				float up = Gfx.smooth((y - 0.05f) / 0.7f);
				float f = 1f - 0.82f * up;
				col[k] = Gfx.argb(Math.round(255f * baseA * f), cr, cg, cb);
			}
			for (int i = 0; i < nb; i++) {
				for (int j = 0; j < ns; j++) {
					int i0 = i * (ns + 1) + j, i1 = i0 + 1, i2 = i0 + ns + 1, i3 = i2 + 1;
					put(a, unit[i0], r);
					put(b, unit[i1], r);
					put(c, unit[i3], r);
					put(d, unit[i2], r);
					g.quad(a, b, c, d, col[i0], col[i1], col[i3], col[i2]);
				}
			}
		}
		g.pop();
	}

	private static void put(float[] o, float[] u, float r) {
		o[0] = u[0] * r;
		o[1] = u[1] * r;
		o[2] = u[2] * r;
	}
}
