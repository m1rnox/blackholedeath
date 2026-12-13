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
			double lim = Settings.HAT_DIST[Settings.quality];
			if (dx * dx + dy * dy + dz * dz > lim * lim) {
				continue;
			}
			float w = mob.getBbWidth();
			float h = mob.getBbHeight();
			float r = Math.min(1.6f, Math.max(0.36f, w * 0.85f)) * Settings.hatMobSize;
			float ht = r * 0.62f;
			float baseY = (float) (y + Math.min(h, mob.getEyeHeight() + 0.1f * h + 0.05f));
			drawHat(g, x, y + baseY - (float) y, z, r, ht, now);
		}
		if (Settings.hatPlayer && Tracker.PLAYER.init) {
			double x = Tracker.PLAYER.x(a), y = Tracker.PLAYER.y(a), z = Tracker.PLAYER.z(a);
			float top;
			switch (Settings.skin) {
				case SHREK -> top = 2.35f;
				case YODA -> top = 1.0f;
				case MINION -> top = 1.05f;
				default -> top = 1.8f;
			}
			double dx = cam.x - x, dy = cam.y - (y + top), dz = cam.z - z;
			// от первого лица шляпу не рисуем (она бы закрывала экран)
			if (dx * dx + dy * dy + dz * dz > 1.3 * 1.3) {
				float r = 0.42f * Settings.hatPlayerSize * (top < 1.2f ? 0.6f : top > 2f ? 1.3f : 1f);
				drawHat(g, x, y + top - 0.05f, z, r, r * 0.62f, now);
			}
		}
		g.ambient = oldAmbient;
	}

	private static final int[] PAL = new int[256];
	private static final int RINGS = 14;
	private static final int[] PALT = new int[256];
	private static final int[] COL = new int[(RINGS + 1) * 257];

	static {
		for (int i = 0; i < 256; i++) {
			int[] rgb = Gfx.hsvToRgb(i / 256f, 0.72f, 1f);
			PAL[i] = Gfx.argb(225, rgb[0], rgb[1], rgb[2]);
			PALT[i] = Gfx.argb(80, rgb[0], rgb[1], rgb[2]);
		}
	}

	/**
	 * Шляпа: слегка вогнутый конус, плетёная фактура (тонкие рёбра), плавный радужный перелив,
	 * мягкий блик и светлая кайма. Сетка гуще и нормали плавные, поэтому поверхность гладкая.
	 */
	private static void drawHat(Gfx g, double x, double baseY, double z, float r, float ht, long now) {
		final int sides = Gfx.q(40);
		final boolean clear = Settings.hatClear;
		final int[] pal = clear ? PALT : PAL;
		g.push();
		g.world(x, baseY, z);
		float hueShift = now * 0.00025f;
		float[][] t = Gfx.cs(sides);
		float[] cc = t[0], ss = t[1];
		int w = sides + 1;
		final float conc = 1.14f;
		float[] rr = new float[RINGS + 1], yy = new float[RINGS + 1], nr = new float[RINGS + 1], ny = new float[RINGS + 1];
		for (int i = 0; i <= RINGS; i++) {
			float u = i / (float) RINGS;
			rr[i] = r * (float) Math.pow(1f - u, conc);
			yy[i] = ht * u;
			float dr = -r * conc * (float) Math.pow(Math.max(1.0e-3f, 1f - u), conc - 1f);
			float nl = (float) Math.sqrt(ht * ht + dr * dr);
			nr[i] = ht / nl;
			ny[i] = -dr / nl;
		}
		// цвета и свет один раз на вершину сетки
		for (int i = 0; i <= RINGS; i++) {
			float u = i / (float) RINGS;
			float rib = 0.93f + 0.07f * (float) Math.cos(u * RINGS * Math.PI * 1.0);   // плетёные кольца
			for (int s = 0; s <= sides; s++) {
				float hue = ((float) s / sides + hueShift + u * 0.18f) % 1f;
				float weave = 0.965f + 0.035f * (float) Math.cos((s + (i & 1) * 0.5f) * Math.PI * 2.0 * 12.0 / sides);
				int base = Gfx.mul(pal[(int) (hue * 255f) & 255], rib * weave);
				COL[i * w + s] = g.shadeSoft(base, cc[s] * nr[i], ny[i], ss[s] * nr[i],
						rr[i] * cc[s], yy[i], rr[i] * ss[s], clear ? 0.1f : 0.34f, 0.22f);
			}
		}
		for (int i = 0; i < RINGS; i++) {
			float r0 = rr[i], r1 = rr[i + 1], y0 = yy[i], y1 = yy[i + 1];
			for (int s = 0; s < sides; s++) {
				float c0 = cc[s], s0 = ss[s], c1 = cc[s + 1], s1 = ss[s + 1];
				g.quad(Gfx.p(r0 * c0, y0, r0 * s0), Gfx.p(r0 * c1, y0, r0 * s1),
						Gfx.p(r1 * c1, y1, r1 * s1), Gfx.p(r1 * c0, y1, r1 * s0),
						COL[i * w + s], COL[i * w + s + 1], COL[(i + 1) * w + s + 1], COL[(i + 1) * w + s]);
			}
		}
		// светящийся обод и тонкая лента у основания
		g.torus(r, 0.014f + r * 0.028f, Gfx.q(40), 8, Gfx.argb(clear ? 120 : 215, 255, 255, 255), false);
		g.pop();
	}
}
