package com.blackholedeath;

/**
 * Молния при ударе («как RTX»): рваный разветвлённый разряд с неба, тонкое белое ядро,
 * многослойное свечение, вспышка на цели, световое пятно и кольцо на земле, искры.
 * Рисуется в локальных координатах точки удара (ноль у ног цели).
 */
final class LightningFx {
	private LightningFx() { }

	static final float LIFE = 1.0f;

	/** Один разряд: главный путь и ветки (точки уже сглажены). */
	static final class Bolt {
		float[][] main;
		float[][] mainMid;
		float[][] mainLo;
		float[][][] branches;
		float[][][] brMid;
		float[][][] brLo;
		float[] branchK;
		int flash = -1;
	}

	/** Скользящее среднее: сглаженная копия пути для широких слоёв свечения (без самопересечений ленты). */
	private static float[][] lowpass(float[][] p, int win) {
		int n = p.length;
		float[][] o = new float[n][];
		for (int i = 0; i < n; i++) {
			int w = Math.min(win, Math.min(i, n - 1 - i));
			float x = 0f, y = 0f, z = 0f;
			for (int k = i - w; k <= i + w; k++) {
				x += p[k][0];
				y += p[k][1];
				z += p[k][2];
			}
			float inv = 1f / (2 * w + 1);
			o[i] = new float[] {x * inv, y * inv, z * inv};
		}
		return o;
	}

	private static final float[] HW = new float[1024];
	private static final float[] AL = new float[1024];

	// ------------------------------------------------------------ яркость во времени

	/** Мерцание: удар, провал, повторный удар, затухание. */
	static float intensity(float t) {
		float a = (float) Math.exp(-9.0 * t);
		float b = t > 0.11f ? 0.92f * (float) Math.exp(-10.0 * (t - 0.11)) : 0f;
		float c = t > 0.25f ? 0.6f * (float) Math.exp(-9.0 * (t - 0.25)) : 0f;
		float i = Math.max(a, Math.max(b, c));
		i *= 1f - Gfx.smooth((t - 0.55f) / 0.45f);
		return Math.max(0f, Math.min(1f, i));
	}

	/** Номер вспышки (при смене ветки перерисовываются). */
	static int flashIndex(float t) {
		return t < 0.11f ? 0 : t < 0.25f ? 1 : 2;
	}

	// ------------------------------------------------------------ генерация пути

	private static float rnd(int seed, int k) {
		return ExplosionFx.rh(seed, k) - 0.5f;
	}

	/** Рваная линия (смещение средней точки). levels: 2^levels + 1 точек. */
	private static float[][] jagged(float[] a, float[] b, int levels, float disp, int seed) {
		int n = (1 << levels) + 1;
		float[][] p = new float[n][];
		p[0] = a;
		p[n - 1] = b;
		int step = n - 1;
		float d = disp;
		int k = 0;
		float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		float ux = dx / Math.max(len, 1e-4f), uy = dy / Math.max(len, 1e-4f), uz = dz / Math.max(len, 1e-4f);
		// две оси, перпендикулярные направлению
		float vx, vy, vz;
		if (Math.abs(uy) < 0.9f) {
			vx = -uz;
			vy = 0f;
			vz = ux;
		} else {
			vx = 1f;
			vy = 0f;
			vz = 0f;
		}
		float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		vx /= vl;
		vy /= vl;
		vz /= vl;
		float wx = uy * vz - uz * vy, wy = uz * vx - ux * vz, wz = ux * vy - uy * vx;
		while (step > 1) {
			int half = step / 2;
			for (int i = half; i < n - 1; i += step) {
				float[] l = p[i - half], r = p[i + half];
				float s1 = rnd(seed, k++) * 2f * d, s2 = rnd(seed, k++) * 2f * d;
				p[i] = new float[] {(l[0] + r[0]) * 0.5f + vx * s1 + wx * s2, (l[1] + r[1]) * 0.5f + vy * s1 + wy * s2,
						(l[2] + r[2]) * 0.5f + vz * s1 + wz * s2};
			}
			step = half;
			d *= 0.56f;
		}
		return p;
	}

	/** Сглаживание Катмулла-Рома: делает путь плавным, но по-прежнему рваным. */
	private static float[][] smooth(float[][] p, int sub) {
		if (sub <= 1) {
			return p;
		}
		int n = p.length;
		float[][] o = new float[(n - 1) * sub + 1][];
		int w = 0;
		for (int i = 0; i < n - 1; i++) {
			float[] p0 = p[Math.max(0, i - 1)], p1 = p[i], p2 = p[i + 1], p3 = p[Math.min(n - 1, i + 2)];
			for (int s = 0; s < sub; s++) {
				float t = s / (float) sub, t2 = t * t, t3 = t2 * t;
				float[] q = new float[3];
				for (int c = 0; c < 3; c++) {
					q[c] = 0.5f * ((2f * p1[c]) + (-p0[c] + p2[c]) * t + (2f * p0[c] - 5f * p1[c] + 4f * p2[c] - p3[c]) * t2
							+ (-p0[c] + 3f * p1[c] - 3f * p2[c] + p3[c]) * t3);
				}
				o[w++] = q;
			}
		}
		o[w] = p[n - 1];
		return o;
	}

	private static void build(Bolt bo, int seed, int flash, int quality, float hy) {
		int sub = quality >= 1 ? 3 : 2;
		if (bo.main == null) {
			float ang = ExplosionFx.rh(seed, 900) * Gfx.TAU;
			float off = 1.5f + 4.5f * ExplosionFx.rh(seed, 901);
			float top = 24f + 8f * ExplosionFx.rh(seed, 902);
			float[] a = {(float) Math.cos(ang) * off, top, (float) Math.sin(ang) * off};
			float[] b = {0f, 0.05f, 0f};
			bo.main = smooth(jagged(a, b, 6, 2.6f, seed * 31 + 7), sub);
			bo.mainMid = lowpass(bo.main, 2 * sub);
			bo.mainLo = lowpass(bo.main, 5 * sub);
		}
		int nb = quality >= 1 ? 6 : 4;
		bo.branches = new float[nb + 3][][];
		bo.brMid = new float[nb + 3][][];
		bo.brLo = new float[nb + 3][][];
		bo.branchK = new float[nb + 3];
		int m = bo.main.length;
		int bs = seed * 131 + flash * 977 + 11;
		for (int i = 0; i < nb; i++) {
			int idx = (int) (m * (0.18f + 0.62f * ExplosionFx.rh(bs, i * 5)));
			float[] s = bo.main[Math.min(m - 2, idx)];
			float ang = ExplosionFx.rh(bs, i * 5 + 1) * Gfx.TAU;
			float len = 5f + 8f * ExplosionFx.rh(bs, i * 5 + 2);
			float hx = (float) Math.cos(ang), hz = (float) Math.sin(ang);
			float[] e = {s[0] + hx * len * 0.85f, s[1] - len * (0.35f + 0.5f * ExplosionFx.rh(bs, i * 5 + 3)), s[2] + hz * len * 0.85f};
			if (e[1] < 0.2f) {
				e[1] = 0.2f + 0.3f * ExplosionFx.rh(bs, i * 5 + 4);
			}
			bo.branches[i] = smooth(jagged(s, e, 4, len * 0.12f, bs + i * 17), sub);
			bo.brMid[i] = lowpass(bo.branches[i], 2 * sub);
			bo.brLo[i] = lowpass(bo.branches[i], 4 * sub);
			bo.branchK[i] = 0.75f - 0.25f * ExplosionFx.rh(bs, i * 5 + 4);
		}
		// корни: короткие дуги по земле от места удара
		for (int i = 0; i < 3; i++) {
			float ang = ExplosionFx.rh(bs, 300 + i) * Gfx.TAU;
			float len = 1.6f + 2.2f * ExplosionFx.rh(bs, 310 + i);
			float[] s = {0f, 0.06f, 0f};
			float[] e = {(float) Math.cos(ang) * len, 0.06f + 0.4f * ExplosionFx.rh(bs, 320 + i), (float) Math.sin(ang) * len};
			bo.branches[nb + i] = smooth(jagged(s, e, 3, len * 0.12f, bs + 500 + i), sub);
			bo.brMid[nb + i] = lowpass(bo.branches[nb + i], 2 * sub);
			bo.brLo[nb + i] = lowpass(bo.branches[nb + i], 3 * sub);
			bo.branchK[nb + i] = 0.6f;
		}
		bo.flash = flash;
	}

	// ------------------------------------------------------------ рисование

	private static void path(Gfx g, float[][] core, float[][] mid, float[][] lo, float[] cl, float scale, float inten, float widthK,
			float alphaK, boolean taper, boolean isMain, boolean root, float flick) {
		int n = Math.min(core.length, HW.length);
		if (n < 2) {
			return;
		}
		// слои: широкое мягкое гало, голубое свечение, белое ядро
		for (int layer = root ? 1 : 0; layer < 3; layer++) {
			float w0, a0;
			int rgb;
			switch (layer) {
				case 0 -> {
					w0 = 0.9f;
					a0 = 78f;
					rgb = 0x6E7EFF;
				}
				case 1 -> {
					w0 = 0.28f;
					a0 = 160f;
					rgb = 0xA8C8FF;
				}
				default -> {
					w0 = 0.07f;
					a0 = 255f;
					rgb = 0xFFFFFF;
				}
			}
			for (int i = 0; i < n; i++) {
				float t = i / (float) (n - 1);
				float tp = taper ? 0.45f + 0.55f * t : 1f;
				float pulse = 1f + 0.12f * Gfx.fsin(i * 0.9f + flick * 40f);
				HW[i] = w0 * scale * widthK * tp * pulse * (0.55f + 0.45f * inten);
				float tip = isMain ? Math.min(1f, t / 0.10f) : Math.min(1f, (1f - t) / 0.4f);
				tip = tip * tip * (3f - 2f * tip);
				AL[i] = a0 * alphaK * inten * tip;
			}
			g.softRibbon(layer == 0 ? lo : layer == 1 ? mid : core, n, HW, AL, rgb, cl);
		}
	}

	static void draw(Gfx g, float[] cl, Bolt bo, float age, int seed, float hy, int quality) {
		float inten = intensity(age);
		if (inten <= 0.01f) {
			return;
		}
		int fl = flashIndex(age);
		if (bo.flash != fl) {
			build(bo, seed, fl, quality, hy);
		}
		float dx = cl[0], dy = cl[1] - hy, dz = cl[2];
		float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		float scale = Math.max(0.8f, Math.min(2.6f, dist / 10f));
		float flick = age;

		path(g, bo.main, bo.mainMid, bo.mainLo, cl, scale, inten, 1f, 1f, true, true, false, flick);
		for (int i = 0; i < bo.branches.length; i++) {
			if (bo.branches[i] != null) {
				boolean root = i >= bo.branches.length - 3;
				path(g, bo.branches[i], bo.brMid[i], bo.brLo[i], cl, scale, inten, root ? 0.55f : 0.5f, bo.branchK[i], !root, false, root, flick + i);
			}
		}

		// вспышка и свечение на цели
		float[] c = Gfx.p(0f, hy, 0f);
		float s = (0.9f + 1.3f * inten) * Math.max(1f, scale * 0.8f);
		g.disc(c, s * 2.3f, cl, Gfx.argb(Math.round(70 * inten), 150, 175, 255), Gfx.argb(0, 110, 130, 255));
		float[] c2 = Gfx.p(0f, hy, 0f);
		g.disc(c2, s * 1.0f, cl, Gfx.argb(Math.round(210 * inten), 235, 242, 255), Gfx.argb(0, 170, 195, 255));
		float[] c3 = Gfx.p(0f, hy, 0f);
		g.disc(c3, s * 0.38f, cl, Gfx.argb(Math.round(255 * inten), 255, 255, 255), Gfx.argb(0, 230, 240, 255));

		// свечение в небе, где начинается разряд
		float[] top = bo.main[0];
		float[] c4 = Gfx.p(top[0], top[1], top[2]);
		g.disc(c4, 5.5f * scale, cl, Gfx.argb(Math.round(55 * inten), 150, 170, 255), Gfx.argb(0, 110, 120, 255));

		// световое пятно и кольцо на земле
		g.push();
		g.translate(0f, 0.05f, 0f);
		float pool = (2.6f + 1.4f * inten) * Math.max(1f, scale * 0.7f);
		g.flatRing(0.02f, pool, 28, Gfx.argb(Math.round(120 * inten), 190, 210, 255), Gfx.argb(0, 120, 140, 255));
		float u = age / LIFE;
		float rr = 0.4f + 2.1f * Gfx.smooth(Math.min(1f, u * 1.5f));
		float ra = Math.max(0f, 1f - u * 1.25f);
		int ringHot = Gfx.argb(Math.round(255 * ra), 245, 250, 255);
		int ringOff = Gfx.argb(0, 190, 210, 255);
		g.flatRing(rr - 0.12f, rr, 48, ringOff, ringHot);
		g.flatRing(rr, rr + 0.05f, 48, ringHot, ringOff);
		g.pop();

		// искры
		int n = Math.max(6, Math.round(18 * Settings.particles()));
		for (int i = 0; i < n; i++) {
			float ang = ExplosionFx.rh(seed, 600 + i) * Gfx.TAU;
			float spd = 2.2f + 4.5f * ExplosionFx.rh(seed, 650 + i);
			float up = 0.4f + 2.2f * ExplosionFx.rh(seed, 700 + i);
			float tt = Math.min(age, 0.55f);
			float r0 = spd * tt * (1f - 0.5f * tt);
			float y0 = 0.1f + up * tt - 4.5f * tt * tt;
			if (y0 < 0.03f) {
				continue;
			}
			float x1 = (float) Math.cos(ang) * r0, z1 = (float) Math.sin(ang) * r0;
			float tl = Math.max(0f, tt - 0.05f);
			float r1 = spd * tl * (1f - 0.5f * tl), y1 = 0.1f + up * tl - 4.5f * tl * tl;
			float fade = Math.max(0f, 1f - age / 0.6f);
			if (fade <= 0.02f) {
				continue;
			}
			g.ribbon(Gfx.p((float) Math.cos(ang) * r1, y1, (float) Math.sin(ang) * r1), Gfx.p(x1, y0, z1), 0.022f * scale, cl,
					Gfx.argb(Math.round(255 * fade), 225, 238, 255));
		}
	}

	/** Яркость белой вспышки на экране от недавнего удара молнии (0..1). */
	static float screenFlash(float age, double dist) {
		if (age > 0.4f) {
			return 0f;
		}
		float k = (float) Math.max(0.0, 1.0 - dist / 36.0);
		return intensity(age) * k * k * 0.30f;
	}
}
