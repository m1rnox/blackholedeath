package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Объёмная обводка игрока: свечение с орбами, орбы, щупальца или кольца. */
final class Aura {
	private Aura() { }

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.aura == Settings.Aura.OFF || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		float a = Tracker.alpha(now);
		double px = Tracker.PLAYER.x(a), py = Tracker.PLAYER.y(a), pz = Tracker.PLAYER.z(a);
		// от первого лица камера внутри игрока - не рисуем
		double dx = cam.x - px, dy = cam.y - (py + 1.6), dz = cam.z - pz;
		if (dx * dx + dy * dy + dz * dz < 1.1 * 1.1) {
			return;
		}
		int[] rgb = Settings.color(Settings.auraColor, now, Settings.auraBright);
		float S = Settings.auraSize;
		float swing = (float) Math.sin(Tracker.phase(now)) * Tracker.amp(now) * 0.7f;
		float t = now * 0.001f;

		g.push();
		g.world(px, py, pz);
		g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
		switch (Settings.aura) {
			case GLOW -> {
				glowShell(g, rgb, S, swing, 1.10f, 80);
				glowShell(g, rgb, S, swing, 1.24f, 36);
				handOrbs(g, rgb, S, swing, t);
			}
			case ORBS -> orbs(g, rgb, S, t);
			case TENTACLES -> tentacles(g, rgb, S, t);
			case RINGS -> rings(g, rgb, S, t);
			default -> { }
		}
		g.pop();
	}

	private static void glowShell(Gfx g, int[] rgb, float S, float swing, float k, int alpha) {
		int c = Gfx.rgbA(rgb, alpha);
		float pulse = 1f + 0.03f * (float) Math.sin(g.now * 0.004);
		k *= pulse * S;
		// ноги
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.13f, 0.78f, 0f);
			g.rotX(side * swing);
			g.translate(0f, -0.39f, 0f);
			g.box(0.26f * k, 0.78f * k, 0.28f * k, c, false);
			g.pop();
		}
		// тело
		g.push();
		g.translate(0f, 1.16f, 0f);
		g.box(0.52f * k, 0.76f * k, 0.28f * k, c, false);
		g.pop();
		// руки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.38f, 1.46f, 0f);
			g.rotX(-side * swing);
			g.translate(0f, -0.36f, 0f);
			g.box(0.26f * k, 0.76f * k, 0.28f * k, c, false);
			g.pop();
		}
		// голова
		g.push();
		g.translate(0f, 1.74f, 0f);
		g.box(0.52f * k, 0.52f * k, 0.52f * k, c, false);
		g.pop();
	}

	private static void handOrbs(Gfx g, int[] rgb, float S, float swing, float t) {
		for (int side = -1; side <= 1; side += 2) {
			float th = -side * swing;
			float hy = 1.46f - 0.74f * (float) Math.cos(th);
			float hz = -0.74f * (float) Math.sin(th);
			float hx = side * 0.38f;
			for (int i = 0; i < 3; i++) {
				float ang = t * 2.2f * (side > 0 ? 1 : -1) + i * Gfx.TAU / 3f;
				float ox = hx + (float) Math.cos(ang) * 0.3f * S;
				float oy = hy + (float) Math.sin(ang * 1.3f) * 0.22f * S;
				float oz = hz + (float) Math.sin(ang) * 0.3f * S;
				orb(g, rgb, ox, oy, oz, 0.09f * S);
			}
			// большая сфера вокруг кисти
			orb(g, rgb, hx, hy, hz, 0.14f * S);
		}
	}

	private static void orbs(Gfx g, int[] rgb, float S, float t) {
		for (int i = 0; i < 12; i++) {
			float ang = t * (1.4f + (i % 3) * 0.4f) + i * Gfx.TAU / 12f;
			float rad = (0.75f + 0.18f * (i % 3)) * S;
			float y = 0.95f + 0.7f * (float) Math.sin(t * 0.9f + i * 1.3f) * S;
			orb(g, rgb, (float) Math.cos(ang) * rad, y, (float) Math.sin(ang) * rad, 0.1f * S);
			// хвост
			for (int k = 1; k <= 3; k++) {
				float a2 = ang - k * 0.18f;
				orb(g, rgb, (float) Math.cos(a2) * rad, y, (float) Math.sin(a2) * rad, 0.1f * S * (1f - k * 0.22f));
			}
		}
	}

	private static void orb(Gfx g, int[] rgb, float x, float y, float z, float r) {
		g.push();
		g.translate(x, y, z);
		g.sphere(r * 1.9f, r * 1.9f, r * 1.9f, Gfx.rgbA(rgb, 70), 8, 12, false);
		g.sphere(r, r, r, Gfx.argb(235, Math.min(255, (rgb[0] + 255) / 2), Math.min(255, (rgb[1] + 255) / 2), Math.min(255, (rgb[2] + 255) / 2)), 10, 14, false);
		g.pop();
	}

	private static void rings(Gfx g, int[] rgb, float S, float t) {
		for (int i = 0; i < 3; i++) {
			g.push();
			g.translate(0f, 0.95f, 0f);
			g.rotY(t * (1.2f + i * 0.5f) * (i % 2 == 0 ? 1 : -1));
			g.rotX(0.5f + i * 0.85f);
			g.torus((0.95f + i * 0.2f) * S, 0.03f * S, 56, 8, Gfx.rgbA(rgb, 215), false);
			g.torus((0.95f + i * 0.2f) * S, 0.09f * S, 56, 8, Gfx.rgbA(rgb, 60), false);
			g.pop();
		}
	}

	private static void tentacles(Gfx g, int[] rgb, float S, float t) {
		float oldAmbient = g.ambient;
		g.ambient = 0.5f;
		int base = Gfx.argb(255, Math.round(rgb[0] * 0.78f), Math.round(rgb[1] * 0.78f), Math.round(rgb[2] * 0.78f));
		int light = Gfx.argb(255, Math.min(255, Math.round(rgb[0] * 1.0f + 40)), Math.min(255, Math.round(rgb[1] * 1.0f + 40)), Math.min(255, Math.round(rgb[2] * 1.0f + 40)));
		final int n = 8;
		final int segs = 16;
		for (int i = 0; i < n; i++) {
			float ang = (i - (n - 1) / 2f) * 0.5f;
			float ax = (float) Math.sin(ang) * 0.3f;
			float ay = 1.0f + (i % 3) * 0.22f;
			float az = -0.16f;
			float[] d0 = {(float) Math.sin(ang) * 0.8f, 0.45f + 0.3f * (i % 2), -0.9f};
			float dl = (float) Math.sqrt(d0[0] * d0[0] + d0[1] * d0[1] + d0[2] * d0[2]);
			d0[0] /= dl;
			d0[1] /= dl;
			d0[2] /= dl;
			float[] prev = null;
			for (int k = 0; k <= segs; k++) {
				float s = k / (float) segs;
				float len = 0.14f * k * S;
				float amp = s * s * 1.5f * S;
				float ox = (float) Math.sin(t * 1.9f + i * 1.7f + s * 5.5f) * 0.35f * amp;
				float oy = (float) Math.cos(t * 1.6f + i * 2.3f + s * 4.2f) * 0.3f * amp + s * s * 0.5f * S;
				float oz = (float) Math.sin(t * 1.3f + i * 0.9f + s * 3.8f) * 0.3f * amp;
				float[] pt = Gfx.p(ax + d0[0] * len + ox, ay + d0[1] * len + oy, az + d0[2] * len + oz);
				float rad = Gfx.lerp(0.07f, 0.012f, s) * S;
				if (prev != null) {
					g.tube(prev, pt, Gfx.lerp(0.07f, 0.012f, (k - 1) / (float) segs) * S, rad, 8, (k % 2 == 0) ? base : light, true);
				}
				g.push();
				g.translate(pt[0], pt[1], pt[2]);
				g.sphere(rad, rad, rad, base, 6, 8, true);
				g.pop();
				prev = pt;
			}
		}
		g.ambient = oldAmbient;
	}
}
