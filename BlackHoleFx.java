package com.blackholedeath;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Чёрная дыра: открывается сбоку от моба, моб падает в неё по спирали. */
final class BlackHoleFx implements DeathFx.Fx {
	static final long TOTAL_MS = 4200;
	static final long APPEAR_MS = 900;
	static final long COLLAPSE_MS = 1300;
	private static final int PULL_START_TICK = 1;
	private static final int PULL_TICKS = 16;
	private static int nextId = 1;

	private static final float TAU = Gfx.TAU;

	private final Mob mob;
	private final int id;
	private final double x, y, z;
	private final float radius;
	private final long startMs, startTick;
	private final int tintR, tintG, tintB;

	private final double sx, sy, sz, tx, ty, tz, d0, qx, qz, baseScale;
	private float spin;
	private boolean finished = false;
	private boolean soundPlayed = false;
	private boolean collapsePlayed = false;

	BlackHoleFx(Minecraft mc, ClientLevel level, Mob mob, long tick, long now) {
		this.mob = mob;
		this.id = nextId++;
		this.startMs = now;
		this.startTick = tick;

		float width = mob.getBbWidth();
		float height = mob.getBbHeight();
		// большая дыра: моб целиком помещается внутрь
		this.radius = Math.max(1.6f, Math.min(5.5f, 1.0f + Math.max(width, height) * 1.1f)) * Settings.holeScale;

		// Дыра открывается СБОКУ от моба (с точки зрения игрока)
		double awayx = 0.0, awayz = 0.0, perpx, perpz;
		if (mc.player != null) {
			double dx = mob.getX() - mc.player.getX();
			double dz = mob.getZ() - mc.player.getZ();
			double len = Math.sqrt(dx * dx + dz * dz);
			if (len > 1.0e-3) {
				awayx = dx / len;
				awayz = dz / len;
			}
		}
		double sign = (mob.getId() % 2 == 0) ? 1.0 : -1.0;
		if (awayx == 0.0 && awayz == 0.0) {
			double a = mob.getId() * 2.399963;
			perpx = Math.cos(a);
			perpz = Math.sin(a);
		} else {
			perpx = -awayz * sign;
			perpz = awayx * sign;
		}
		double dirx = perpx * 0.9 + awayx * 0.4;
		double dirz = perpz * 0.9 + awayz * 0.4;
		double dl = Math.sqrt(dirx * dirx + dirz * dirz);
		dirx /= dl;
		dirz /= dl;

		double offset = radius * 1.6 + width * 0.5;
		this.x = mob.getX() + dirx * offset;
		this.y = mob.getY() + height * 0.5 + radius * 0.2;
		this.z = mob.getZ() + dirz * offset;

		// дыра строго чёрно-белая
		this.tintR = 255;
		this.tintG = 255;
		this.tintB = 255;

		this.sx = mob.getX();
		this.sy = mob.getY();
		this.sz = mob.getZ();
		this.tx = x;
		this.ty = y - height * 0.5;
		this.tz = z;
		double ddx = tx - sx, ddy = ty - sy, ddz = tz - sz;
		this.d0 = Math.max(0.1, Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz));
		double hl = Math.sqrt(ddx * ddx + ddz * ddz);
		if (hl < 1.0e-4) {
			this.qx = 1.0;
			this.qz = 0.0;
		} else {
			this.qx = -ddz / hl;
			this.qz = ddx / hl;
		}
		AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
		this.baseScale = scale != null ? scale.getBaseValue() : 1.0;

		Sounds.play(level, Sounds.HOLE_OPEN, x, y, z, 5.0f, 1.0f);
		Sounds.play(level, Sounds.HOLE_HUM, x, y, z, 4.0f, 1.0f);
	}

	private float size(long now) {
		long age = now - startMs;
		if (age < 0 || age > TOTAL_MS) {
			return 0f;
		}
		float a = Gfx.smooth(age / (float) APPEAR_MS);
		float c = Gfx.smooth((age - (TOTAL_MS - COLLAPSE_MS)) / (float) COLLAPSE_MS);
		return a * (1f - c);
	}

	@Override
	public boolean done(long now) {
		return now - startMs > TOTAL_MS;
	}

	@Override
	public float darkness(double px, double py, double pz, long now) {
		float size = size(now);
		if (size <= 0f) {
			return 0f;
		}
		double dx = px - x, dy = py - y, dz = pz - z;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double reach = radius * 3.0 + 12.0;
		float f = 1f - Gfx.clamp01((float) ((dist - radius * 0.5) / reach));
		f = f * f * (3f - 2f * f);
		return f * size * Settings.darkness;
	}

	// ------------------------------------------------------------------ логика

	@Override
	public void tick(ClientLevel level, long tick, long now) {
		if (!finished && !mob.isRemoved()) {
			updatePull(level, tick);
		}
		float size = size(now);
		if (size < 0.2f) {
			return;
		}
		spawnParticles(level, size);
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		if (rnd.nextInt(8) == 0) {
			Sounds.play(level, rnd.nextBoolean() ? Sounds.HOLE_ZAP : Sounds.HOLE_ZAP2, x + (rnd.nextDouble() - 0.5) * radius,
					y + (rnd.nextDouble() - 0.5) * radius, z + (rnd.nextDouble() - 0.5) * radius,
					2.2f * size, 0.8f + rnd.nextFloat() * 0.5f);
		}
		long age = now - startMs;
		if (!collapsePlayed && age > TOTAL_MS - COLLAPSE_MS) {
			collapsePlayed = true;
			Sounds.play(level, Sounds.HOLE_COLLAPSE, x, y, z, 5.0f, 1.0f);
		}
	}

	private void updatePull(ClientLevel level, long tick) {
		int k = (int) (tick - startTick);
		double t = Gfx.clamp01((float) ((k - PULL_START_TICK) / (double) PULL_TICKS));
		double e = 0.35 * Gfx.smooth((float) t) + 0.65 * t * t;

		double px = sx + (tx - sx) * e;
		double py = sy + (ty - sy) * e;
		double pz = sz + (tz - sz) * e;
		double arc = Math.sin(Math.PI * e);
		py += arc * 0.35 * radius;
		double amp = arc * (0.25 * radius + 0.15);
		double ang = e * Math.PI * 4.0;
		px += qx * amp * Math.cos(ang);
		pz += qz * amp * Math.cos(ang);
		py += amp * Math.sin(ang) * 0.6;
		mob.setPos(px, py, pz);

		spin += (float) (10.0 + 60.0 * e);
		mob.setYRot(spin);
		mob.setYBodyRot(spin);
		mob.setYHeadRot(spin);

		double remaining = (1.0 - e) * d0;
		double s = Gfx.clamp01((float) ((remaining - 0.15 * radius) / (0.9 * radius)));
		AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(Math.max(0.0625, baseScale * (0.12 + 0.88 * s)));
		}
		if (s < 0.6) {
			MobGear.strip(mob);
		}

		if (!soundPlayed && e > 0.55) {
			soundPlayed = true;
			Sounds.play(level, Sounds.HOLE_SWALLOW, x, y, z, 4.0f, 1.0f);
		}
		if (k >= PULL_START_TICK + PULL_TICKS + 2) {
			finished = true;
		}
	}

	private void spawnParticles(ClientLevel level, float size) {
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		float r = radius * size;
		for (int i = 0; i < 4; i++) {
			double[] d = unit(rnd);
			double dist = r * (1.05 + rnd.nextDouble() * 0.6);
			level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + d[0] * dist, y + d[1] * dist, z + d[2] * dist,
					d[0] * 0.2, d[1] * 0.2, d[2] * 0.2);
		}
		for (int i = 0; i < 3; i++) {
			double[] d = unit(rnd);
			double dist = r * (2.0 + rnd.nextDouble() * 1.8);
			level.addParticle(ParticleTypes.END_ROD, x + d[0] * dist, y + d[1] * dist, z + d[2] * dist,
					-d[0] * 0.2 - d[2] * 0.07, -d[1] * 0.2, -d[2] * 0.2 + d[0] * 0.07);
		}
		for (int i = 0; i < 3; i++) {
			double[] d = unit(rnd);
			double dist = r * (1.6 + rnd.nextDouble() * 2.0);
			level.addParticle(ParticleTypes.REVERSE_PORTAL, x + d[0] * dist, y + d[1] * dist * 0.5, z + d[2] * dist,
					-d[0] * 0.25, -d[1] * 0.12, -d[2] * 0.25);
		}
		double[] d = unit(rnd);
		double dist = r * (1.3 + rnd.nextDouble() * 0.8);
		level.addParticle(ParticleTypes.SQUID_INK, x + d[0] * dist, y + d[1] * dist, z + d[2] * dist,
				-d[0] * 0.1, -d[1] * 0.1, -d[2] * 0.1);
	}

	private static double[] unit(ThreadLocalRandom rnd) {
		double u = rnd.nextDouble() * 2.0 - 1.0;
		double phi = rnd.nextDouble() * Math.PI * 2.0;
		double s = Math.sqrt(1.0 - u * u);
		return new double[] {s * Math.cos(phi), u, s * Math.sin(phi)};
	}

	// ------------------------------------------------------------------ рендер

	@Override
	public void render(Gfx g, long now) {
		long age = now - startMs;
		float size = size(now);

		g.push();
		g.world(x, y, z);
		shockwaves(g, age);

		if (size > 0.002f) {
			float r = radius * size;

			// 1. Абсолютно чёрный горизонт событий и очень тёмные оболочки
			g.sphere(r, r, r, 0xFF000000, 20, 36, false);
			g.sphere(r * 1.04f, r * 1.04f, r * 1.04f, Gfx.argb(Math.round(110 * size), 4, 4, 4), 12, 22, false);
			g.sphere(r * 1.10f, r * 1.10f, r * 1.10f, Gfx.argb(Math.round(50 * size), 22, 22, 22), 12, 22, false);

			// 2. Диск, кольцо, рукава, джеты, обломки (в наклонённой системе)
			float tilt = 0.5f + 0.15f * (float) Math.sin(now * 0.0007 + id);
			float yaw = id * 1.7f;
			g.push();
			g.rotY(yaw);
			g.rotX(tilt);
			float spinT = now * 0.0025f;
			g.torus(r * 1.16f, r * 0.035f, 96, 10, Gfx.argb(Math.round(215 * size), 255, 255, 255), false);
			g.torus(r * 1.18f, r * 0.12f, 96, 10, Gfx.argb(Math.round(55 * size), 190, 190, 190), false);
			drawDisc(g, r, size, spinT);
			drawArms(g, r, size, spinT);
			drawJets(g, r, size, now);
			drawDebris(g, r, size, now);
			g.pop();

			// 3. Объёмные молнии
			drawBolts(g, r, size, now);

			// 4. Вспышка при схлопывании
			long cStart = TOTAL_MS - COLLAPSE_MS;
			if (age > cStart && age <= TOTAL_MS) {
				float c = (age - cStart) / (float) COLLAPSE_MS;
				float alpha = 0.5f * (float) Math.sin(Math.PI * c);
				g.sphere(r * 1.1f + 0.1f, r * 1.1f + 0.1f, r * 1.1f + 0.1f,
						Gfx.argb(Math.round(alpha * 255f), 255, 255, 255), 10, 18, false);
			}
		}
		g.pop();
	}

	private void shockwaves(Gfx g, long age) {
		if (age >= 0 && age < 900) {
			float t = age / 900f;
			float rad = radius * (0.5f + 4.0f * t);
			float width = radius * 0.35f * (1f - t) + 0.05f;
			float alpha = 0.5f * (float) Math.pow(1f - t, 1.5);
			g.flatRing(rad - width * 0.5f, rad + width * 0.5f, 64,
					Gfx.argb(Math.round(alpha * 255f), 255, 255, 255), Gfx.argb(0, 200, 200, 200));
		}
		long cStart = TOTAL_MS - COLLAPSE_MS;
		if (age > cStart && age <= TOTAL_MS) {
			float c = (age - cStart) / (float) COLLAPSE_MS;
			float rad = radius * (4.5f * (1f - c) + 0.3f);
			float width = radius * 0.3f * c + 0.05f;
			float alpha = 0.55f * (float) Math.sin(Math.PI * c);
			g.flatRing(rad - width * 0.5f, rad + width * 0.5f, 64,
					Gfx.argb(0, tintR, tintG, tintB), Gfx.argb(Math.round(alpha * 255f), tintR, tintG, tintB));
		}
	}

	private float[] discC = new float[0];
	private int[] discK = new int[0];

	private void drawDisc(Gfx g, float r, float size, float spin) {
		final int segments = Gfx.q(72);
		final int rings = 14;
		float inner = r * 1.3f;
		float outer = r * 3.4f;
		float[][] t2 = Gfx.cs(segments);
		float[] cc = t2[0], ss = t2[1];
		int w = segments + 1;
		if (discK.length < (rings + 1) * w) {
			discK = new int[(rings + 1) * w];
		}
		for (int layer = -1; layer <= 1; layer++) {
			float yOff = layer * r * 0.07f;
			float la = layer == 0 ? 1f : 0.4f;
			// цвета считаем один раз на вершину сетки
			for (int ring = 0; ring <= rings; ring++) {
				float f = ring / (float) rings;
				for (int s = 0; s <= segments; s++) {
					discK[ring * w + s] = discColor(f, TAU * s / segments, spin, size * la);
				}
			}
			for (int ring = 0; ring < rings; ring++) {
				float f0 = ring / (float) rings, f1 = (ring + 1) / (float) rings;
				float r0 = inner + (outer - inner) * f0, r1 = inner + (outer - inner) * f1;
				for (int s = 0; s < segments; s++) {
					g.quad(Gfx.p(r0 * cc[s], yOff, r0 * ss[s]), Gfx.p(r1 * cc[s], yOff, r1 * ss[s]),
							Gfx.p(r1 * cc[s + 1], yOff, r1 * ss[s + 1]), Gfx.p(r0 * cc[s + 1], yOff, r0 * ss[s + 1]),
							discK[ring * w + s], discK[(ring + 1) * w + s], discK[(ring + 1) * w + s + 1], discK[ring * w + s + 1]);
				}
			}
		}
	}

	/** Чёрно-белый диск: яркий белый внутренний край, затухающий в серый и чёрный. */
	private int discColor(float f, float angle, float spin, float size) {
		float lum = f < 0.35f ? Gfx.lerp(255f, 150f, f / 0.35f) : Gfx.lerp(150f, 12f, (f - 0.35f) / 0.65f);
		float swirl = 0.55f + 0.45f * Gfx.fsin(angle * 3f - spin);
		float turb = 0.7f + 0.3f * Gfx.fsin(angle * 7f + spin * 1.7f + f * 9f);
		float alpha = size * 0.8f * (float) Math.pow(1f - f, 1.3) * swirl * turb;
		int l = Math.round(lum);
		return Gfx.argb(Math.round(alpha * 255f), l, l, l);
	}

	private void drawArms(Gfx g, float r, float size, float spin) {
		final int arms = 3;
		final int steps = Math.max(10, Gfx.q(24));
		float inner = r * 1.3f;
		float outer = r * 3.6f;
		for (int arm = 0; arm < arms; arm++) {
			float base = arm * TAU / arms + spin * 0.5f;
			for (int i = 0; i < steps; i++) {
				float f0 = i / (float) steps, f1 = (i + 1) / (float) steps;
				float rad0 = inner + (outer - inner) * f0, rad1 = inner + (outer - inner) * f1;
				float th0 = base + f0 * 2.8f, th1 = base + f1 * 2.8f;
				float w0 = r * 0.08f * (1f - f0 * 0.6f), w1 = r * 0.08f * (1f - f1 * 0.6f);
				float yy = r * 0.02f;
				int c0 = armColor(f0, size), c1 = armColor(f1, size);
				g.quad(pt(rad0 - w0, th0, yy), pt(rad0 + w0, th0, yy), pt(rad1 + w1, th1, yy), pt(rad1 - w1, th1, yy),
						c0, c0, c1, c1);
			}
		}
	}

	private static float[] pt(float rad, float ang, float y) {
		return Gfx.p(rad * (float) Math.cos(ang), y, rad * (float) Math.sin(ang));
	}

	private int armColor(float f, float size) {
		int l = Math.round(Gfx.lerp(255f, 120f, f));
		float alpha = size * 0.55f * (1f - f);
		return Gfx.argb(Math.round(alpha * 255f), l, l, l);
	}

	private void drawJets(Gfx g, float r, float size, long now) {
		final int sides = Gfx.q(12);
		final int steps = 10;
		float length = r * 4.5f;
		float flicker = 0.75f + 0.25f * (float) Math.sin(now * 0.02 + id);
		for (int sign = -1; sign <= 1; sign += 2) {
			for (int i = 0; i < steps; i++) {
				float u0 = i / (float) steps, u1 = (i + 1) / (float) steps;
				float y0 = sign * (r * 0.9f + length * u0), y1 = sign * (r * 0.9f + length * u1);
				float rad0 = Gfx.lerp(r * 0.28f, r * 0.03f, u0), rad1 = Gfx.lerp(r * 0.28f, r * 0.03f, u1);
				int c0 = jetColor(u0, size, flicker), c1 = jetColor(u1, size, flicker);
				for (int s = 0; s < sides; s++) {
					float a0 = TAU * s / sides, a1 = TAU * (s + 1) / sides;
					g.quad(Gfx.p(rad0 * (float) Math.cos(a0), y0, rad0 * (float) Math.sin(a0)),
							Gfx.p(rad0 * (float) Math.cos(a1), y0, rad0 * (float) Math.sin(a1)),
							Gfx.p(rad1 * (float) Math.cos(a1), y1, rad1 * (float) Math.sin(a1)),
							Gfx.p(rad1 * (float) Math.cos(a0), y1, rad1 * (float) Math.sin(a0)),
							c0, c0, c1, c1);
				}
			}
		}
	}

	private int jetColor(float u, float size, float flicker) {
		float rr = Gfx.lerp(tintR, 255f, 0.5f * u + 0.2f);
		float gg = Gfx.lerp(tintG, 255f, 0.5f * u + 0.2f);
		float bb = Gfx.lerp(tintB, 255f, 0.5f * u + 0.2f);
		float alpha = 0.3f * size * (1f - u) * flicker;
		return Gfx.argb(Math.round(alpha * 255f), Math.round(rr), Math.round(gg), Math.round(bb));
	}

	private void drawDebris(Gfx g, float r, float size, long now) {
		float[] cam = g.camLocal();
		float inner = r * 1.3f, outer = r * 3.4f;
		for (int n = 0; n < 24; n++) {
			Random rnd = new Random(id * 31L + n * 977L);
			float rho = inner + rnd.nextFloat() * (outer - inner);
			float omega = 2.4f / (float) Math.pow(rho / r, 1.5);
			float angle = rnd.nextFloat() * TAU + omega * now * 0.0004f;
			float y = (rnd.nextFloat() - 0.5f) * r * 0.25f;
			float[] pos = Gfx.p(rho * (float) Math.cos(angle), y, rho * (float) Math.sin(angle));
			int color = (n % 3 == 0)
					? Gfx.argb(Math.round(230 * size), tintR, tintG, tintB)
					: Gfx.argb(Math.round(230 * size), 255, 255, 255);
			int clear = color & 0x00FFFFFF;
			g.disc(pos, (r * 0.035f + 0.012f) * 1.9f, cam, color, clear);
		}
	}

	/** Плавная кривая (Catmull-Rom) через точки молнии: излом остаётся «электрическим», но без острых углов. */
	private static float[][] smooth(float[][] pts, int sub) {
		int n = pts.length;
		float[][] o = new float[(n - 1) * sub + 1][3];
		int k = 0;
		for (int i = 0; i < n - 1; i++) {
			float[] p0 = pts[Math.max(0, i - 1)], p1 = pts[i], p2 = pts[i + 1], p3 = pts[Math.min(n - 1, i + 2)];
			for (int j = 0; j < sub; j++) {
				float t = j / (float) sub, t2 = t * t, t3 = t2 * t;
				for (int c = 0; c < 3; c++) {
					o[k][c] = 0.5f * ((2f * p1[c]) + (-p0[c] + p2[c]) * t + (2f * p0[c] - 5f * p1[c] + 4f * p2[c] - p3[c]) * t2
							+ (-p0[c] + 3f * p1[c] - 3f * p2[c] + p3[c]) * t3);
				}
				k++;
			}
		}
		o[k][0] = pts[n - 1][0];
		o[k][1] = pts[n - 1][1];
		o[k][2] = pts[n - 1][2];
		return o;
	}

	private void drawBolts(Gfx g, float r, float size, long now) {
		int count = Math.round(Settings.bolts * size);
		if (count <= 0) {
			return;
		}
		long frame = now / 70L;
		final int segments = 8;
		for (int i = 0; i < count; i++) {
			long f = (i % 2 == 0) ? frame : frame / 2;
			Random rnd = new Random(id * 7919L + f * 104729L + i * 1299709L);
			float u = rnd.nextFloat() * 2f - 1f;
			float phi = rnd.nextFloat() * TAU;
			float sq = (float) Math.sqrt(1f - u * u);
			float dx = sq * (float) Math.cos(phi), dy = u, dz = sq * (float) Math.sin(phi);

			// два перпендикуляра для "рваности"
			float ux = Math.abs(dy) < 0.9f ? 0f : 1f, uy = Math.abs(dy) < 0.9f ? 1f : 0f;
			float p1x = dy * 0f - dz * uy, p1y = dz * ux - dx * 0f, p1z = dx * uy - dy * ux;
			float pl = (float) Math.sqrt(p1x * p1x + p1y * p1y + p1z * p1z);
			p1x /= pl;
			p1y /= pl;
			p1z /= pl;
			float p2x = dy * p1z - dz * p1y, p2y = dz * p1x - dx * p1z, p2z = dx * p1y - dy * p1x;

			float len = r * (1.5f + rnd.nextFloat() * 3.4f);
			float start = r * 0.95f;
			float[][] pts = new float[segments + 1][];
			for (int k = 0; k <= segments; k++) {
				float dist = start + (len - start) * k / segments;
				float jitter = (k == 0) ? 0f : r * 0.22f;
				float j1 = (rnd.nextFloat() - 0.5f) * 2f * jitter;
				float j2 = (rnd.nextFloat() - 0.5f) * 2f * jitter;
				pts[k] = Gfx.p(dx * dist + p1x * j1 + p2x * j2, dy * dist + p1y * j1 + p2y * j2,
						dz * dist + p1z * j1 + p2z * j2);
			}

			float glowR = r * 0.05f + 0.012f;
			float coreR = r * 0.015f + 0.005f;
			float[] camL = g.camLocal();
			int glow = Gfx.argb(Math.round(90 * size), tintR, tintG, tintB);
			int core = Gfx.argb(Math.round(250 * size), 255, 255, 255);
			float[][] sm = smooth(pts, 3);
			int sn = sm.length - 1;
			int sides = Math.max(6, Gfx.q(7));
			{
				// мягкое свечение: одна общая лента вдоль всей молнии (без засечек на стыках)
				float[] hwA = new float[sn + 1], alA = new float[sn + 1];
				for (int k = 0; k <= sn; k++) {
					float tk = 1f - 0.6f * k / sn;
					hwA[k] = glowR * 3.0f * tk;
					alA[k] = 105f * size;
				}
				g.softRibbon(sm, sn + 1, hwA, alA, (tintR << 16) | (tintG << 8) | tintB, camL);
			}
			for (int k = 0; k < sn; k++) {
				float t0 = 1f - 0.6f * k / sn, t1 = 1f - 0.6f * (k + 1) / sn;
				g.tube(sm[k], sm[k + 1], glowR * t0, glowR * t1, sides, glow, false);
				g.tube(sm[k], sm[k + 1], coreR * t0, coreR * t1, Math.max(5, sides - 1), core, false);
			}
			if (i % 2 == 0) {
				float[] from = pts[segments / 2];
				float bl = len * 0.35f;
				float[] to = Gfx.p(from[0] + (rnd.nextFloat() - 0.5f) * 2f * bl,
						from[1] + (rnd.nextFloat() - 0.5f) * 2f * bl,
						from[2] + (rnd.nextFloat() - 0.5f) * 2f * bl);
				g.tube(from, to, glowR * 0.5f, glowR * 0.15f, 6, glow, false);
				g.tube(from, to, coreR * 0.6f, coreR * 0.2f, 5, core, false);
			}
		}
	}
}
