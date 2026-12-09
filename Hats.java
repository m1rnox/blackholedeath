package com.blackholedeath;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Радужная полупрозрачная китайская шляпа на каждом мобе. */
final class Hats {
	private Hats() { }

	static void render(Gfx g, long now, Vec3 cam) {
		if (!Settings.hats) {
			return;
		}
		float a = Tracker.alpha(now);
		float oldAmbient = g.ambient;
		g.ambient = 0.72f;
		for (Mob mob : Tracker.MOBS.values()) {
			if (mob.isRemoved() || mob.isDeadOrDying() || mob.isInvisible()) {
				continue;
			}
			Tracker.Snap s = Tracker.SNAPS.get(mob.getId());
			if (s == null || !s.init) {
				continue;
			}
			double x = s.x(a), y = s.y(a), z = s.z(a);
			double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
			if (dx * dx + dy * dy + dz * dz > 48.0 * 48.0) {
				continue;
			}
			float w = mob.getBbWidth();
			float h = mob.getBbHeight();
			float r = Math.min(1.6f, Math.max(0.36f, w * 0.85f));
			float ht = r * 0.62f;
			float baseY = (float) (y + Math.min(h, mob.getEyeHeight() + 0.1f * h + 0.05f));
			drawHat(g, x, y + baseY - (float) y, z, r, ht, now);
		}
		g.ambient = oldAmbient;
	}

	private static void drawHat(Gfx g, double x, double baseY, double z, float r, float ht, long now) {
		final int sides = 32;
		final int rings = 7;
		g.push();
		g.world(x, baseY, z);
		float hueShift = now * 0.00025f;
		for (int i = 0; i < rings; i++) {
			float u0 = i / (float) rings, u1 = (i + 1) / (float) rings;
			float r0 = r * (float) Math.pow(1f - u0, 0.95), r1 = r * (float) Math.pow(1f - u1, 0.95);
			float y0 = ht * (float) Math.pow(u0, 1.1), y1 = ht * (float) Math.pow(u1, 1.1);
			float slope = r / ht;
			for (int s = 0; s < sides; s++) {
				float a0 = Gfx.TAU * s / sides, a1 = Gfx.TAU * (s + 1) / sides;
				float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
				float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
				int k00 = hatColor(g, a0, u0, hueShift, c0, slope, s0);
				int k10 = hatColor(g, a1, u0, hueShift, c1, slope, s1);
				int k11 = hatColor(g, a1, u1, hueShift, c1, slope, s1);
				int k01 = hatColor(g, a0, u1, hueShift, c0, slope, s0);
				g.quad(Gfx.p(r0 * c0, y0, r0 * s0), Gfx.p(r0 * c1, y0, r0 * s1),
						Gfx.p(r1 * c1, y1, r1 * s1), Gfx.p(r1 * c0, y1, r1 * s0),
						k00, k10, k11, k01);
			}
		}
		// светящийся обод
		g.torus(r, 0.015f + r * 0.03f, 40, 6, Gfx.argb(210, 255, 255, 255), false);
		g.pop();
	}

	private static int hatColor(Gfx g, float ang, float u, float hueShift, float nx, float ny, float nz) {
		float hue = (ang / Gfx.TAU + hueShift + u * 0.18f) % 1f;
		int c = Gfx.hsv(hue, 0.75f, 1f, 225);
		return g.shade(c, nx, ny, nz);
	}
}
