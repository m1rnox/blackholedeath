package com.blackholedeath;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Круг-мишень как в Fortnite: на той стороне блока, на которую вы смотрите (кирка в руках), появляется двойное голубое кольцо
 * с оранжевой полосатой точкой: тонкое внешнее кольцо с утолщением (ползёт против часовой), толстое внутреннее с двумя разрывами
 * (крутится по часовой), точка сжимается и мигает, раз в 0,5 с по углам вспыхивают 4 полосатых треугольника, изредка идёт глитч.
 * Меняется грань или блок: старый круг гаснет, новый появляется заново. Удар кирки по блоку даёт короткую вспышку.
 * Выключается в настройках («Круг-мишень на блоке»).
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
	/** Круг считается «под прицелом», если точка взгляда не дальше (этот множитель × размер круга) от его центра: видимое кольцо ≈ 0.30. */
	private static final double AIM_TOL = 0.30;
	/** Внешний радиус круга вместе со свечением при размере 1 (блок — 0.5 от центра до края). */
	private static final double RING_OUT = 0.40;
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

	// ------------------------------------------------------------------ рисование круга как на видео Fortnite
	// Всё строится в плоскости грани: u — вправо, v — вниз (так, как видит игрок). Игра рисует «лентой» из треугольников
	// (TRIANGLE_STRIP), поэтому каждая фигура выводится через Gfx.tri: с «склейкой» вырожденными вершинами, без лишних треугольников.

	/** Радиус внешнего кольца при размере 1 (блок — 1.0 в поперечнике). */
	private static final float RO = 0.32f;
	/** Внутреннее кольцо: радиус середины и полутолщина. */
	private static final float RI = 0.615f * RO, THI = 0.095f * RO;
	/** Горизонтальные полосы для глитча (сдвиг по u); без глитча фигуры рисуются целиком. */
	private static final int NB = 28;
	private static final float VR = 0.46f;
	private static final float BH = 2f * VR / NB;
	private static final float[] SHIFT = new float[NB];
	private static boolean direct = true;
	/** Радиальная «рябь» колец при глитче: амплитуда и фазы. */
	private static float wobA, wobP1, wobP2, wobP3;
	/** Один цикл как на видео: 0,5 секунды (взмах кирки). */
	private static final float CYC = 0.5f;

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

	/** Выпуклый полигон веером треугольников (каждый — отдельная «склеенная» фигура ленты), со сдвигом по u. */
	private static void fan(Gfx g, Poly p, float sh, float aMul) {
		for (int i = 1; i + 1 < p.n; i++) {
			g.tri(Gfx.p(p.u[0] + sh, 0f, p.v[0]), Gfx.p(p.u[i] + sh, 0f, p.v[i]), Gfx.p(p.u[i + 1] + sh, 0f, p.v[i + 1]),
					col(p, 0, aMul), col(p, i, aMul), col(p, i + 1, aMul));
		}
	}

	/** Выводит полигон PIN. При глитче режет на горизонтальные полосы и сдвигает каждую на SHIFT[k] + du. */
	private static void emit(Gfx g, float du, float aMul) {
		if (direct) {
			fan(g, PIN, du, aMul);
			return;
		}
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
			fan(g, PB, SHIFT[k] + du, aMul);
		}
	}

	private static void triUV(Gfx g, float u0, float v0, int c0, float u1, float v1, int c1, float u2, float v2, int c2, float du, float aMul) {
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

	/** Радиальная рябь при глитче: 1 без глитча. */
	private static float wob(float a) {
		if (wobA == 0f) {
			return 1f;
		}
		return 1f + wobA * (0.5f * (float) Math.sin(a * 3f + wobP1) + 0.3f * (float) Math.sin(a * 5f + wobP2) + 0.2f * (float) Math.sin(a * 8f + wobP3));
	}

	/** Лента между радиусами rA (цвет cA) и rB (цвет cB) по дуге a0..a1. */
	private static void band(Gfx g, float a0, float a1, float rA, int cA, float rB, int cB, float du, float aMul) {
		int n = Math.max(2, Math.round(Math.abs(a1 - a0) / (wobA > 0f ? 0.12f : 0.2f)));
		float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), w0 = wob(a0);
		for (int k = 1; k <= n; k++) {
			float a = a0 + (a1 - a0) * k / n;
			float c1 = (float) Math.cos(a), s1 = (float) Math.sin(a), w1 = wob(a);
			quadUV(g, rA * w0 * c0, rA * w0 * s0, cA, rB * w0 * c0, rB * w0 * s0, cB, rB * w1 * c1, rB * w1 * s1, cB, rA * w1 * c1, rA * w1 * s1, cA, du, aMul);
			c0 = c1;
			s0 = s1;
			w0 = w1;
		}
	}

	/** Дуга кольца с мягкими краями: R — радиус середины, th — полутолщина ядра, gl — ширина свечения за краями. */
	private static void ringProf(Gfx g, float a0, float a1, float R, float th, float gl, int cGlow, int cEdge, int cCore, float du, float aMul) {
		float k = 0.45f;
		if (gl > 0f) {
			band(g, a0, a1, R - th - gl, cGlow, R - th, cEdge, du, aMul);
		}
		band(g, a0, a1, R - th, cEdge, R - th * k, cCore, du, aMul);
		band(g, a0, a1, R - th * k, cCore, R + th * k, cCore, du, aMul);
		band(g, a0, a1, R + th * k, cCore, R + th, cEdge, du, aMul);
		if (gl > 0f) {
			band(g, a0, a1, R + th, cEdge, R + th + gl, cGlow, du, aMul);
		}
	}

	/** Внутреннее кольцо из двух дуг с двумя разрывами (центр первого — gap, второго — напротив). */
	private static void twoArcs(Gfx g, float gap, float half, float R, float th, float gl, int cGlow, int cEdge, int cCore, float du, float aMul) {
		float sep = Gfx.PI - 0.1f;
		ringProf(g, gap + half, gap + sep - half, R, th, gl, cGlow, cEdge, cCore, du, aMul);
		ringProf(g, gap + sep + half, gap + Gfx.TAU - half, R, th, gl, cGlow, cEdge, cCore, du, aMul);
	}

	/** Утолщение внешнего кольца («серп»): центр mid, полуширина half по углу, выпирает наружу на E в самой толстой части. */
	private static void crescent(Gfx g, float mid, float half, float R, float th, float E, float gl, int cCore, int cGlow, float aMul) {
		int n = Math.max(6, Math.round(2f * half / (wobA > 0f ? 0.1f : 0.16f)));
		float rin = R - th * 0.6f;
		float pe = 0f, pc = (float) Math.cos(mid - half), ps = (float) Math.sin(mid - half), pw = wob(mid - half);
		for (int k = 1; k <= n; k++) {
			float x = (float) k / n, a = mid - half + 2f * half * x;
			float e = E * (float) Math.pow(Math.sin(Math.PI * x), 0.8);
			float c = (float) Math.cos(a), s = (float) Math.sin(a), w = wob(a);
			float ro0 = R + th + pe, ro1 = R + th + e;
			quadUV(g, rin * pw * pc, rin * pw * ps, cCore, ro0 * pw * pc, ro0 * pw * ps, cCore, ro1 * w * c, ro1 * w * s, cCore, rin * w * c, rin * w * s, cCore, 0f, aMul);
			if (gl > 0f) {
				float go0 = ro0 + gl * (0.3f + 0.7f * pe / E), go1 = ro1 + gl * (0.3f + 0.7f * e / E);
				quadUV(g, ro0 * pw * pc, ro0 * pw * ps, cCore, go0 * pw * pc, go0 * pw * ps, cGlow, go1 * w * c, go1 * w * s, cGlow, ro1 * w * c, ro1 * w * s, cCore, 0f, aMul);
			}
			pe = e;
			pc = c;
			ps = s;
			pw = w;
		}
	}

	private static void disc(Gfx g, float r, int cCenter, int cEdge, int n, float cu, float cv, float du, float aMul) {
		for (int k = 0; k < n; k++) {
			float ta = Gfx.TAU * k / n, tb = Gfx.TAU * (k + 1) / n;
			triUV(g, cu, cv, cCenter, cu + r * (float) Math.cos(ta), cv + r * (float) Math.sin(ta), cEdge, cu + r * (float) Math.cos(tb), cv + r * (float) Math.sin(tb), cEdge, du, aMul);
		}
	}

	private static void haloRing(Gfx g, float r0, float r1, int cIn, int cOut, int n, float du, float aMul) {
		for (int k = 0; k < n; k++) {
			float ta = Gfx.TAU * k / n, tb = Gfx.TAU * (k + 1) / n;
			float ca = (float) Math.cos(ta), sa = (float) Math.sin(ta), cb = (float) Math.cos(tb), sb = (float) Math.sin(tb);
			quadUV(g, r0 * ca, r0 * sa, cIn, r1 * ca, r1 * sa, cOut, r1 * cb, r1 * sb, cOut, r0 * cb, r0 * sb, cIn, du, aMul);
		}
	}

	/** Горизонтальная полоска (для полосок на точке и треугольниках). */
	private static void bar(Gfx g, float u0, float u1, float v0, float v1, int c) {
		quadUV(g, u0, v0, c, u1, v0, c, u1, v1, c, u0, v1, c, 0f, 1f);
	}

	private static float hash(int a, int b, int c) {
		int h = a * 374761393 + b * 668265263 + c * 1274126177;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	/** Сила глитча 0..1: сильный при появлении, затем примерно раз в секунду короткий всплеск (~0.3 с), как на видео. */
	static float glitch(float t, int seed, float pulse) {
		float x = 1f - clamp01(t / 0.5f);
		float k = x * x * (3f - 2f * x);
		float tt = t + (seed & 1023) * 0.0137f;
		int bucket = (int) Math.floor(tt / 1.0f);
		float local = tt - bucket;
		if (hash(bucket, 3, seed) < 0.75f) {
			float st = hash(bucket, 4, seed) * 0.65f, len = 0.26f + 0.10f * hash(bucket, 5, seed);
			if (local >= st && local < st + len) {
				float h = (float) Math.sin(Math.PI * (local - st) / len);
				k = Math.max(k, (0.55f + 0.45f * hash(bucket, 6, seed)) * (float) Math.pow(h, 0.6));
			}
		}
		return Math.max(k, pulse * 0.25f);
	}

	/** Прозрачность угловых треугольников в фазе цикла s (сек): вспыхивают, держатся, гаснут. */
	private static float triAlpha(float s) {
		if (s >= 0.4167f) {
			return s < 0.4333f ? 0.45f : 1f;
		}
		if (s < 0.0667f) {
			return 1f;
		}
		if (s < 0.15f) {
			return 1f - 0.65f * (s - 0.0667f) / 0.0833f;
		}
		if (s < 0.1833f) {
			return 0.35f * (1f - (s - 0.15f) / 0.0333f);
		}
		return 0f;
	}

	/** Радиус точки (в долях радиуса внешнего кольца) в фазе цикла s; 0 — точки нет. */
	private static float dotRadius(float s) {
		if (s < 0.0167f) {
			return 0.206f;
		}
		if (s < 0.2f) {
			return 0f;
		}
		float r;
		if (s < 0.3f) {
			r = 0.284f;
		} else if (s < 0.4f) {
			r = 0.284f - (s - 0.3f) / 0.1f * 0.059f;
		} else {
			r = 0.225f - (s - 0.4f) / 0.1f * 0.019f;
		}
		return r * (s < 0.2167f ? 0.75f + 0.25f * (s - 0.2f) / 0.0167f : 1f);
	}

	/** Угловой треугольник: прямой угол смотрит к центру, полоски красные и бледно-розовые. (sx, sy) — угол: -1/1 по u и по v. */
	private static void corner(Gfx g, float sx, float sy, float alpha, float du, float dv) {
		float L = 0.38f * RO, u0 = sx * 0.93f * RO + du, v0 = sy * 0.96f * RO + dv;
		float u1 = u0 + sx * L, v2 = v0 + sy * L;
		int base = rgba(Math.round(240 * alpha), 238, 74, 52);
		triUV(g, u0, v0, base, u1, v0, base, u0, v2, base, 0f, 1f);
		int bc = rgba(Math.round(215 * alpha), 255, 205, 200);
		float hh = 0.05f * L;
		for (int k = 0; k < 4; k++) {
			float f = 0.17f + 0.2f * k, y = v0 + sy * f * L, w = L * (1f - f) * 0.96f;
			bar(g, Math.min(u0, u0 + sx * w), Math.max(u0, u0 + sx * w), y - hh, y + hh, bc);
		}
	}

	/** Оранжевая точка с горизонтальными полосками (pink — розовая вспышка без полосок). */
	private static void dot(Gfx g, float r, float alpha, boolean pink, float cu, float cv) {
		int base = pink ? rgba(Math.round(230 * alpha), 235, 112, 168) : rgba(Math.round(255 * alpha), 255, 96, 56);
		disc(g, r, base, base, 22, cu, cv, 0f, 1f);
		if (pink) {
			return;
		}
		g.translate(0f, 0.001f, 0f);
		int bc = rgba(Math.round(205 * alpha), 255, 205, 188);
		for (int k = 0; k < 6; k++) {
			float y = r * (-0.75f + 0.3f * k), hw = (float) Math.sqrt(Math.max(0f, r * r - y * y)) * 0.98f, hh = r * 0.055f;
			bar(g, cu - hw, cu + hw, cv + y - hh, cv + y + hh, bc);
		}
	}

	// Базис грани: локальный x → вправо для зрителя, y → наружу (нормаль), z → вниз для зрителя. Правая тройка (U, N, V): U × N = V.
	// Грани: 0 вниз, 1 вверх, 2 север, 3 юг, 4 запад, 5 восток.
	private static final float[][] FACE_BASIS = {
			{1, 0, 0, 0, -1, 0, 0, 0, -1},
			{1, 0, 0, 0, 1, 0, 0, 0, 1},
			{-1, 0, 0, 0, 0, -1, 0, -1, 0},
			{1, 0, 0, 0, 0, 1, 0, -1, 0},
			{0, 0, 1, -1, 0, 0, 0, -1, 0},
			{0, 0, -1, 1, 0, 0, 0, -1, 0}};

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
		float dotS = clamp01(back((t - 0.10f) / 0.30f));
		float outerU = outCubic(t / 0.62f);
		float outerS = 1f + 1.55f * (1f - outerU);
		float outerA = outCubic(t / 0.18f) * (1f - clamp01((t - 0.42f) / 0.22f));
		float gk = glitch(t, seed, pulse);
		float A = fade * appearA;

		// глитч: полосы со сдвигом, радиальная рябь, цветовое расслоение; параметры меняются 25 раз в секунду, как цифровой сбой
		int step = (int) (t * 25f);
		direct = gk < 0.06f;
		wobA = gk > 0.08f ? gk * 0.07f : 0f;
		wobP1 = hash(step, 11, seed) * Gfx.TAU;
		wobP2 = hash(step, 12, seed) * Gfx.TAU;
		wobP3 = hash(step, 13, seed) * Gfx.TAU;
		for (int k = 0; k < NB; k++) {
			SHIFT[k] = !direct && hash(k, step, seed) < 0.30f * gk ? (hash(k, step + 31, seed) * 2f - 1f) * 0.07f * gk : 0f;
		}
		float du = 0.003f + 0.02f * gk;

		// фаза 0,5-секундного цикла: при появлении точка уже видна
		float s = ((t + 0.30f) % CYC + CYC) % CYC;
		float triA = triAlpha(s) * A;
		float dotR = dotRadius(s);
		float seedPh = hash(seed, 7, 3) * Gfx.TAU;
		float gapPhi = seedPh + 3.1416f * t;                                   // внутреннее кольцо: по часовой, ~180°/с
		float crMid = 2.1f + (hash(seed, 8, 5) - 0.5f) - 1.48f * t;             // серп внешнего кольца: против часовой, ~85°/с

		g.push();
		g.world(ax, ay, az);
		float[] b = FACE_BASIS[Math.max(0, Math.min(5, face))];
		g.basis(b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7], b[8]);
		g.translate(0f, 0.012f, 0f);
		g.scale(size, 1f, size);

		// большое кольцо при появлении сжимается к внешнему кольцу и исчезает
		if (outerA > 0.01f) {
			float ro = RO * outerS;
			int oc = rgba(Math.round(190 * outerA * fade), 70, 190, 245), oe = rgba(0, 40, 140, 235);
			g.push();
			g.translate(0f, -0.002f, 0f);
			direct = true;
			wobA = 0f;
			haloRing(g, ro - 0.008f, ro + 0.008f, oc, oc, 40, 0f, 1f);
			haloRing(g, ro + 0.008f, ro + 0.034f, oc, oe, 40, 0f, 1f);
			haloRing(g, ro - 0.034f, ro - 0.008f, oe, oc, 40, 0f, 1f);
			direct = gk < 0.06f;
			wobA = gk > 0.08f ? gk * 0.07f : 0f;
			g.pop();
		}

		float sc = ringS * (1f + pulse * 0.10f);
		g.scale(sc, 1f, sc);

		// тёмная мягкая тень вокруг и тёмная полупрозрачная середина
		boolean dd = direct;
		float ww = wobA;
		direct = true;
		wobA = 0f;
		haloRing(g, RO, RO * 1.8f, rgba(Math.round(78 * A * (1f - 0.7f * pulse)), 10, 16, 40), rgba(0, 10, 16, 40), 36, 0f, 1f);
		disc(g, RO * 0.985f, rgba(Math.round(110 * A), 12, 22, 50), rgba(Math.round(150 * A), 10, 20, 48), 34, 0f, 0f, 0f, 1f);
		g.translate(0f, 0.0015f, 0f);
		// вспышка при ударе: голубое сияние вокруг
		if (pulse > 0.02f) {
			int bl = rgba(Math.round(170 * pulse * A), 70, 190, 255);
			haloRing(g, RO * 0.9f, RO * 1.9f, bl, rgba(0, 40, 150, 255), 36, 0f, 1f);
			g.translate(0f, 0.0015f, 0f);
		}
		direct = dd;
		wobA = ww;

		// внешнее тонкое кольцо и серп
		float th = 0.0075f, gl = 0.013f + 0.02f * pulse;
		int cOuterE = rgba(Math.round(235 * A), 38, 160, 238), cOuterC = rgba(Math.round(255 * A), 62, 192, 245), cOuterG = rgba(0, 20, 110, 230);
		ringProf(g, 0f, Gfx.TAU, RO, th, gl, cOuterG, cOuterE, cOuterC, 0f, 1f);
		g.translate(0f, 0.0015f, 0f);
		crescent(g, crMid, 0.95f, RO, th, 0.036f, 0.012f + 0.02f * pulse, rgba(Math.round(255 * A), 40, 178, 240), cOuterG, 1f);
		g.translate(0f, 0.0015f, 0f);

		// внутреннее кольцо: цветовое расслоение при глитче (красная и голубая копии), затем основное светло-голубое
		float half = 0.15f;
		if (gk > 0.12f) {
			float sp = Math.min(1f, gk) * 0.55f * A;
			twoArcs(g, gapPhi, half, RI, THI * 0.85f, 0f, rgba(0, 255, 60, 90), rgba(Math.round(150 * sp), 255, 60, 100), rgba(Math.round(190 * sp), 255, 90, 120), -du, 1f);
			twoArcs(g, gapPhi, half, RI, THI * 0.85f, 0f, rgba(0, 40, 255, 255), rgba(Math.round(150 * sp), 40, 235, 255), rgba(Math.round(190 * sp), 90, 255, 255), du, 1f);
			g.translate(0f, 0.0015f, 0f);
		}
		float white = Math.min(1f, pulse * 0.4f);
		int cE = rgba(Math.round(235 * A), Math.round(100 + 120 * white), Math.round(196 + 49 * white), 242);
		int cC = rgba(Math.round(255 * A), Math.round(172 + 78 * white), Math.round(230 + 25 * white), 250);
		int cG = rgba(0, 70, 160, 235);
		twoArcs(g, gapPhi, half, RI, THI, 0.012f + 0.016f * pulse, cG, cE, cC, 0f, 1f);
		g.translate(0f, 0.0015f, 0f);

		// угловые треугольники (раз в цикл на 0.2 секунды)
		if (triA > 0.02f) {
			float jx = gk > 0.1f ? (hash(step, 41, seed) - 0.5f) * 0.05f * gk : 0f, jy = gk > 0.1f ? (hash(step, 42, seed) - 0.5f) * 0.05f * gk : 0f;
			corner(g, -1f, -1f, triA, jx, jy);
			corner(g, 1f, -1f, triA, jx, jy);
			corner(g, -1f, 1f, triA, jx, jy);
			corner(g, 1f, 1f, triA, jx, jy);
			g.translate(0f, 0.0015f, 0f);
		}

		// оранжевая точка в центре
		float dr = dotR * RO * dotS * (1f + pulse * 0.25f);
		if (dr > 0.002f) {
			float da = Math.min(1f, dotS) * fade;
			boolean flash = s < 0.0167f;
			float cu = 0f, cv = 0f;
			if (gk > 0.1f) {
				dr *= 1f + 0.35f * gk * (hash(step, 51, seed) - 0.5f) * 2f;
				cu = (hash(step, 52, seed) - 0.5f) * 0.05f * gk;
				cv = (hash(step, 53, seed) - 0.5f) * 0.05f * gk;
			}
			direct = true;
			wobA = 0f;
			dot(g, dr, da, flash, cu, cv);
		}
		direct = true;
		wobA = 0f;
		g.pop();
	}
}
