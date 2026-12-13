package com.blackholedeath;

import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Аксессуары на спину: крылья феникса, кристальные крылья, крылья ангела и круг рун. Всё анимировано. */
final class Backpack {
	private static final float W = 1.25f, H = 0.85f;
	private static final float PI = Gfx.PI;
	private static float flapPhase = 0f, air = 0f;
	private static long lastMs = 0;

	private Backpack() { }

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.back == Settings.Back.OFF || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		float a = Tracker.alpha(now);
		double px = Tracker.PLAYER.x(a), py = Tracker.PLAYER.y(a), pz = Tracker.PLAYER.z(a);
		double dx = cam.x - px, dy = cam.y - (py + 1.6), dz = cam.z - pz;
		if (!Settings.backFirstPerson && dx * dx + dy * dy + dz * dz < 1.1 * 1.1) {
			return;
		}
		long dt = lastMs == 0 ? 16 : Math.max(1, Math.min(100, now - lastMs));
		lastMs = now;
		float amp = Tracker.amp(now);
		boolean ground = mc.player.onGround();
		air += ((ground ? 0f : 1f) - air) * Math.min(1f, dt * 0.01f);
		flapPhase += dt * 0.001f * (1.7f + 3.2f * air + 2.2f * amp);

		float sy, k;
		switch (Settings.skin) {
			case SHREK -> { sy = 1.65f; k = 1.2f; }
			case YODA -> { sy = 0.72f; k = 0.55f; }
			case MINION -> { sy = 0.72f; k = 0.6f; }
			default -> { sy = 1.45f; k = 1f; }
		}
		float S = k * Settings.backSize;
		float t = now * 0.001f;
		int[][] pal = palette(Settings.back, now);
		float flap = 0.18f + (0.10f + 0.12f * amp + 0.42f * air) * (float) Math.sin(flapPhase);

		float oldAmbient = g.ambient;
		g.ambient = 0.62f;
		g.push();
		g.world(px, py, pz);
		g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
		if (Settings.back == Settings.Back.CRYSTAL) {
			groundFx(g, pal, t, k * Settings.backSize);
		}
		g.push();
		g.translate(0f, sy, -0.12f * k);
		g.scale(S, S, S);
		switch (Settings.back) {
			case PHOENIX, CRYSTAL, ANGEL -> wings(g, now, t, flap, pal);
			case RUNES -> runes(g, now, t, pal);
			default -> { }
		}
		g.pop();
		g.pop();
		g.ambient = oldAmbient;
	}

	// ------------------------------------------------------------------ палитры

	private static int[] mul(int[] c, float k) {
		return new int[] {Math.min(255, Math.round(c[0] * k)), Math.min(255, Math.round(c[1] * k)), Math.min(255, Math.round(c[2] * k))};
	}

	private static int[] mix(int[] c, int to, float f) {
		return new int[] {Math.round(c[0] + (to - c[0]) * f), Math.round(c[1] + (to - c[1]) * f), Math.round(c[2] + (to - c[2]) * f)};
	}

	/** {база, середина, кончик, свечение} (для рун: {кольцо, диск, кристалл, молния}). */
	private static int[][] palette(Settings.Back b, long now) {
		int[][] p;
		if (b == Settings.Back.PHOENIX) {
			p = new int[][] {{170, 20, 8}, {255, 100, 16}, {255, 226, 90}, {255, 120, 20}};
		} else if (b == Settings.Back.CRYSTAL) {
			p = new int[][] {{40, 170, 255}, {225, 248, 255}, {255, 205, 80}, {120, 220, 255}};
		} else if (b == Settings.Back.ANGEL) {
			p = new int[][] {{255, 255, 255}, {250, 244, 236}, {255, 240, 225}, {255, 245, 220}};
		} else {
			p = new int[][] {{70, 110, 255}, {110, 50, 210}, {120, 210, 255}, {235, 245, 255}};
		}
		if (Settings.backColor > 0) {
			int[] t = Settings.color(Settings.backColor - 1, now, 1f);
			if (b == Settings.Back.RUNES) {
				p = new int[][] {t, mul(t, 0.6f), mix(t, 255, 0.5f), mix(t, 255, 0.8f)};
			} else {
				p = new int[][] {mul(t, 0.5f), t, mix(t, 255, 0.55f), t};
			}
		}
		for (int i = 0; i < p.length; i++) {
			p[i] = mul(p[i], Settings.backBright);
		}
		return p;
	}

	private static int fcol(int[] b, int[] m, int[] tp, float u, int alpha, float k) {
		int[] a = u < 0.5f ? b : m;
		int[] c = u < 0.5f ? m : tp;
		float f = u < 0.5f ? u * 2f : (u - 0.5f) * 2f;
		return Gfx.argb(alpha, Math.round((a[0] + (c[0] - a[0]) * f) * k), Math.round((a[1] + (c[1] - a[1]) * f) * k),
				Math.round((a[2] + (c[2] - a[2]) * f) * k));
	}

	// ------------------------------------------------------------------ перья

	/** Одно перо: изогнутая заострённая лопасть с гребнем по центру. Лежит в плоскости XY, растёт вдоль +X. */
	private static void feather(Gfx g, float ox, float oy, float oz, float ang, float len, float wid, float bend,
			int[] b, int[] m, int[] tp, int aB, int aT, float serr, float sharp, float bright) {
		final int n = Settings.quality >= 2 ? 14 : 10;
		float[] cx = new float[n + 1], cy = new float[n + 1];
		float x = 0f, y = 0f, step = len / n;
		for (int i = 0; i <= n; i++) {
			cx[i] = x;
			cy[i] = y;
			float aa = bend * (i + 0.5f) / n;
			x += (float) Math.cos(aa) * step;
			y += (float) Math.sin(aa) * step;
		}
		g.push();
		g.translate(ox, oy, oz);
		g.rotZ(ang);
		float[][] L = new float[n + 1][], C = new float[n + 1][], R = new float[n + 1][];
		int[] cEdge = new int[n + 1], cMid = new int[n + 1];
		for (int i = 0; i <= n; i++) {
			float u = i / (float) n;
			float da = bend * u;
			float nx = -(float) Math.sin(da), ny = (float) Math.cos(da);
			float prof = (float) Math.pow(Math.max(0f, Math.sin(PI * Math.min(1f, 0.12f + 0.88f * u))), sharp);
			float h = wid * prof * ((i > 0 && i < n && i % 2 == 1) ? 1f - serr : 1f);
			L[i] = Gfx.p(cx[i] + nx * h, cy[i] + ny * h, 0f);
			C[i] = Gfx.p(cx[i], cy[i], 0f);
			R[i] = Gfx.p(cx[i] - nx * h, cy[i] - ny * h, 0f);
			int al = Math.round(aB + (aT - aB) * u);
			cEdge[i] = fcol(b, m, tp, u, al, 0.84f * bright);
			cMid[i] = fcol(b, m, tp, u, al, 1.12f * bright);
		}
		for (int i = 0; i < n; i++) {
			g.quad(L[i], C[i], C[i + 1], L[i + 1], cEdge[i], cMid[i], cMid[i + 1], cEdge[i + 1]);
			g.quad(C[i], R[i], R[i + 1], C[i + 1], cMid[i], cEdge[i], cEdge[i + 1], cMid[i + 1]);
		}
		if (aB >= 60) {
			// детали пера: бородки (тонкие косые линии к кончику), стержень и светлая кайма
			for (int i = 0; i < n; i++) {
				float u = i / (float) n;
				int al = Math.round(aB + (aT - aB) * u);
				int dark = fcol(b, m, tp, u, Math.min(255, al), 0.55f * bright);
				int lite = fcol(b, m, tp, u, Math.min(255, al), 1.3f * bright);
				float d = 0.0045f;
				for (int sd = -1; sd <= 1; sd += 2) {
					float[] e0 = sd < 0 ? L[i] : R[i], e1 = sd < 0 ? L[i + 1] : R[i + 1];
					float[] c0 = Gfx.p(cx[i], cy[i], 0.0015f), c1 = Gfx.p(e1[0], e1[1], 0.0015f);
					g.quad(c0, Gfx.p(cx[i] + d, cy[i] + d, 0.0015f), Gfx.p(e1[0] + d, e1[1] + d, 0.0015f), c1, dark, dark, dark, dark);
					if (i > 1 && i % 3 == 0) {
						float[] m0 = Gfx.p((cx[i] + e0[0]) * 0.5f, (cy[i] + e0[1]) * 0.5f, 0.002f);
						float[] m1 = Gfx.p((cx[i + 1] + e1[0]) * 0.5f, (cy[i + 1] + e1[1]) * 0.5f, 0.002f);
						g.quad(m0, Gfx.p(m0[0] + d, m0[1] + d, 0.002f), Gfx.p(m1[0] + d, m1[1] + d, 0.002f), m1, lite, lite, lite, lite);
					}
				}
				float[] r0 = Gfx.p(cx[i], cy[i], 0.0025f), r1 = Gfx.p(cx[i + 1], cy[i + 1], 0.0025f);
				g.quad(Gfx.p(r0[0], r0[1] - 0.004f, 0.0025f), Gfx.p(r0[0], r0[1] + 0.004f, 0.0025f), Gfx.p(r1[0], r1[1] + 0.003f, 0.0025f),
						Gfx.p(r1[0], r1[1] - 0.003f, 0.0025f), lite, lite, lite, lite);
			}
		}
		g.pop();
	}

	private static void wings(Gfx g, long now, float t, float flap, int[][] pal) {
		Settings.Back b = Settings.back;
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			if (side < 0) {
				g.scale(-1f, 1f, 1f);
			}
			g.translate(0.13f, 0f, 0f);
			g.rotY(0.38f);
			g.rotZ(flap);
			wingPass(g, b, t, pal, true);
			wingPass(g, b, t, pal, false);
			skeleton(g, b, t, pal);
			if (b == Settings.Back.PHOENIX) {
				embers(g, t, pal, side);
			} else if (b == Settings.Back.CRYSTAL) {
				// светящаяся рёберная линия по передней кромке
				g.tube(Gfx.p(0f, 0f, 0f), Gfx.p(W * 0.95f, H * 0.64f, 0f), 0.03f, 0.018f, 8, Gfx.rgbA(pal[3], 235), false);
			} else {
				g.tube(Gfx.p(0f, 0f, 0f), Gfx.p(W * 0.95f, H * 0.64f, 0.01f), 0.05f, 0.03f, 8, Gfx.argb(255, 250, 248, 244), true);
			}
			g.pop();
		}
		if (b == Settings.Back.ANGEL) {
			halo(g, pal, t);
			shards(g, t, 0.62f, -0.45f, 0.08f, 0.62f, pal, 8, 0.2f);
		} else if (b == Settings.Back.CRYSTAL) {
			crystalRings(g, t, pal);
			shards(g, t, 0.9f, -0.5f, 0.1f, 0.55f, pal, 6, 0.16f);
		}
	}

	/** Кости крыла (плечо, предплечье, кисть), суставы и коготь/кристаллы, плюс пальцевые перья (алула). */
	private static void skeleton(Gfx g, Settings.Back b, float t, int[][] pal) {
		float[] sh = Gfx.p(0f, 0f, 0.012f), el = Gfx.p(W * 0.42f, H * 0.34f, 0.014f), wr = Gfx.p(W * 0.98f, H * 0.66f, 0.014f);
		int[] bone = b == Settings.Back.PHOENIX ? mul(pal[0], 0.55f) : b == Settings.Back.CRYSTAL ? pal[3] : new int[] {245, 236, 220};
		int[] joint = b == Settings.Back.PHOENIX ? pal[2] : b == Settings.Back.CRYSTAL ? pal[2] : new int[] {255, 215, 120};
		g.tube(sh, el, 0.045f, 0.036f, 8, Gfx.rgbA(bone, 255), true);
		g.tube(el, wr, 0.036f, 0.026f, 8, Gfx.rgbA(bone, 255), true);
		g.sphere(0.055f, 0.055f, 0.055f, Gfx.rgbA(joint, 255), 2, 6, true);
		g.push();
		g.translate(el[0], el[1], el[2]);
		g.sphere(0.05f, 0.05f, 0.05f, Gfx.rgbA(joint, 255), 2, 6, true);
		g.pop();
		g.push();
		g.translate(wr[0], wr[1], wr[2]);
		g.sphere(0.045f, 0.045f, 0.045f, Gfx.rgbA(joint, 255), 2, 6, true);
		if (b == Settings.Back.PHOENIX) {
			g.rotZ(0.9f);
			g.tube(Gfx.p(0f, 0f, 0f), Gfx.p(0.2f, 0.05f, 0f), 0.03f, 0.004f, 6, Gfx.argb(255, 40, 14, 10), true);
		} else if (b == Settings.Back.CRYSTAL) {
			g.rotZ(0.7f);
			g.sphere(0.04f, 0.22f, 0.04f, Gfx.rgbA(pal[2], 235), 2, 5, true);
		}
		g.pop();
		// пальцевые (алула) перья у запястья
		int[] bs = pal[0], md = pal[1], tp = pal[2];
		for (int i = 0; i < 3; i++) {
			feather(g, W * 0.92f, H * 0.62f, 0.02f, (float) Math.toRadians(78.0 + 14.0 * i) + 0.04f * (float) Math.sin(t * 3f + i), 0.34f - 0.05f * i,
					0.045f, -0.25f, bs, md, tp, 235, 220, 0.2f, 0.8f, 1.05f);
		}
	}

	private static void wingPass(Gfx g, Settings.Back b, float t, int[][] pal, boolean glow) {
		int nP, nS, nC, aB, aT;
		float widP, widS, serr, sharp, bend;
		if (b == Settings.Back.PHOENIX) {
			nP = 10; nS = 12; nC = 3; widP = 0.085f; widS = 0.09f; serr = 0.35f; sharp = 0.9f; bend = -0.32f; aB = 240; aT = 215;
		} else if (b == Settings.Back.CRYSTAL) {
			nP = 9; nS = 10; nC = 2; widP = 0.06f; widS = 0.065f; serr = 0f; sharp = 0.75f; bend = -0.12f; aB = 225; aT = 205;
		} else {
			nP = 11; nS = 14; nC = 4; widP = 0.1f; widS = 0.12f; serr = 0.1f; sharp = 0.5f; bend = -0.22f; aB = 245; aT = 235;
		}
		int[] bs = pal[0], md = pal[1], tp = pal[2];
		float wm = 1f, lm = 1f;
		if (glow) {
			bs = pal[3];
			md = pal[3];
			tp = pal[3];
			aB = 34;
			aT = 22;
			wm = 1.8f;
			lm = 1.05f;
		}
		float bright = b == Settings.Back.PHOENIX && !glow ? 0.92f + 0.12f * (float) Math.sin(t * 5f) : 1f;
		float zg = glow ? 0.02f : 0f;
		// маховые (первостепенные) перья
		for (int i = 0; i < nP; i++) {
			float f = i / (nP - 1f);
			float ang = (float) Math.toRadians(55.0 - 80.0 * f) + (float) Math.sin(t * 3f + i * 0.5f) * 0.025f + air * (float) Math.sin(flapPhase * 2f - i * 0.3f) * 0.04f;
			float len = 1.15f * (1f - 0.28f * f) * lm;
			feather(g, W * (1.0f + 0.12f * (1f - f)), H * (0.66f + 0.1f * (1f - f)), -0.004f - zg, ang, len, widP * wm, bend, bs, md, tp, aB, aT, serr, sharp, bright);
		}
		// второстепенные перья вдоль "предплечья"
		for (int j = 0; j < nS; j++) {
			float f = j / (nS - 1f);
			float ang = (float) Math.toRadians(-12.0 - 62.0 * f) + (float) Math.sin(t * 2.6f + j * 0.45f) * 0.03f + air * (float) Math.sin(flapPhase * 2f - j * 0.25f) * 0.05f;
			float len = (0.98f - 0.4f * f) * lm;
			feather(g, W * (0.95f - 0.85f * f), H * (0.62f - 0.55f * f), -zg, ang, len, widS * wm, bend * 0.6f, bs, md, tp, aB, aT, serr, sharp, bright);
		}
		// кроющие перья: короткие ряды поверх основания
		for (int r = 0; r < nC; r++) {
			for (int j = 0; j < 9; j++) {
				float f = j / 8f;
				float ang = (float) Math.toRadians(-8.0 - 70.0 * f) + (float) Math.sin(t * 2.2f + j + r) * 0.03f;
				float len = (0.5f - 0.1f * r - 0.12f * f) * lm;
				float ox = W * (0.92f - 0.82f * f) + 0.06f * (r + 1) * (float) Math.cos(ang);
				float oy = H * (0.6f - 0.52f * f) + 0.06f * (r + 1) * (float) Math.sin(ang);
				feather(g, ox, oy, -0.01f * (r + 1) - zg, ang, len, widS * 0.9f * wm, bend * 0.5f, bs, md, tp, Math.min(255, aB), aT, serr * 0.5f, Math.max(0.45f, sharp - 0.1f), bright * (1f + 0.04f * r));
			}
		}
	}

	private static void embers(Gfx g, float t, int[][] pal, int side) {
		float[] cam = g.camLocal();
		for (int i = 0; i < 14; i++) {
			Random rnd = new Random(i * 131L + 7);
			float ph = (t * 0.55f + rnd.nextFloat()) % 1f;
			float x = W * (0.55f + 0.95f * rnd.nextFloat()), y = H * (0.15f + 0.85f * rnd.nextFloat());
			float drift = ph * 0.7f;
			float al = (1f - ph) * 0.9f;
			g.billboard(Gfx.p(x + (float) Math.sin(t * 2f + i) * 0.04f, y + drift, -0.03f), 0.022f * (1f - ph * 0.6f), cam,
					Gfx.argb(Math.round(220 * al), pal[2][0], pal[2][1], pal[2][2]));
		}
	}

	private static void halo(Gfx g, int[][] pal, float t) {
		g.push();
		g.translate(0f, 0.95f, 0.12f);
		g.rotX(0.12f + 0.04f * (float) Math.sin(t * 1.5f));
		g.torus(0.26f, 0.02f, 44, 8, Gfx.argb(240, 255, 214, 96), false);
		g.torus(0.26f, 0.06f, 44, 8, Gfx.argb(46, 255, 230, 150), false);
		g.pop();
	}

	/** Парящие кристаллические осколки вокруг игрока. */
	private static void shards(Gfx g, float t, float cx, float cy, float cz, float rad, int[][] pal, int count, float len) {
		for (int i = 0; i < count; i++) {
			float ang = t * (0.8f + (i % 3) * 0.25f) + i * Gfx.TAU / count;
			float yy = cy + 0.4f * (float) Math.sin(t * 1.3f + i * 1.7f);
			int[] rgb = pastel(i, pal);
			g.push();
			g.translate((float) Math.cos(ang) * (cx + 0.15f * (i % 3)), yy, cz + (float) Math.sin(ang) * rad * 0.7f);
			g.rotY(t * 2f + i);
			g.rotZ(0.5f * (float) Math.sin(t + i));
			g.sphere(len * 0.22f, len, len * 0.22f, Gfx.rgbA(rgb, 215), 2, 5, true);
			g.sphere(len * 0.4f, len * 1.5f, len * 0.4f, Gfx.rgbA(rgb, 36), 2, 5, false);
			g.pop();
		}
	}

	private static int[] pastel(int i, int[][] pal) {
		if (Settings.backColor > 0) {
			return mix(pal[1], 255, 0.2f * (i % 3));
		}
		int[][] c = {{150, 225, 255}, {255, 190, 230}, {255, 236, 160}, {190, 170, 255}};
		return c[i % c.length];
	}

	private static void crystalRings(Gfx g, float t, int[][] pal) {
		g.push();
		g.translate(0f, -0.5f, 0.12f);
		int[] gold = Settings.backColor > 0 ? pal[2] : new int[] {255, 210, 80};
		for (int i = 0; i < 3; i++) {
			g.push();
			g.rotY(t * (0.9f + i * 0.35f) * (i % 2 == 0 ? 1 : -1));
			g.rotX(0.55f + i * 0.8f);
			int[] c = i == 1 ? pal[3] : gold;
			g.torus(1.0f + i * 0.12f, 0.016f, 64, 6, Gfx.rgbA(c, 235), false);
			g.torus(1.0f + i * 0.12f, 0.05f, 64, 6, Gfx.rgbA(c, 44), false);
			g.pop();
		}
		g.pop();
	}

	private static void groundFx(Gfx g, int[][] pal, float t, float size) {
		g.push();
		g.translate(0f, 0.03f, 0f);
		g.flatRing(0f, 1.15f * size, 48, Gfx.rgbA(pal[3], 70), Gfx.rgbA(pal[2], 0));
		g.flatRing(0.95f * size, 1.0f * size, 48, Gfx.rgbA(pal[2], 190), Gfx.rgbA(pal[2], 190));
		for (int i = 0; i < 8; i++) {
			float ang = t * 0.5f + i * Gfx.TAU / 8f;
			float h = (1.2f + 0.8f * (float) Math.sin(t * 2.2f + i * 1.3f)) * size;
			g.push();
			g.translate((float) Math.cos(ang) * 0.95f * size, 0f, (float) Math.sin(ang) * 0.95f * size);
			g.cylinder(0.035f * size, 0f, h, 8, Gfx.rgbA(pal[2], 110), false, false);
			g.cylinder(0.014f * size, 0f, h * 0.9f, 6, Gfx.argb(210, 255, 255, 255), false, false);
			g.pop();
		}
		g.pop();
	}

	// ------------------------------------------------------------------ круг рун

	private static void runes(Gfx g, long now, float t, int[][] pal) {
		int[] ringC = pal[0], discC = pal[1], crys = pal[2], bolt = pal[3];
		g.push();
		g.translate(0f, -0.5f, 0.12f);
		g.rotY(0.5f * (float) Math.sin(t * 0.5f));
		g.rotZ(0.12f * (float) Math.sin(t * 0.7f));
		final float R = 1.08f;
		g.push();
		g.rotX(PI / 2f);
		g.torus(R, 0.026f, 80, 8, Gfx.rgbA(ringC, 235), false);
		g.torus(R, 0.075f, 80, 8, Gfx.rgbA(ringC, 50), false);
		g.torus(R * 0.94f, 0.01f, 80, 6, Gfx.rgbA(crys, 180), false);
		g.pop();
		// малые круги с рунами и кристаллами, бегущие по большому кольцу
		for (int i = 0; i < 6; i++) {
			float phi = t * 0.6f + i * Gfx.TAU / 6f;
			float cx = R * (float) Math.cos(phi), cy = R * (float) Math.sin(phi);
			g.push();
			g.translate(cx, cy, 0f);
			g.push();
			g.rotZ(t * 1.8f + i);
			g.sphere(0.05f, 0.115f, 0.05f, Gfx.rgbA(crys, 235), 2, 5, true);
			g.sphere(0.085f, 0.17f, 0.085f, Gfx.rgbA(crys, 40), 2, 5, false);
			g.pop();
			g.push();
			g.rotX(PI / 2f);
			g.torus(0.2f, 0.028f, 32, 6, Gfx.rgbA(discC, 245), false);
			g.torus(0.2f, 0.07f, 32, 6, Gfx.rgbA(discC, 50), false);
			g.torus(0.145f, 0.012f, 28, 5, Gfx.rgbA(crys, 210), false);
			g.cylinder(0.19f, 0.19f, 0.006f, 28, Gfx.rgbA(discC, 80), false, true);
			g.push();
			g.rotY(-t * 1.2f + i);
			for (int k = 0; k < 10; k++) {
				g.push();
				g.rotY(k * Gfx.TAU / 10f);
				g.translate(0.17f, 0.004f, 0f);
				g.box(0.05f, 0.012f, 0.016f, Gfx.rgbA(crys, 235), false);
				g.pop();
			}
			g.pop();
			g.pop();
			g.pop();
		}
		// молнии между кольцом и телом
		long frame = now / 85L;
		float[] cam = g.camLocal();
		for (int i = 0; i < 9; i++) {
			Random rnd = new Random(frame * 977L + i * 131L);
			float a0 = rnd.nextFloat() * Gfx.TAU;
			float[] from = Gfx.p(R * (float) Math.cos(a0), R * (float) Math.sin(a0), 0f);
			float[] to = Gfx.p((rnd.nextFloat() - 0.5f) * 0.7f, (rnd.nextFloat() - 0.5f) * 0.9f, (rnd.nextFloat() - 0.5f) * 0.3f);
			if (i % 3 == 0) {
				float a1 = a0 + (rnd.nextFloat() - 0.5f) * 2.2f;
				to = Gfx.p(R * (float) Math.cos(a1), R * (float) Math.sin(a1), 0f);
			}
			float[] prev = from;
			final int segs = 7;
			for (int s = 1; s <= segs; s++) {
				float u = s / (float) segs;
				float j = s == segs ? 0f : 0.09f;
				float[] pt = Gfx.p(from[0] + (to[0] - from[0]) * u + (rnd.nextFloat() - 0.5f) * j * 2f,
						from[1] + (to[1] - from[1]) * u + (rnd.nextFloat() - 0.5f) * j * 2f,
						from[2] + (to[2] - from[2]) * u + (rnd.nextFloat() - 0.5f) * j * 2f);
				g.tube(prev, pt, 0.022f, 0.02f, 5, Gfx.rgbA(crys, 85), false);
				g.tube(prev, pt, 0.007f, 0.006f, 4, Gfx.rgbA(bolt, 250), false);
				prev = pt;
			}
		}
		// искры вокруг
		for (int i = 0; i < 16; i++) {
			Random rnd = new Random(i * 71L + 3);
			float ph = (t * 0.6f + rnd.nextFloat()) % 1f;
			float ang = rnd.nextFloat() * Gfx.TAU;
			float rr = R * (0.7f + 0.5f * rnd.nextFloat());
			g.billboard(Gfx.p((float) Math.cos(ang + t) * rr, (float) Math.sin(ang + t) * rr, (rnd.nextFloat() - 0.5f) * 0.3f + ph * 0.2f),
					0.02f * (1f - ph), cam, Gfx.rgbA(bolt, Math.round(220 * (1f - ph))));
		}
		g.pop();
	}
}
