package com.blackholedeath;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;

/** Круг, звезда, круг сатаны и т.п. плавно расширяются там, где игрок приземлился после прыжка. */
final class JumpFx {
	/** Сколько живёт след: чем больше кругов разрешено оставлять, тем дольше они держатся. */
	private static long lifeMs() {
		return 1700L + (Settings.jumpTrail - 1) * 450L;
	}

	private static final class Ring {
		final double x, y, z;
		final long startMs;
		final Settings.Jump shape;

		Ring(double x, double y, double z, long startMs, Settings.Jump shape) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.startMs = startMs;
			this.shape = shape;
		}
	}

	private static final List<Ring> RINGS = new ArrayList<>();
	private static final Map<Settings.Jump, List<float[]>> SHAPES = new EnumMap<>(Settings.Jump.class);
	private static boolean wasGround = true;
	private static int airTicks = 0;

	private JumpFx() { }

	static void reset() {
		RINGS.clear();
		wasGround = true;
		airTicks = 0;
	}

	static void tick(Minecraft mc, long now) {
		if (mc.player == null) {
			return;
		}
		boolean ground = mc.player.onGround();
		if (!ground) {
			airTicks++;
		} else {
			if (!wasGround && airTicks >= 2 && Settings.jump != Settings.Jump.OFF && !mc.player.isInWater()) {
				RINGS.add(new Ring(mc.player.getX(), mc.player.getY() + 0.03, mc.player.getZ(), now, Settings.jump));
			}
			airTicks = 0;
		}
		wasGround = ground;
		for (Iterator<Ring> it = RINGS.iterator(); it.hasNext();) {
			if (now - it.next().startMs > lifeMs()) {
				it.remove();
			}
		}
		while (RINGS.size() > Settings.jumpTrail) {
			RINGS.remove(0);
		}
	}

	static void render(Gfx g, long now) {
		for (Ring r : RINGS) {
			long age = now - r.startMs;
			float t = Gfx.clamp01(age / 1000f);
			float e = 1f - (1f - t) * (1f - t) * (1f - t);
			float R = 1.3f * Settings.jumpSize * e;
			if (R < 0.02f) {
				continue;
			}
			float alpha = Gfx.smooth(age / 180f) * (1f - Gfx.smooth((age - (lifeMs() - 650)) / 650f));
			if (alpha <= 0.01f) {
				continue;
			}
			int[] rgb = r.shape == Settings.Jump.SATAN
					? new int[] {Math.min(255, Math.round(205 * Settings.jumpBright)), Math.round(18 * Settings.jumpBright), Math.round(26 * Settings.jumpBright)}
					: Settings.color(Settings.jumpColor, now, Settings.jumpBright);
			float spin = age * 0.0006f * (r.shape == Settings.Jump.SATAN ? 0.5f : 1f);
			float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
			float hw = 0.013f + 0.006f * Math.min(1f, R);

			g.push();
			g.world(r.x, r.y, r.z);
			// мягкая подсветка земли
			g.flatRing(0f, R * 1.02f, 48, Gfx.argb(Math.round(18 * alpha), rgb[0], rgb[1], rgb[2]),
					Gfx.argb(Math.round(70 * alpha), rgb[0], rgb[1], rgb[2]));
			List<float[]> lines = shape(r.shape);
			for (float[] line : lines) {
				boolean closed = line[0] > 0.5f;
				int n = (line.length - 1) / 2;
				for (int i = 0; i < n - 1 + (closed ? 1 : 0); i++) {
					int j = (i + 1) % n;
					float x0 = line[1 + i * 2], z0 = line[2 + i * 2];
					float x1 = line[1 + j * 2], z1 = line[2 + j * 2];
					float ax = (x0 * cs - z0 * sn) * R, az = (x0 * sn + z0 * cs) * R;
					float bx = (x1 * cs - z1 * sn) * R, bz = (x1 * sn + z1 * cs) * R;
					g.groundStroke(ax, az, bx, bz, hw * 2.4f, Gfx.argb(Math.round(34 * alpha), rgb[0], rgb[1], rgb[2]));
					g.groundStroke(ax, az, bx, bz, hw, Gfx.argb(Math.round(225 * alpha), rgb[0], rgb[1], rgb[2]));
				}
			}
			g.pop();
		}
	}

	// ------------------------------------------------------------------ формы

	private static List<float[]> shape(Settings.Jump s) {
		return SHAPES.computeIfAbsent(s, JumpFx::build);
	}

	/** Линия: [closed(0/1), x0, z0, x1, z1, ...] в единичном радиусе. */
	private static float[] line(boolean closed, float... xz) {
		float[] out = new float[xz.length + 1];
		out[0] = closed ? 1f : 0f;
		System.arraycopy(xz, 0, out, 1, xz.length);
		return out;
	}

	private static float[] circle(float r, int n) {
		float[] xz = new float[n * 2];
		for (int i = 0; i < n; i++) {
			float a = Gfx.TAU * i / n;
			xz[i * 2] = (float) Math.cos(a) * r;
			xz[i * 2 + 1] = (float) Math.sin(a) * r;
		}
		return line(true, xz);
	}

	private static List<float[]> build(Settings.Jump s) {
		List<float[]> L = new ArrayList<>();
		switch (s) {
			case CIRCLE -> {
				L.add(circle(1.0f, 64));
				L.add(circle(0.7f, 56));
				L.add(circle(0.38f, 40));
				for (int i = 0; i < 12; i++) {
					float a = Gfx.TAU * i / 12f;
					L.add(line(false, (float) Math.cos(a) * 0.72f, (float) Math.sin(a) * 0.72f,
							(float) Math.cos(a) * 0.97f, (float) Math.sin(a) * 0.97f));
				}
			}
			case STAR -> {
				L.add(starPolygon(1.0f, 0.42f));
				L.add(starPolygon(0.58f, 0.24f));
				L.add(circle(0.98f, 64));
			}
			case SATAN -> buildSatan(L);
			case SNOWFLAKE -> {
				for (int i = 0; i < 6; i++) {
					float a = Gfx.TAU * i / 6f;
					float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
					L.add(line(false, ca * 0.12f, sa * 0.12f, ca, sa));
					for (float t : new float[] {0.45f, 0.72f}) {
						float bx = ca * t, bz = sa * t;
						float bl = t < 0.5f ? 0.3f : 0.2f;
						for (int sgn = -1; sgn <= 1; sgn += 2) {
							float ba = a + sgn * 0.95f;
							L.add(line(false, bx, bz, bx + (float) Math.cos(ba) * bl, bz + (float) Math.sin(ba) * bl));
						}
					}
				}
				L.add(circle(0.2f, 6));
			}
			case LOTUS -> {
				for (int i = 0; i < 8; i++) {
					L.add(petal(Gfx.TAU * i / 8f, 0.97f, 0.22f));
				}
				for (int i = 0; i < 8; i++) {
					L.add(petal(Gfx.TAU * (i + 0.5f) / 8f, 0.6f, 0.15f));
				}
				L.add(circle(0.14f, 24));
			}
			default -> { }
		}
		return L;
	}

	private static float[] starPolygon(float outer, float inner) {
		float[] xz = new float[20];
		for (int i = 0; i < 10; i++) {
			float a = (float) (-Math.PI / 2.0 + Math.PI * i / 5.0);
			float r = (i % 2 == 0) ? outer : inner;
			xz[i * 2] = (float) Math.cos(a) * r;
			xz[i * 2 + 1] = (float) Math.sin(a) * r;
		}
		return line(true, xz);
	}

	private static float[] petal(float axis, float length, float width) {
		int steps = 10;
		float[] xz = new float[(steps * 2 + 2) * 2];
		float ca = (float) Math.cos(axis), sa = (float) Math.sin(axis);
		int k = 0;
		for (int s = 0; s <= steps; s++) {
			float along = 0.12f + (length - 0.12f) * s / steps;
			float wd = width * (float) Math.pow(Math.sin(Math.PI * s / steps), 0.9);
			xz[k++] = ca * along - sa * wd;
			xz[k++] = sa * along + ca * wd;
		}
		for (int s = steps; s >= 0; s--) {
			float along = 0.12f + (length - 0.12f) * s / steps;
			float wd = width * (float) Math.pow(Math.sin(Math.PI * s / steps), 0.9);
			xz[k++] = ca * along + sa * wd;
			xz[k++] = sa * along - ca * wd;
		}
		return line(true, java.util.Arrays.copyOf(xz, k));
	}

	/** Руны и знаки в клетке от -1 до 1 (ось y направлена от центра круга наружу). */
	private static final float[][][] RUNES = {
		{{-0.5f, -1, -0.5f, 1}, {-0.5f, 0.5f, 0.5f, 1}, {-0.5f, 0, 0.5f, 0.5f}},
		{{-0.6f, 1, -0.6f, -1, 0.6f, -0.4f, 0.6f, -1}},
		{{-0.5f, -1, -0.5f, 1}, {-0.5f, 0.6f, 0.6f, 0.1f, -0.5f, -0.4f}},
		{{-0.5f, -1, -0.5f, 1, 0.6f, 0.5f}, {-0.5f, 0.2f, 0.6f, -0.3f}},
		{{-0.5f, -1, -0.5f, 1, 0.5f, 0.5f, -0.5f, 0}, {-0.5f, 0, 0.6f, -1}},
		{{0.6f, 0.7f, -0.5f, 0, 0.6f, -0.7f}},
		{{-0.6f, -1, 0.6f, 1}, {-0.6f, 1, 0.6f, -1}},
		{{-0.5f, -1, -0.5f, 1, 0.5f, 0.4f, -0.5f, -0.2f}},
		{{-0.5f, -1, -0.5f, 1}, {0.5f, -1, 0.5f, 1}, {-0.5f, 0.2f, 0.5f, -0.2f}},
		{{0, -1, 0, 1}, {-0.6f, 0.8f, 0, 0, 0.6f, 0.8f}},
		{{0.4f, 1, -0.4f, 0.3f, 0.4f, -0.3f, -0.4f, -1}},
		{{0, -1, 0, 1, -0.6f, 0.4f}, {0, 1, 0.6f, 0.4f}},
		{{-0.5f, -1, -0.5f, 1, 0.5f, 0.5f, -0.5f, 0, 0.5f, -0.5f, -0.5f, -1}},
		{{-0.7f, -0.8f, 0.7f, -0.8f, 0, 0.8f, -0.7f, -0.8f}, {0, -0.15f, 0, 0.2f}},
		{{-0.6f, 0, 0, 0.8f, 0.6f, 0, 0, -0.8f, -0.6f, 0}, {0, -0.2f, 0, 0.2f}},
		{{-0.6f, 0.9f, 0.6f, 0.9f}, {0, 0.9f, 0, -0.9f}, {-0.6f, -0.3f, 0.6f, -0.3f}},
		{{-0.55f, -0.9f, -0.55f, 0.9f}, {0.55f, -0.9f, 0.55f, 0.9f}, {-0.55f, 0.9f, 0.55f, -0.9f}},
		{{0.6f, 0.8f, -0.5f, 0.8f, -0.5f, -0.8f, 0.6f, -0.8f}, {-0.5f, 0, 0.3f, 0}}
	};

	/** Ставит руну в точку (cx, cz); up - единичный вектор "вверх" руны, размер size. */
	private static void rune(List<float[]> L, int id, float cx, float cz, float upx, float upz, float size) {
		float rx = upz, rz = -upx; // вправо от направления "вверх"
		for (float[] pl : RUNES[id % RUNES.length]) {
			float[] pts = new float[pl.length];
			for (int k = 0; k < pl.length; k += 2) {
				float u = pl[k] * size, v = pl[k + 1] * size;
				pts[k] = cx + rx * u + upx * v;
				pts[k + 1] = cz + rz * u + upz * v;
			}
			L.add(line(false, pts));
		}
	}

	private static void buildSatan(List<float[]> L) {
		// внешнее кольцо с полосой рун, как в настоящих печатях
		L.add(circle(1.0f, 96));
		L.add(circle(0.985f, 96));
		L.add(circle(0.9f, 96));
		L.add(circle(0.885f, 96));
		int count = 44;
		for (int i = 0; i < count; i++) {
			float a = Gfx.TAU * (i + 0.5f) / count;
			float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
			rune(L, (i * 5 + (i / 7)) % RUNES.length, ca * 0.943f, sa * 0.943f, ca, sa, 0.034f);
			// разделители между рунами
			float b = Gfx.TAU * i / count;
			L.add(line(false, (float) Math.cos(b) * 0.9f, (float) Math.sin(b) * 0.9f, (float) Math.cos(b) * 0.985f, (float) Math.sin(b) * 0.985f));
		}
		// пентаграмма во внутреннем круге
		L.add(circle(0.84f, 80));
		float[] v = new float[10];
		for (int i = 0; i < 5; i++) {
			float a = (float) (-Math.PI / 2.0 + Math.PI * 2.0 * i / 5.0);
			v[i * 2] = (float) Math.cos(a) * 0.84f;
			v[i * 2 + 1] = (float) Math.sin(a) * 0.84f;
		}
		int[] order = {0, 2, 4, 1, 3};
		float[] star = new float[10];
		for (int i = 0; i < 5; i++) {
			star[i * 2] = v[order[i] * 2];
			star[i * 2 + 1] = v[order[i] * 2 + 1];
		}
		L.add(line(true, star));
		L.add(circle(0.34f, 48));
		L.add(circle(0.3f, 48));
		// руны в лучах звезды и маленькие круги в её вершинах
		for (int i = 0; i < 5; i++) {
			float a = (float) (-Math.PI / 2.0 + Math.PI * 2.0 * i / 5.0);
			float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
			L.add(circle2(ca * 0.84f, sa * 0.84f, 0.05f, 16));
			rune(L, i * 3 + 1, ca * 0.58f, sa * 0.58f, ca, sa, 0.075f);
			// внутренние руны у центра между лучами
			float b = a + Gfx.TAU / 10f;
			rune(L, i * 3 + 7, (float) Math.cos(b) * 0.2f, (float) Math.sin(b) * 0.2f, (float) Math.cos(b), (float) Math.sin(b), 0.05f);
		}
	}

	private static float[] circle2(float cx, float cz, float r, int n) {
		float[] xz = new float[n * 2];
		for (int i = 0; i < n; i++) {
			float a = Gfx.TAU * i / n;
			xz[i * 2] = cx + (float) Math.cos(a) * r;
			xz[i * 2 + 1] = cz + (float) Math.sin(a) * r;
		}
		return line(true, xz);
	}
}
