package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Частицы, случайно летающие в воздухе вокруг вас. Без хранения состояния: каждая частица считается по номеру и времени
 * и "заворачивается" в куб вокруг камеры, поэтому их всегда видно и ничего не накапливается.
 */
final class AirFx {
	private static final float L = 30f, H = 16f;
	private static final int[] BASE = {45, 85, 140};
	private static final float[] SIZE = {0.7f, 1.0f, 1.55f};

	// формы-контуры: вершины и рёбра
	private static final float[][] OCTA = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
	private static final int[][] OCTA_E = {{0, 2}, {0, 3}, {0, 4}, {0, 5}, {1, 2}, {1, 3}, {1, 4}, {1, 5}, {2, 4}, {2, 5}, {3, 4}, {3, 5}};
	private static final float[][] CUBE = {{-1, -1, -1}, {1, -1, -1}, {1, 1, -1}, {-1, 1, -1}, {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}};
	private static final int[][] CUBE_E = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

	private AirFx() { }

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		Settings.AirFx mode = Settings.airFx;
		if (mode == Settings.AirFx.OFF || mc.player == null) {
			return;
		}
		int n = Math.round(BASE[Settings.airAmount] * (0.45f + 0.55f * Settings.particles()));
		if (mode == Settings.AirFx.CRYSTALS || mode == Settings.AirFx.CUBES) {
			n = Math.round(n * 0.7f);
		}
		float sizeMul = SIZE[Settings.airSize];
		float t = now * 0.001f;
		float[] cl = {0f, 0f, 0f};
		g.push();
		g.world(cam.x, cam.y, cam.z); // координаты частиц считаем относительно камеры
		int[] fixed = Settings.color(Settings.airColor, now, 1f);
		boolean rainbow = Settings.airColor >= 9;
		for (int i = 0; i < n; i++) {
			float vx = (ExplosionFx.rh(i, 4) - 0.5f) * 0.8f;
			float vz = (ExplosionFx.rh(i, 6) - 0.5f) * 0.8f;
			float vy = (ExplosionFx.rh(i, 5) - 0.5f) * 0.35f;
			if (mode == Settings.AirFx.SNOW) {
				vy = -0.7f - 0.5f * ExplosionFx.rh(i, 7);
			} else if (mode == Settings.AirFx.EMBERS) {
				vy = 0.6f + 0.7f * ExplosionFx.rh(i, 7);
			}
			float sway = Gfx.fsin(t * (0.4f + ExplosionFx.rh(i, 8)) + i) * 0.6f;
			double dx = ExplosionFx.rh(i, 1) * L + vx * t + sway - cam.x;
			double dy = ExplosionFx.rh(i, 2) * H + vy * t - cam.y;
			double dz = ExplosionFx.rh(i, 3) * L + vz * t + Gfx.fcos(t * 0.5f + i) * 0.5f - cam.z;
			dx -= L * Math.floor(dx / L + 0.5);
			dz -= L * Math.floor(dz / L + 0.5);
			dy -= H * Math.floor(dy / H + 0.35);
			float x = (float) dx, y = (float) dy, z = (float) dz;
			float dist = (float) Math.sqrt(x * x + y * y + z * z);
			if (dist < 0.8f || dist > 15f) {
				continue;
			}
			float fade = Gfx.smooth((dist - 0.8f) / 1.6f) * (1f - Gfx.smooth((dist - 9f) / 6f));
			if (fade < 0.02f) {
				continue;
			}
			int[] rgb = fixed;
			if (rainbow) {
				rgb = Gfx.hsvToRgb((ExplosionFx.rh(i, 9) + t * 0.05f) % 1f, 0.8f, 1f);
			}
			float tw = 0.65f + 0.35f * Gfx.fsin(t * (1.5f + 2f * ExplosionFx.rh(i, 10)) + i * 1.3f);
			float s = (0.2f + 0.32f * ExplosionFx.rh(i, 11)) * sizeMul;
			switch (mode) {
				case CRYSTALS, CUBES -> wire(g, cl, x, y, z, s, t, i, rgb, fade * tw, mode == Settings.AirFx.CUBES);
				case STARS -> Pvp.star(g, cl, x, y, z, s * 0.55f, rgb, fade * tw);
				case FIREFLIES -> {
					float p = 0.35f + 0.65f * Gfx.smooth(0.5f + 0.5f * Gfx.fsin(t * 1.6f + i * 2.1f));
					g.disc(Gfx.p(x, y, z), s * 0.9f, cl, glow(rgb, 200 * p * fade, 60), glow(rgb, 0, 0));
					g.billboard(Gfx.p(x, y, z), s * 0.14f, cl, glow(rgb, 255 * p * fade, 120));
				}
				case SNOW -> {
					g.billboard(Gfx.p(x, y, z), s * 0.22f, cl, glow(rgb, 235 * fade, 140));
					g.disc(Gfx.p(x, y, z), s * 0.55f, cl, glow(rgb, 70 * fade, 40), glow(rgb, 0, 0));
				}
				default -> { // EMBERS
					g.ribbon(Gfx.p(x, y - s * 0.7f, z), Gfx.p(x, y + s * 0.7f, z), s * 0.07f, cl, glow(rgb, 220 * fade * tw, 90));
					g.disc(Gfx.p(x, y, z), s * 0.7f, cl, glow(rgb, 110 * fade * tw, 20), glow(rgb, 0, 0));
				}
			}
		}
		g.pop();
	}

	private static int glow(int[] rgb, float a, int lift) {
		return Gfx.argb(Math.max(0, Math.min(255, Math.round(a))), Math.min(255, rgb[0] + lift), Math.min(255, rgb[1] + lift), Math.min(255, rgb[2] + lift));
	}

	/** Вращающийся контур: октаэдр, вытянутая бипирамида, брусок или куб. */
	private static void wire(Gfx g, float[] cl, float cx, float cy, float cz, float s, float t, int i, int[] rgb, float a, boolean cubes) {
		float[][] v;
		int[][] e;
		float sx = 1f, sy = 1f, sz = 1f;
		float shape = ExplosionFx.rh(i, 12);
		if (cubes) {
			v = CUBE;
			e = CUBE_E;
			sx = 0.55f;
			sy = 0.55f;
			sz = 0.55f;
		} else if (shape < 0.45f) {
			v = OCTA;
			e = OCTA_E;
		} else if (shape < 0.75f) {
			v = OCTA;
			e = OCTA_E;
			sy = 1.7f;
			sx = 0.7f;
			sz = 0.7f;
		} else {
			v = CUBE;
			e = CUBE_E;
			sx = 0.9f;
			sy = 0.4f;
			sz = 0.6f;
		}
		float ay = t * (0.35f + 0.6f * ExplosionFx.rh(i, 13)) * (ExplosionFx.rh(i, 14) < 0.5f ? -1f : 1f) + i;
		float ax = t * (0.25f + 0.5f * ExplosionFx.rh(i, 15)) + i * 0.7f;
		float cyw = Gfx.fcos(ay), syw = Gfx.fsin(ay), cxp = Gfx.fcos(ax), sxp = Gfx.fsin(ax);
		float[][] w = new float[v.length][];
		for (int k = 0; k < v.length; k++) {
			float px = v[k][0] * sx * s, py = v[k][1] * sy * s, pz = v[k][2] * sz * s;
			float rx = px * cyw + pz * syw, rz = -px * syw + pz * cyw; // вокруг Y
			float ry = py * cxp - rz * sxp, rz2 = py * sxp + rz * cxp; // вокруг X
			w[k] = Gfx.p(cx + rx, cy + ry, cz + rz2);
		}
		int core = glow(rgb, 215 * a, 70);
		float hw = 0.011f + 0.01f * s;
		for (int[] ed : e) {
			g.ribbon(w[ed[0]], w[ed[1]], hw, cl, core);
		}
		g.disc(Gfx.p(cx, cy, cz), s * 1.5f, cl, glow(rgb, 85 * a, 0), glow(rgb, 0, 0));
	}
}
