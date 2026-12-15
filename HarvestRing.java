package com.blackholedeath;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Круг-мишень как в Fortnite: на той стороне блока, на которую вы смотрите (кирка в руках), плавно появляется голубое
 * кольцо из чёрточек с оранжевой точкой в центре. Сначала к кольцу сжимается большое кольцо, кольцо «вставляется» с лёгкой
 * пружинкой, точка вырастает, затем всё мягко пульсирует. Меняется грань или блок: старый круг гаснет, новый появляется заново.
 * Удар кирой по блоку даёт короткую вспышку-пульс. Выключается в настройках («Круг-мишень на блоке»).
 */
final class HarvestRing {
	private HarvestRing() { }

	// Грани: 0 вниз, 1 вверх, 2 север (-z), 3 юг (+z), 4 запад (-x), 5 восток (+x).

	private static final class Ring {
		long key, block;
		int face;
		double ax, ay, az;
		float size = 1f;
		int seed;
		long t0 = -1, fadeAt = -1;
	}

	private static Ring cur;
	private static final List<Ring> FADING = new ArrayList<>();
	private static long pulseT0 = -100000L;
	/** Куда сейчас смотрит прицел относительно круга: блок (asLong) и время, когда прицел последний раз был внутри круга. */
	static long onRingBlock = Long.MIN_VALUE, onRingAt = -100000L;
	/** Круг считается «под прицелом», если точка взгляда не дальше (этот множитель × размер круга) от его центра: видимое кольцо ≈ 0.28. */
	private static final double AIM_TOL = 0.28;
	/** Внешний радиус круга вместе со свечением при размере 1 (блок — 0.5 от центра до края). */
	private static final double RING_OUT = 0.33;
	private static final java.util.Random RNG = new java.util.Random();
	private static Method mPos, mDir, mLoc, mAsLong, mGetX, mGetY, mGetZ;
	private static boolean failed;

	/** Круг вообще можно использовать (определение цели в этой версии игры сработало). */
	static boolean working() {
		return !failed;
	}

	/** Короткая вспышка при ударе по блоку. */
	static void pulse(long now) {
		pulseT0 = now;
	}

	private static int faceOf(Object dir) {
		String n = ((Enum<?>) dir).name();
		return switch (n) {
			case "DOWN" -> 0;
			case "UP" -> 1;
			case "NORTH" -> 2;
			case "SOUTH" -> 3;
			case "WEST" -> 4;
			default -> 5;
		};
	}

	private static void clear(long now) {
		if (cur != null) {
			cur.fadeAt = now;
			FADING.add(cur);
			cur = null;
		}
	}

	/** Смотрим ли на блок: заполняет key, грань и точку на грани; false — нет цели. */
	private static boolean target(Minecraft mc, long[] key, int[] face, double[] anchor, double[] aim) {
		try {
			Object hr = Minecraft.class.getField("hitResult").get(mc);
			if (hr == null) {
				return false;
			}
			Object type = hr.getClass().getMethod("getType").invoke(hr);
			if (!"BLOCK".equals(((Enum<?>) type).name())) {
				return false;
			}
			if (mPos == null) {
				mPos = hr.getClass().getMethod("getBlockPos");
				mDir = hr.getClass().getMethod("getDirection");
				mLoc = hr.getClass().getMethod("getLocation");
			}
			Object pos = mPos.invoke(hr), dir = mDir.invoke(hr), loc = mLoc.invoke(hr);
			if (mAsLong == null) {
				mAsLong = pos.getClass().getMethod("asLong");
				mGetX = pos.getClass().getMethod("getX");
				mGetY = pos.getClass().getMethod("getY");
				mGetZ = pos.getClass().getMethod("getZ");
			}
			int f = faceOf(dir);
			int bx = ((Number) mGetX.invoke(pos)).intValue(), by = ((Number) mGetY.invoke(pos)).intValue(), bz = ((Number) mGetZ.invoke(pos)).intValue();
			Vec3 l = (Vec3) loc;
			long bl = ((Number) mAsLong.invoke(pos)).longValue();
			key[0] = bl * 8L + f;
			key[1] = bl;
			aim[0] = l.x;
			aim[1] = l.y;
			aim[2] = l.z;
			face[0] = f;
			// центр грани; по оси нормали — настоящая поверхность (плита, ступенька)
			anchor[0] = f >= 4 ? l.x : bx + 0.5;
			anchor[1] = f < 2 ? l.y : by + 0.5;
			anchor[2] = (f == 2 || f == 3) ? l.z : bz + 0.5;
			return true;
		} catch (Throwable t) {
			failed = true;
			return false;
		}
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (failed || mc == null || mc.level == null || mc.player == null) {
			return;
		}
		boolean want = Settings.pickRing && Pickaxes.shown();
		long[] key = new long[2];
		int[] face = new int[1];
		double[] anc = new double[3], aim = new double[3];
		if (want && target(mc, key, face, anc, aim)) {
			float size = Math.max(0.3f, Math.min(3f, Settings.pickRingSize));
			if (cur == null || cur.key != key[0] || cur.size != size) {
				clear(now);
				cur = new Ring();
				cur.key = key[0];
				cur.block = key[1];
				cur.face = face[0];
				cur.size = size;
				cur.seed = RNG.nextInt();
				cur.ax = anc[0];
				cur.ay = anc[1];
				cur.az = anc[2];
				// случайное место на грани (а не там, куда смотрит прицел): круг целиком помещается в блок
				double lim = Math.max(0.0, 0.5 - RING_OUT * size - 0.03);
				double r1 = (RNG.nextDouble() * 2 - 1) * lim, r2 = (RNG.nextDouble() * 2 - 1) * lim;
				switch (cur.face) {
					case 0, 1 -> {
						cur.ax += r1;
						cur.az += r2;
					}
					case 2, 3 -> {
						cur.ax += r1;
						cur.ay += r2;
					}
					default -> {
						cur.az += r1;
						cur.ay += r2;
					}
				}
				cur.t0 = now;
			}
			double dx = aim[0] - cur.ax, dy = aim[1] - cur.ay, dz = aim[2] - cur.az, tol = AIM_TOL * cur.size;
			if (dx * dx + dy * dy + dz * dz <= tol * tol) {
				onRingBlock = cur.block;
				onRingAt = now;
			}
		} else {
			clear(now);
		}
		float pulse = pulseK(now);
		if (cur != null) {
			drawRing(g, cur.face, cur.ax, cur.ay, cur.az, (now - cur.t0) / 1000f, 1f, pulse, cur.size, cur.seed);
		}
		for (Iterator<Ring> it = FADING.iterator(); it.hasNext();) {
			Ring r = it.next();
			float f = 1f - (now - r.fadeAt) / 200f;
			if (f <= 0f) {
				it.remove();
				continue;
			}
			drawRing(g, r.face, r.ax, r.ay, r.az, (r.fadeAt - r.t0) / 1000f + (now - r.fadeAt) / 1000f, f * f, 0f, r.size, r.seed);
		}
	}

	private static float pulseK(long now) {
		float u = (now - pulseT0) / 260f;
		return u < 0f || u >= 1f ? 0f : (float) Math.sin(Math.PI * u);
	}

	private static float clamp01(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	private static float outCubic(float u) {
		u = clamp01(u);
		float v = 1f - u;
		return 1f - v * v * v;
	}

	/** «Пружина»: 0 → 1 с лёгким перелётом. */
	private static float back(float u) {
		u = clamp01(u);
		float c1 = 1.9f, c3 = c1 + 1f, v = u - 1f;
		return 1f + c3 * v * v * v + c1 * v * v;
	}

	// ------------------------------------------------------------------ рисование круга как на референсе Fortnite
	// Кольцо с разрывом внизу, тёмная полупрозрачная середина, оранжевая точка, голографические горизонтальные линии и глитч.
	// Всё строится в плоскости грани (u, v) и режется на горизонтальные полосы: полосы можно сдвигать (глитч) и затемнять (линии).

	private static final int NB = 22;
	private static final float VR = 0.36f;
	private static final float BH = 2f * VR / NB;
	private static final float[] SHIFT = new float[NB], BAND_A = new float[NB], BAND_G = new float[NB];
	/** Голографические линии включены для кольца, выключены для сплошной точки и середины. */
	private static boolean stripes = true;

	private static final class Poly {
		final float[] u = new float[12], v = new float[12], a = new float[12], r = new float[12], gg = new float[12], b = new float[12];
		int n;

		void set(int i, float uu, float vv, int argb) {
			u[i] = uu;
			v[i] = vv;
			a[i] = (argb >>> 24) & 255;
			r[i] = (argb >> 16) & 255;
			gg[i] = (argb >> 8) & 255;
			b[i] = argb & 255;
		}

		void copyVert(Poly o, int i, int j) {
			u[j] = o.u[i];
			v[j] = o.v[i];
			a[j] = o.a[i];
			r[j] = o.r[i];
			gg[j] = o.gg[i];
			b[j] = o.b[i];
		}
	}

	private static final Poly PIN = new Poly(), PA = new Poly(), PB = new Poly();

	/** Отсекает полигон по прямой v = lim: keepAbove — оставить часть с v >= lim, иначе v <= lim. */
	private static void clip(Poly in, Poly out, float lim, boolean keepAbove) {
		out.n = 0;
		for (int i = 0; i < in.n; i++) {
			int j = (i + 1) % in.n;
			float vi = in.v[i] - lim, vj = in.v[j] - lim;
			boolean ii = keepAbove ? vi >= 0 : vi <= 0, jj = keepAbove ? vj >= 0 : vj <= 0;
			if (ii && out.n < 11) {
				out.copyVert(in, i, out.n++);
			}
			if (ii != jj && out.n < 11) {
				float k = vi / (vi - vj);
				int o = out.n++;
				out.u[o] = in.u[i] + (in.u[j] - in.u[i]) * k;
				out.v[o] = lim;
				out.a[o] = in.a[i] + (in.a[j] - in.a[i]) * k;
				out.r[o] = in.r[i] + (in.r[j] - in.r[i]) * k;
				out.gg[o] = in.gg[i] + (in.gg[j] - in.gg[i]) * k;
				out.b[o] = in.b[i] + (in.b[j] - in.b[i]) * k;
			}
		}
	}

	private static int col(Poly p, int i, float aMul) {
		return Gfx.argb(Math.round(p.a[i] * aMul), Math.round(p.r[i]), Math.round(p.gg[i]), Math.round(p.b[i]));
	}

	/** Рисует полигон PIN, порезанный на полосы; каждая полоса сдвинута на SHIFT[k] + du и умножает прозрачность на BAND_A[k] * aMul. */
	private static void emit(Gfx g, float du, float aMul) {
		float vmin = 1e9f, vmax = -1e9f;
		for (int i = 0; i < PIN.n; i++) {
			vmin = Math.min(vmin, PIN.v[i]);
			vmax = Math.max(vmax, PIN.v[i]);
		}
		int k0 = Math.max(0, (int) Math.floor((vmin + VR) / BH)), k1 = Math.min(NB - 1, (int) Math.floor((vmax + VR) / BH));
		for (int k = k0; k <= k1; k++) {
			float lo = -VR + k * BH, hi = lo + BH;
			clip(PIN, PA, lo, true);
			if (PA.n < 3) {
				continue;
			}
			clip(PA, PB, hi, false);
			if (PB.n < 3) {
				continue;
			}
			float sh = SHIFT[k] + du, am = (stripes ? BAND_A[k] : BAND_G[k]) * aMul;
			for (int i = 1; i + 1 < PB.n; i++) {
				g.quad(Gfx.p(PB.u[0] + sh, 0f, PB.v[0]), Gfx.p(PB.u[i] + sh, 0f, PB.v[i]), Gfx.p(PB.u[i + 1] + sh, 0f, PB.v[i + 1]),
						Gfx.p(PB.u[i + 1] + sh, 0f, PB.v[i + 1]), col(PB, 0, am), col(PB, i, am), col(PB, i + 1, am), col(PB, i + 1, am));
			}
		}
	}

	private static void tri(Gfx g, float u0, float v0, int c0, float u1, float v1, int c1, float u2, float v2, int c2, float du, float aMul) {
		PIN.n = 3;
		PIN.set(0, u0, v0, c0);
		PIN.set(1, u1, v1, c1);
		PIN.set(2, u2, v2, c2);
		emit(g, du, aMul);
	}

	private static void quadUV(Gfx g, float u0, float v0, int c0, float u1, float v1, int c1, float u2, float v2, int c2, float u3, float v3, int c3,
			float du, float aMul) {
		PIN.n = 4;
		PIN.set(0, u0, v0, c0);
		PIN.set(1, u1, v1, c1);
		PIN.set(2, u2, v2, c2);
		PIN.set(3, u3, v3, c3);
		emit(g, du, aMul);
	}

	private static int rgba(int a, int r, int gc, int b) {
		return Gfx.argb(a, r, gc, b);
	}

	/** Дуга кольца от a0 до a1 (рад) радиусом R, полутолщиной th, со свечением gl; цвета краёв/середины ядра и свечения. */
	private static void ringArc(Gfx g, float a0, float a1, float R, float th, float gl, int cGlow, int cEdge, int cMid, float du, float aMul) {
		int steps = Math.max(4, Math.round((a1 - a0) / 0.18f));
		float rg0 = R - th - gl, r0 = R - th, r1 = R + th, rg1 = R + th + gl;
		for (int k = 0; k < steps; k++) {
			float ta = a0 + (a1 - a0) * k / steps, tb = a0 + (a1 - a0) * (k + 1) / steps;
			float ca = (float) Math.cos(ta), sa = (float) Math.sin(ta), cb = (float) Math.cos(tb), sb = (float) Math.sin(tb);
			if (gl > 0f) {
				quadUV(g, rg0 * ca, rg0 * sa, cGlow, r0 * ca, r0 * sa, cEdge, r0 * cb, r0 * sb, cEdge, rg0 * cb, rg0 * sb, cGlow, du, aMul);
			}
			quadUV(g, r0 * ca, r0 * sa, cEdge, R * ca, R * sa, cMid, R * cb, R * sb, cMid, r0 * cb, r0 * sb, cEdge, du, aMul);
			quadUV(g, R * ca, R * sa, cMid, r1 * ca, r1 * sa, cEdge, r1 * cb, r1 * sb, cEdge, R * cb, R * sb, cMid, du, aMul);
			if (gl > 0f) {
				quadUV(g, r1 * ca, r1 * sa, cEdge, rg1 * ca, rg1 * sa, cGlow, rg1 * cb, rg1 * sb, cGlow, r1 * cb, r1 * sb, cEdge, du, aMul);
			}
		}
	}

	/** Кольцо из двух дуг с двумя разрывами напротив друг друга: центр первого разрыва gapC (полуширина gh1), второй — на противоположной стороне (gh2). */
	private static void twoArcs(Gfx g, float gapC, float gh1, float gh2, float R, float th, float gl, int cGlow, int cEdge, int cMid, float du) {
		ringArc(g, gapC + gh1, gapC + Gfx.PI - gh2, R, th, gl, cGlow, cEdge, cMid, du, 1f);
		ringArc(g, gapC + Gfx.PI + gh2, gapC + Gfx.TAU - gh1, R, th, gl, cGlow, cEdge, cMid, du, 1f);
	}

	private static void disc(Gfx g, float r, int cCenter, int cEdge, int n, float du, float aMul) {
		for (int k = 0; k < n; k++) {
			float ta = Gfx.TAU * k / n, tb = Gfx.TAU * (k + 1) / n;
			tri(g, 0f, 0f, cCenter, r * (float) Math.cos(ta), r * (float) Math.sin(ta), cEdge, r * (float) Math.cos(tb), r * (float) Math.sin(tb), cEdge, du, aMul);
		}
	}

	private static void haloRing(Gfx g, float r0, float r1, int cIn, int cOut, int n, float du, float aMul) {
		for (int k = 0; k < n; k++) {
			float ta = Gfx.TAU * k / n, tb = Gfx.TAU * (k + 1) / n;
			float ca = (float) Math.cos(ta), sa = (float) Math.sin(ta), cb = (float) Math.cos(tb), sb = (float) Math.sin(tb);
			quadUV(g, r0 * ca, r0 * sa, cIn, r1 * ca, r1 * sa, cOut, r1 * cb, r1 * sb, cOut, r0 * cb, r0 * sb, cIn, du, aMul);
		}
	}

	private static float hash(int a, int b, int c) {
		int h = a * 374761393 + b * 668265263 + c * 1274126177;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	/** Сила глитча 0..1: сильный при появлении, редкие короткие всплески, вспышка при ударе. */
	static float glitch(float t, int seed, float pulse) {
		float k = 0.04f;
		float x = 1f - clamp01(t / 0.55f);
		k = Math.max(k, x * x * (3f - 2f * x) * 1.0f);
		float tt = t + (seed & 1023) * 0.0137f;
		int bucket = (int) Math.floor(tt / 0.85f);
		float local = tt - bucket * 0.85f;
		if (hash(bucket, 3, seed) < 0.62f) {
			float st = hash(bucket, 4, seed) * 0.62f, len = 0.06f + 0.12f * hash(bucket, 5, seed);
			if (local >= st && local < st + len) {
				k = Math.max(k, 0.55f + 0.45f * hash(bucket, 6, seed));
			}
		}
		return Math.max(k, pulse * 0.9f);
	}

	/**
	 * Рисует круг на грани. face — номер грани, (ax, ay, az) — центр круга в мире, t — секунды с появления,
	 * fade — общая прозрачность (угасание), pulse — вспышка удара 0..1, size — множитель размера, seed — для случайного глитча.
	 */
	static void drawRing(Gfx g, int face, double ax, double ay, double az, float t, float fade, float pulse, float size, int seed) {
		if (fade <= 0.01f) {
			return;
		}
		float appearA = outCubic(t / 0.22f);
		float ringS = 0.55f + 0.45f * back(t / 0.50f);
		float dotS = back((t - 0.14f) / 0.46f);
		float outerU = outCubic(t / 0.62f);
		float outerS = 1f + 1.55f * (1f - outerU);
		float outerA = outCubic(t / 0.18f) * (1f - clamp01((t - 0.42f) / 0.22f));
		float idle = clamp01((t - 0.55f) / 0.4f);
		float breathe = 1f + idle * 0.025f * (float) Math.sin(t * 4.5f) + pulse * 0.16f;
		float white = Math.min(1f, pulse * 0.9f);
		float gk = glitch(t, seed, pulse);

		// полосы: сдвиг (глитч) и «голографические» линии; меняются 25 раз в секунду, как цифровой сбой
		int step = (int) (t * 25f);
		for (int k = 0; k < NB; k++) {
			float r1 = hash(k, step, seed), r2 = hash(k, step + 977, seed);
			SHIFT[k] = r1 < 0.34f * gk ? (hash(k, step + 31, seed) * 2f - 1f) * 0.085f * gk : 0f;
			BAND_G[k] = r2 < 0.15f * gk ? 0.28f : 1f;
			BAND_A[k] = ((k & 1) == 0 ? 1f : 0.62f) * BAND_G[k];
		}
		float du = 0.004f + 0.022f * gk;

		g.push();
		g.world(ax, ay, az);
		// локальная ось Y — нормаль грани
		switch (face) {
			case 0 -> g.rotX(Gfx.PI);
			case 2 -> g.rotX(-Gfx.PI / 2f);
			case 3 -> g.rotX(Gfx.PI / 2f);
			case 4 -> g.rotZ(Gfx.PI / 2f);
			case 5 -> g.rotZ(-Gfx.PI / 2f);
			default -> { }
		}
		if (face >= 4) {
			g.rotY(Gfx.PI / 2f);   // чтобы полосы были горизонтальными и на боковых гранях
		}
		g.translate(0f, 0.012f, 0f);
		g.scale(size, 1f, size);

		float A = fade * appearA;
		// большое кольцо при появлении сжимается к основному и исчезает
		if (outerA > 0.01f) {
			float ro = 0.235f * outerS;
			g.push();
			g.translate(0f, -0.002f, 0f);
			haloRing(g, ro - 0.010f, ro + 0.010f, rgba(Math.round(190 * outerA * fade), 120, 200, 255), rgba(Math.round(190 * outerA * fade), 120, 200, 255), 40, 0f, 1f);
			haloRing(g, ro + 0.010f, ro + 0.035f, rgba(Math.round(150 * outerA * fade), 110, 190, 255), rgba(0, 110, 190, 255), 40, 0f, 1f);
			haloRing(g, ro - 0.035f, ro - 0.010f, rgba(0, 110, 190, 255), rgba(Math.round(150 * outerA * fade), 110, 190, 255), 40, 0f, 1f);
			g.pop();
		}

		float s = ringS * breathe;
		g.scale(s, 1f, s);
		float R = 0.235f, th = 0.042f, gl = 0.03f;
		// два разрыва друг напротив друга (как на кольце Fortnite): внизу побольше, вверху поменьше
		float gapC = (face == 2 || face == 4) ? -0.785f : 0.785f, gh1 = 0.30f, gh2 = 0.20f;
		float a1 = gapC + Gfx.TAU - gh1;

		// тёмная полупрозрачная середина
		disc(g, R - th, rgba(Math.round(125 * A), 10, 30, 92), rgba(Math.round(190 * A), 8, 26, 86), 28, 0f, 1f);
		g.translate(0f, 0.0015f, 0f);
		// RGB-разброс: красная и голубая копии кольца с разным сдвигом по горизонтали
		float split = 0.55f * A;
		if (split > 0.02f) {
			twoArcs(g, gapC, gh1, gh2, R, th * 0.85f, 0f, rgba(0, 255, 60, 90), rgba(Math.round(150 * split), 255, 60, 100), rgba(Math.round(190 * split), 255, 90, 120), -du);
			twoArcs(g, gapC, gh1, gh2, R, th * 0.85f, 0f, rgba(0, 40, 255, 255), rgba(Math.round(150 * split), 40, 235, 255), rgba(Math.round(190 * split), 90, 255, 255), du);
		}
		g.translate(0f, 0.0015f, 0f);
		// основное кольцо: светло-голубое с яркой серединой и мягким свечением
		int cE = rgba(Math.round(225 * A), Math.round(95 + 120 * white), Math.round(182 + 60 * white), 247);
		int cM = rgba(Math.round(250 * A), Math.round(205 + 50 * white), Math.round(236 + 19 * white), 255);
		int cG = rgba(0, 80, 170, 255);
		twoArcs(g, gapC, gh1, gh2, R, th, gl, cG, cE, cM, 0f);
		g.translate(0f, 0.0015f, 0f);
		// белый кончик на краю разрыва
		float tipA = a1, tipR0 = R - th - 0.008f, tipR1 = R + th + 0.008f, tipLen = 0.15f;
		int cw = rgba(Math.round(250 * A), 255, 255, 255);
		tri(g, tipR0 * (float) Math.cos(tipA), tipR0 * (float) Math.sin(tipA), cw, tipR1 * (float) Math.cos(tipA), tipR1 * (float) Math.sin(tipA), cw,
				R * (float) Math.cos(tipA + tipLen), R * (float) Math.sin(tipA + tipLen), rgba(Math.round(200 * A), 210, 240, 255), 0f, 1f);
		g.translate(0f, 0.0015f, 0f);
		// оранжевая точка в центре
		stripes = false;
		float dr = 0.092f * dotS * (1f + pulse * 0.30f);
		if (dr > 0.003f) {
			float da = Math.min(1f, dotS) * fade;
			haloRing(g, dr * 0.9f, dr * 1.9f, rgba(Math.round(130 * da), 255, 110, 60), rgba(0, 255, 100, 50), 20, 0f, 1f);
			g.translate(0f, 0.0015f, 0f);
			disc(g, dr, rgba(Math.round(255 * da), 255, Math.round(120 + 110 * white), Math.round(78 + 150 * white)), rgba(Math.round(255 * da), 255, 98, 58), 20, 0f, 1f);
		}
		stripes = true;
		g.pop();
	}
}
