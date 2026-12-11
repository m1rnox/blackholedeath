package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Вкладка "Небо": плавные частицы в небе (звёзды, светящиеся шары, северное сияние, ленты света, спираль из пикселей)
 * и случайные метеориты. Состояния нет: всё считается по времени и номеру частицы, координаты относительно камеры.
 */
final class SkyFx {
	private static final float[] AMOUNT = {0.5f, 1.0f, 1.8f};
	private static final int[][] STAR_COL = {{210, 225, 255}, {255, 240, 205}, {190, 200, 255}, {255, 205, 235}, {200, 255, 240}};
	private static final int[][] ORB_COL = {{120, 190, 255}, {255, 150, 220}, {170, 140, 255}, {120, 255, 220}, {255, 210, 140}};
	private static long lastMeteorSlot = Long.MIN_VALUE;
	/** Куда смотрит игрок: всё, что заметно в стороне от взгляда (за спиной), не рисуем. */
	private static float lx, ly, lz;
	private static boolean cull;
	private static int quality;

	/** Видна ли точка p (координаты относительно камеры) в широком конусе взгляда. */
	private static boolean vis(float[] p) {
		if (!cull) {
			return true;
		}
		float l = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
		return l < 1.0e-3f || (p[0] * lx + p[1] * ly + p[2] * lz) / l > 0.28f;
	}

	private static long skyCheckMs = 0;
	private static boolean skyHidden = false;

	private SkyFx() { }

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			return;
		}
		boolean any = Settings.skyStars || Settings.skyOrbs || Settings.skyAurora || Settings.skyRibbons || Settings.skySpiral || Settings.skyMeteors;
		if (!any) {
			return;
		}
		// под землёй (пещеры) неба нет: ничего не считаем
		if (now - skyCheckMs > 1000) {
			skyCheckMs = now;
			skyHidden = cam.y < 50 && !mc.level.canSeeSky(mc.player.blockPosition());
		}
		if (skyHidden) {
			return;
		}
		Vec3 look = mc.player.getLookAngle();
		Vec3 eye = mc.player.getEyePosition();
		lx = (float) look.x;
		ly = (float) look.y;
		lz = (float) look.z;
		cull = eye.distanceToSqr(cam) < 1.0;
		quality = Settings.quality;
		float t = now * 0.001f;
		float am = AMOUNT[Settings.skyAmount] * (0.45f + 0.55f * Settings.particles());
		float[] cl = {0f, 0f, 0f};
		float oldAmbient = g.ambient;
		g.ambient = 1f;
		g.push();
		g.world(cam.x, cam.y, cam.z);
		if (Settings.skyAurora) {
			aurora(g, t, now);
		}
		if (Settings.skyOrbs) {
			orbs(g, cl, t, now, am);
		}
		if (Settings.skyRibbons) {
			ribbons(g, cl, t, now, am);
		}
		if (Settings.skySpiral) {
			spiral(g, cl, t, now, am);
		}
		if (Settings.skyStars) {
			stars(g, cl, t, now, am);
		}
		if (Settings.skyMeteors) {
			meteors(g, cl, t, now, mc, cam);
		}
		g.pop();
		g.ambient = oldAmbient;
	}

	private static float[] dir(float az, float el, float dist) {
		float ce = (float) Math.cos(el);
		return Gfx.p((float) Math.sin(az) * ce * dist, (float) Math.sin(el) * dist, (float) Math.cos(az) * ce * dist);
	}

	/** Цвет: выбранный пользователем или естественный. */
	private static int[] tint(int[] natural, long now) {
		if (Settings.skyColor > 0) {
			return Settings.color(Settings.skyColor - 1, now, 1f);
		}
		return natural;
	}

	private static int argb(int[] c, float a) {
		return Gfx.argb(Math.max(0, Math.min(255, Math.round(a))), c[0], c[1], c[2]);
	}

	// ------------------------------------------------------------------ звёзды

	private static void stars(Gfx g, float[] cl, float t, long now, float am) {
		int n = Math.round(70 * am * (quality == 0 ? 0.6f : 1f));
		for (int i = 0; i < n; i++) {
			float az = ExplosionFx.rh(i, 1) * Gfx.TAU + t * 0.008f;
			float el = 0.06f + (float) Math.asin(ExplosionFx.rh(i, 2) * 0.97f) * 0.95f;
			float[] p = dir(az, el, 70f);
			if (!vis(p)) {
				continue;
			}
			float tw = 0.55f + 0.45f * Gfx.fsin(t * (0.8f + 2.2f * ExplosionFx.rh(i, 3)) + i * 1.7f);
			float s = 0.35f + 1.0f * ExplosionFx.rh(i, 4) * ExplosionFx.rh(i, 4);
			int[] rgb = tint(STAR_COL[i % STAR_COL.length], now);
			if (s < 0.7f) {
				// мелкая звезда: одна точка и маленькое свечение
				g.billboard(p, s * 0.5f, cl, argb(rgb, 255 * tw));
				g.discN(Gfx.p(p[0], p[1], p[2]), s * 1.6f, cl, argb(rgb, 70 * tw), argb(rgb, 0), 4);
			} else {
				Pvp.star(g, cl, p[0], p[1], p[2], s, rgb, tw);
			}
		}
	}

	// ------------------------------------------------------------------ светящиеся шары (боке)

	private static void orbs(Gfx g, float[] cl, float t, long now, float am) {
		int n = Math.round(20 * am * (quality == 0 ? 0.6f : 1f));
		for (int i = 0; i < n; i++) {
			float az = ExplosionFx.rh(i, 11) * Gfx.TAU + t * (0.012f + 0.02f * ExplosionFx.rh(i, 12)) * (i % 2 == 0 ? 1f : -1f);
			float el = 0.12f + ExplosionFx.rh(i, 13) * 1.1f + 0.05f * Gfx.fsin(t * 0.3f + i);
			float d = 45f + 30f * ExplosionFx.rh(i, 14);
			float[] p = dir(az, el, d);
			if (!vis(p)) {
				continue;
			}
			float pulse = 0.6f + 0.4f * Gfx.fsin(t * (0.4f + ExplosionFx.rh(i, 15)) + i * 2.3f);
			float r = (1.4f + 3.2f * ExplosionFx.rh(i, 16)) * (0.85f + 0.15f * pulse);
			int[] rgb = tint(ORB_COL[i % ORB_COL.length], now);
			g.discN(p, r, cl, argb(rgb, 70 * pulse), argb(rgb, 0), quality == 0 ? 10 : 14);
			if (quality > 0) {
				g.discN(Gfx.p(p[0], p[1], p[2]), r * 0.35f, cl, argb(rgb, 95 * pulse), argb(rgb, 0), 8);
			}
		}
	}

	// ------------------------------------------------------------------ северное сияние

	private static void aurora(Gfx g, float t, long now) {
		final int segs = quality == 0 ? 14 : quality == 1 ? 22 : 30;
		for (int c = 0; c < 3; c++) {
			float a0 = c * 2.2f + t * 0.018f + 0.5f;
			float span = 1.5f + 0.2f * c;
			for (int s = 0; s < segs; s++) {
				float f0 = s / (float) segs, f1 = (s + 1) / (float) segs;
				float az0 = a0 + span * f0, az1 = a0 + span * f1;
				if (!vis(dir((az0 + az1) * 0.5f, 0.6f, 78f))) {
					continue;
				}
				float w0 = Gfx.fsin(az0 * 3f + t * 0.5f + c), w1 = Gfx.fsin(az1 * 3f + t * 0.5f + c);
				float eb0 = 0.32f + 0.1f * w0, eb1 = 0.32f + 0.1f * w1;
				float h0 = 0.45f + 0.18f * Gfx.fsin(az0 * 5f - t * 0.7f + c * 2f), h1 = 0.45f + 0.18f * Gfx.fsin(az1 * 5f - t * 0.7f + c * 2f);
				float edge0 = Gfx.smooth(f0 / 0.15f) * (1f - Gfx.smooth((f0 - 0.85f) / 0.15f));
				float edge1 = Gfx.smooth(f1 / 0.15f) * (1f - Gfx.smooth((f1 - 0.85f) / 0.15f));
				float in0 = (0.55f + 0.45f * Gfx.fsin(az0 * 7f + t * 0.9f + c * 1.3f)) * edge0;
				float in1 = (0.55f + 0.45f * Gfx.fsin(az1 * 7f + t * 0.9f + c * 1.3f)) * edge1;
				int rows = quality == 0 ? 2 : 3;
				for (int r = 0; r < rows; r++) {
					float v0 = r / (float) rows, v1 = (r + 1) / (float) rows;
					float[] pa = dir(az0, eb0 + h0 * v0, 78f), pb = dir(az1, eb1 + h1 * v0, 78f);
					float[] pc = dir(az1, eb1 + h1 * v1, 78f), pd = dir(az0, eb0 + h0 * v1, 78f);
					g.quad(pa, pb, pc, pd, auroraCol(v0, in0, c, now), auroraCol(v0, in1, c, now), auroraCol(v1, in1, c, now), auroraCol(v1, in0, c, now));
				}
			}
		}
	}

	private static int auroraCol(float v, float in, int c, long now) {
		int[] nat;
		if (v < 0.4f) {
			nat = new int[] {70, 255, 150};
		} else if (v < 0.75f) {
			nat = new int[] {70, 220, 230};
		} else {
			nat = new int[] {170 - c * 20, 100 + c * 20, 255};
		}
		int[] rgb = tint(nat, now);
		float a = 150f * in * (float) Math.pow(1f - v, 1.4f) * Gfx.smooth(v / 0.08f + 0.2f);
		return argb(rgb, a);
	}

	// ------------------------------------------------------------------ ленты света

	private static void ribbons(Gfx g, float[] cl, float t, long now, float am) {
		int n = Math.max(2, Math.round(4 * am));
		final int N = quality == 0 ? 30 : 48;
		float[][] pts = new float[N + 1][];
		float[] hw = new float[N + 1], al = new float[N + 1], hw2 = new float[N + 1], al2 = new float[N + 1];
		for (int i = 0; i < n; i++) {
			float base = i * Gfx.TAU / n + t * 0.02f;
			int[] c = tint(Gfx.hsvToRgb((0.52f + 0.38f * ExplosionFx.rh(i, 21) + t * 0.01f) % 1f, 0.55f, 1f), now);
			int rgb = (c[0] << 16) | (c[1] << 8) | c[2];
			if (!vis(dir(base + 0.85f, 0.6f, 62f))) {
				continue;
			}
			for (int k = 0; k <= N; k++) {
				float u = k / (float) N;
				float az = base + u * 1.7f + 0.35f * Gfx.fsin(t * 0.2f + i);
				float el = 0.55f + 0.3f * Gfx.fsin(u * 6.5f + t * 0.35f + i * 2f) + 0.15f * Gfx.fsin(u * 11f - t * 0.5f);
				float[] p = dir(az, Math.max(0.1f, el), 62f);
				pts[k] = new float[] {p[0], p[1], p[2]};
				float env = (float) Math.pow(Math.sin(Math.PI * u), 0.8);
				hw[k] = 0.15f + 0.6f * env;
				al[k] = 150f * env;
				hw2[k] = 0.4f + 1.6f * env;
				al2[k] = 48f * env;
			}
			if (quality > 0) {
				g.softRibbon(pts, N + 1, hw2, al2, rgb, cl);
			}
			g.softRibbon(pts, N + 1, hw, al, rgb, cl);
			for (int k = 0; k <= N; k += 6) {
				float u = k / (float) N, env = (float) Math.sin(Math.PI * u);
				g.discN(Gfx.p(pts[k][0], pts[k][1], pts[k][2]), 0.9f * env + 0.2f, cl, argb(c, 105 * env), argb(c, 0), 6);
			}
		}
	}

	// ------------------------------------------------------------------ спираль из пикселей

	private static void spiral(Gfx g, float[] cl, float t, long now, float am) {
		float az = 1.1f + t * 0.01f;
		float[] c = dir(az, 0.95f, 60f);
		if (!vis(c)) {
			return;
		}
		float cx = c[0], cy = c[1], cz = c[2];
		float rx = (float) Math.cos(az), rz = (float) -Math.sin(az);
		int n = Math.round(90 * Math.min(1.4f, am) * (quality == 0 ? 0.6f : 1f));
		for (int i = 0; i < n; i++) {
			float u = i / (float) n;
			float ang = u * 15f + t * 0.45f;
			float r = 1.5f + 15f * u;
			float x = cx + rx * (float) Math.cos(ang) * r, z = cz + rz * (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r;
			int[] rgb = tint(Gfx.hsvToRgb((0.55f + 0.3f * u + t * 0.03f) % 1f, 0.6f, 1f), now);
			float s = 0.3f + 0.45f * (1f - u) + 0.15f * ExplosionFx.rh(i, 31);
			float tw = 0.5f + 0.5f * Gfx.fsin(t * 2f + i * 0.9f);
			g.billboard(Gfx.p(x, y, z), s, cl, argb(rgb, 215 * (1f - 0.6f * u) * (0.5f + 0.5f * tw)));
			if (i % 2 == 0) {
				g.discN(Gfx.p(x, y, z), s * 2.6f, cl, argb(rgb, 50 * tw), argb(rgb, 0), 4);
			}
		}
		g.disc(Gfx.p(cx, cy, cz), 3.2f, cl, argb(tint(new int[] {200, 230, 255}, now), 80), argb(tint(new int[] {200, 230, 255}, now), 0));
	}

	// ------------------------------------------------------------------ метеориты

	private static void meteors(Gfx g, float[] cl, float t, long now, Minecraft mc, Vec3 cam) {
		float period = Settings.METEOR_PERIOD[Settings.meteorRate];
		long slot0 = (long) Math.floor(t / period);
		for (long slot = slot0 - 1; slot <= slot0; slot++) {
			int sd = (int) (slot * 7919L);
			if (ExplosionFx.rh(sd, 41) > 0.9f) {
				continue;
			}
			float start = slot * period + ExplosionFx.rh(sd, 42) * period * 0.6f;
			float life = 1.3f + 1.0f * ExplosionFx.rh(sd, 43);
			float age = t - start;
			if (age < 0f || age > life + 0.8f) {
				continue;
			}
			float az0 = ExplosionFx.rh(sd, 44) * Gfx.TAU;
			float el0 = 0.75f + 0.55f * ExplosionFx.rh(sd, 45);
			float dAz = (ExplosionFx.rh(sd, 46) - 0.5f) * 1.1f;
			float dEl = -(0.55f + 0.55f * ExplosionFx.rh(sd, 47));
			float d = 85f;
			float u = Math.min(1f, age / life);
			if (!vis(dir(az0 + dAz * 0.5f, el0 + dEl * 0.5f, 85f))) {
				continue;
			}
			int[] hot = tint(new int[] {255, 214, 150}, now);
			int[] tailC = tint(new int[] {255, 110, 40}, now);
			if (age < 0.3f && slot != lastMeteorSlot) {
				lastMeteorSlot = slot;
				float[] sp = dir(az0, el0, 40f);
				Sounds.play(mc.level, Sounds.METEOR, cam.x + sp[0], cam.y + sp[1], cam.z + sp[2], 0.9f, 0.85f + 0.3f * ExplosionFx.rh(sd, 48));
			}
			float fade = 1f - Gfx.smooth((age - life) / 0.8f);
			if (age <= life) {
				float uu = (float) Math.pow(u, 1.15f);
				float[] head = dir(az0 + dAz * uu, el0 + dEl * uu, d);
				float hx = head[0], hy = head[1], hz = head[2];
				int segs = 18;
				float[][] pts = new float[segs + 1][];
				float[] hwA = new float[segs + 1], alA = new float[segs + 1], hwB = new float[segs + 1], alB = new float[segs + 1];
				for (int k = 0; k <= segs; k++) {
					float back = k / (float) segs;
					float ub = Math.max(0f, uu - back * 0.28f);
					float[] p = dir(az0 + dAz * ub, el0 + dEl * ub, d);
					pts[k] = new float[] {p[0], p[1], p[2]};
					float w = 1f - back;
					hwA[k] = 0.06f + 0.9f * w;
					alA[k] = 70f * w * w;
					hwB[k] = 0.03f + 0.3f * w;
					alB[k] = 215f * w * w;
				}
				g.softRibbon(pts, segs + 1, hwA, alA, (tailC[0] << 16) | (tailC[1] << 8) | tailC[2], cl);
				g.softRibbon(pts, segs + 1, hwB, alB, (hot[0] << 16) | (hot[1] << 8) | hot[2], cl);
				float flick = 0.85f + 0.15f * Gfx.fsin(t * 40f);
				g.disc(Gfx.p(hx, hy, hz), 3.6f * flick, cl, argb(tailC, 110), argb(tailC, 0));
				g.disc(Gfx.p(hx, hy, hz), 1.5f * flick, cl, argb(hot, 250), argb(hot, 0));
				g.billboard(Gfx.p(hx, hy, hz), 0.38f, cl, argb(new int[] {255, 255, 255}, 255));
				// искры, отлетающие от головы
				for (int i = 0; i < 6; i++) {
					float sp = ExplosionFx.rh(sd + i, 50) * 0.5f;
					float ub = Math.max(0f, uu - 0.03f - sp * 0.12f);
					float[] q = dir(az0 + dAz * ub + (ExplosionFx.rh(sd + i, 51) - 0.5f) * 0.03f, el0 + dEl * ub + (ExplosionFx.rh(sd + i, 52) - 0.5f) * 0.03f, d);
					g.billboard(Gfx.p(q[0], q[1], q[2]), 0.14f, cl, argb(hot, 200 * (1f - sp * 1.4f)));
				}
			} else {
				// вспышка в конце: метеорит сгорает
				float e = (age - life) / 0.8f;
				float[] head = dir(az0 + dAz, el0 + dEl, d);
				g.disc(Gfx.p(head[0], head[1], head[2]), 2f + 7f * e, cl, argb(hot, 140 * fade), argb(tailC, 0));
				for (int i = 0; i < 10; i++) {
					float a = ExplosionFx.rh(sd + i, 53) * Gfx.TAU;
					float sp = (2f + 5f * ExplosionFx.rh(sd + i, 54)) * e;
					g.billboard(Gfx.p(head[0] + (float) Math.cos(a) * sp, head[1] + (float) Math.sin(a) * sp - 2f * e * e, head[2]), 0.18f, cl, argb(hot, 220 * fade));
				}
			}
		}
	}
}
