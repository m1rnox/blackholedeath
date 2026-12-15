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
		long t0 = -1, fadeAt = -1;
	}

	private static Ring cur;
	private static final List<Ring> FADING = new ArrayList<>();
	private static long pulseT0 = -100000L;
	/** Куда сейчас смотрит прицел относительно круга: блок (asLong) и время, когда прицел последний раз был внутри круга. */
	static long onRingBlock = Long.MIN_VALUE, onRingAt = -100000L;
	/** Круг считается «под прицелом», если точка взгляда не дальше этого расстояния от его центра (радиус кольца 0.255). */
	private static final double AIM_TOL = 0.30;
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
			// точка на поверхности: по оси нормали берём настоящую поверхность (плита, ступенька), по остальным — не дальше 0.16 от центра грани
			double cx = bx + 0.5, cy = by + 0.5, cz = bz + 0.5;
			double lim = 0.16;
			anchor[0] = f >= 4 ? l.x : Math.max(cx - lim, Math.min(cx + lim, l.x));
			anchor[1] = f < 2 ? l.y : Math.max(cy - lim, Math.min(cy + lim, l.y));
			anchor[2] = (f == 2 || f == 3) ? l.z : Math.max(cz - lim, Math.min(cz + lim, l.z));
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
			if (cur == null || cur.key != key[0]) {
				clear(now);
				cur = new Ring();
				cur.key = key[0];
				cur.block = key[1];
				cur.face = face[0];
				cur.ax = anc[0];
				cur.ay = anc[1];
				cur.az = anc[2];
				cur.t0 = now;
			}
			double dx = aim[0] - cur.ax, dy = aim[1] - cur.ay, dz = aim[2] - cur.az;
			if (dx * dx + dy * dy + dz * dz <= AIM_TOL * AIM_TOL) {
				onRingBlock = cur.block;
				onRingAt = now;
			}
		} else {
			clear(now);
		}
		float pulse = pulseK(now);
		if (cur != null) {
			drawRing(g, cur.face, cur.ax, cur.ay, cur.az, (now - cur.t0) / 1000f, 1f, pulse);
		}
		for (Iterator<Ring> it = FADING.iterator(); it.hasNext();) {
			Ring r = it.next();
			float f = 1f - (now - r.fadeAt) / 200f;
			if (f <= 0f) {
				it.remove();
				continue;
			}
			drawRing(g, r.face, r.ax, r.ay, r.az, (r.fadeAt - r.t0) / 1000f + (now - r.fadeAt) / 1000f, f * f, 0f);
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

	private static void arc(Gfx g, float a0, float a1, float rIn, float rOut, float glow, int cMid, int cEdge, int cGlow) {
		int steps = Math.max(2, Math.round((a1 - a0) / 0.12f));
		for (int k = 0; k < steps; k++) {
			float ta = a0 + (a1 - a0) * k / steps, tb = a0 + (a1 - a0) * (k + 1) / steps;
			float ca = (float) Math.cos(ta), sa = (float) Math.sin(ta), cb = (float) Math.cos(tb), sb = (float) Math.sin(tb);
			// мягкое свечение с обеих сторон и яркое ядро
			g.quad(Gfx.p((rIn - glow) * ca, 0f, (rIn - glow) * sa), Gfx.p(rIn * ca, 0f, rIn * sa), Gfx.p(rIn * cb, 0f, rIn * sb),
					Gfx.p((rIn - glow) * cb, 0f, (rIn - glow) * sb), cGlow, cEdge, cEdge, cGlow);
			g.quad(Gfx.p(rIn * ca, 0f, rIn * sa), Gfx.p(rOut * ca, 0f, rOut * sa), Gfx.p(rOut * cb, 0f, rOut * sb),
					Gfx.p(rIn * cb, 0f, rIn * sb), cEdge, cMid, cMid, cEdge);
			g.quad(Gfx.p(rOut * ca, 0f, rOut * sa), Gfx.p((rOut + glow) * ca, 0f, (rOut + glow) * sa),
					Gfx.p((rOut + glow) * cb, 0f, (rOut + glow) * sb), Gfx.p(rOut * cb, 0f, rOut * sb), cMid, cGlow, cGlow, cMid);
		}
	}

	/** Кольцо из дуг: n дуг по frac долю каждой, повёрнутое на rot. */
	private static void dashed(Gfx g, int n, float frac, float rot, float rIn, float rOut, float glow, int a, int r, int gr, int b, float coreMix) {
		int cMid = Gfx.argb(a, Math.round(r + (255 - r) * coreMix), Math.round(gr + (255 - gr) * coreMix), Math.round(b + (255 - b) * coreMix));
		int cEdge = Gfx.argb(Math.round(a * 0.75f), r, gr, b);
		int cGlow = Gfx.argb(0, r, gr, b);
		float step = Gfx.TAU / n;
		for (int i = 0; i < n; i++) {
			float a0 = rot + i * step;
			arc(g, a0, a0 + step * frac, rIn, rOut, glow, cMid, cEdge, cGlow);
		}
	}

	/**
	 * Рисует круг на грани. face — номер грани, (ax, ay, az) — центр круга в мире, t — секунды с появления,
	 * fade — общая прозрачность (угасание), pulse — вспышка удара 0..1.
	 */
	static void drawRing(Gfx g, int face, double ax, double ay, double az, float t, float fade, float pulse) {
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
		float breathe = 1f + idle * 0.028f * (float) Math.sin(t * 4.5f) + pulse * 0.20f;
		float spin = (1f - outCubic(t / 0.9f)) * 2.4f + t * 0.16f;
		float white = Math.min(1f, pulse * 0.9f);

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
		float R = 0.255f * ringS * breathe;
		g.translate(0f, 0.012f, 0f);
		// большое кольцо: сжимается к основному и растворяется
		if (outerA > 0.01f) {
			dashed(g, 14, 0.58f, -spin * 1.3f, 0.255f * outerS - 0.011f, 0.255f * outerS + 0.011f, 0.03f,
					Math.round(190 * outerA * fade), 110, 190, 255, 0.4f);
		}
		// основное кольцо: восемь дуг
		dashed(g, 8, 0.66f, spin, R - 0.024f, R + 0.024f, 0.045f, Math.round(235 * appearA * fade), 55, 150, 255, 0.35f + white * 0.65f);
		// тонкое внутреннее кольцо-подложка
		g.translate(0f, 0.002f, 0f);
		g.flatRing(R * 0.60f, R * 0.64f, 28, Gfx.argb(Math.round(70 * appearA * fade), 90, 175, 255), Gfx.argb(Math.round(70 * appearA * fade), 90, 175, 255));
		// оранжевая точка в центре с мягким свечением
		g.translate(0f, 0.002f, 0f);
		float dr = 0.062f * dotS * (1f + pulse * 0.35f);
		if (dr > 0.002f) {
			g.flatRing(0f, dr * 2.1f, 24, Gfx.argb(Math.round(120 * fade * Math.min(1f, dotS)), 255, 130, 70), Gfx.argb(0, 255, 120, 60));
			g.translate(0f, 0.002f, 0f);
			g.flatRing(0f, dr, 20, Gfx.argb(Math.round(255 * fade * Math.min(1f, dotS)), 255, Math.round(150 + 100 * white), Math.round(95 + 150 * white)),
					Gfx.argb(Math.round(255 * fade * Math.min(1f, dotS)), 255, 105, 62));
		}
		g.pop();
	}
}
