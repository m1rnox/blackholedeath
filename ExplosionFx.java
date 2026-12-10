package com.blackholedeath;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;

/**
 * Крупный объёмный взрыв: многослойный огненный шар из бурлящих сгустков, ударная волна и конденсационное кольцо,
 * столб дыма с вихревой "шапкой", летящие искры и обломки, пыль по земле, затем (по желанию) долгий огонь.
 */
final class ExplosionFx {
	static final long FIRE_MS = 10000;

	final double x, y, z, groundY;
	final float scale;
	final boolean fire;
	final boolean ground;
	final long startMs;
	private long nextFireSound;

	ExplosionFx(ClientLevel level, double x, double y, double z, double groundY, float scale,
			boolean fire, boolean ground, long now) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.groundY = groundY;
		this.scale = scale;
		this.fire = fire;
		this.ground = ground;
		this.startMs = now;
		this.nextFireSound = now + 3600;

		level.addParticle(ParticleTypes.EXPLOSION, x, y, z, 0, 0, 0);
		Sounds.play(level, fire ? Sounds.EXPLOSION : Sounds.EXPLOSION_AIR, x, y, z, 8.0f, 1.0f, false);
		Sounds.play(level, Sounds.DEBRIS, x, y, z, 4.0f, 1.0f, false);
		if (fire) {
			Sounds.play(level, Sounds.FIRE_LOOP, x, groundY, z, 4.0f, 1.0f);
		}
	}

	boolean done(long now) {
		return now - startMs > (fire ? FIRE_MS + 1500 : 5500);
	}

	/** Яркость белой вспышки на экране 0..1: меньше, если игрок отвернулся. */
	float flash(Vec3 eye, Vec3 look, long now) {
		long age = now - startMs;
		if (age < 0 || age > 520) {
			return 0f;
		}
		float base = age < 50 ? age / 50f : 1f - Gfx.smooth((age - 50) / 470f);
		double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0e-3) {
			return Math.min(0.97f, base);
		}
		double dot = (look.x * dx + look.y * dy + look.z * dz) / dist;
		float view = 0.12f + 0.88f * Gfx.clamp01((float) ((dot + 0.35) / 1.35));
		float distF = Gfx.clamp01(1f - (float) (dist / 55.0));
		return Math.min(0.97f, base * view * distF * 1.2f);
	}

	void tick(ClientLevel level, long now) {
		long age = now - startMs;
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		float pq = Settings.particles();
		if (age < 700) {
			int nf = Math.round(7 * pq * scale), ns = Math.round(5 * pq * scale);
			for (int i = 0; i < nf; i++) {
				double[] d = dir(rnd);
				double sp = (0.3 + rnd.nextDouble() * 0.7) * scale * 0.5;
				level.addParticle(ParticleTypes.FLAME, x, y, z, d[0] * sp, Math.abs(d[1]) * sp + 0.1, d[2] * sp);
			}
			for (int i = 0; i < ns; i++) {
				double[] d = dir(rnd);
				double sp = (0.15 + rnd.nextDouble() * 0.4) * scale * 0.5;
				level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, d[0] * sp, Math.abs(d[1]) * sp + 0.08, d[2] * sp);
			}
			if (rnd.nextFloat() < pq) {
				double[] d = dir(rnd);
				level.addParticle(ParticleTypes.LAVA, x, y, z, d[0] * 0.5, 0.4, d[2] * 0.5);
			}
		}
		if (fire && age > 400 && age < FIRE_MS - 1500) {
			if (rnd.nextFloat() < 1.6f * pq) {
				double ox = (rnd.nextDouble() - 0.5) * 2.2 * scale;
				double oz = (rnd.nextDouble() - 0.5) * 2.2 * scale;
				level.addParticle(ParticleTypes.FLAME, x + ox, groundY + 0.15, z + oz, 0, 0.06, 0);
			}
			if (rnd.nextFloat() < 0.4f * pq) {
				double ox = (rnd.nextDouble() - 0.5) * 1.8 * scale;
				double oz = (rnd.nextDouble() - 0.5) * 1.8 * scale;
				level.addParticle(ParticleTypes.LARGE_SMOKE, x + ox, groundY + 0.8, z + oz, 0, 0.08, 0);
			}
			if (now >= nextFireSound) {
				nextFireSound = now + 3600;
				Sounds.play(level, Sounds.FIRE_LOOP, x, groundY, z, 3.0f, 0.95f + rnd.nextFloat() * 0.1f);
			}
		}
	}

	private static double[] dir(ThreadLocalRandom rnd) {
		double u = rnd.nextDouble() * 2.0 - 1.0;
		double phi = rnd.nextDouble() * Math.PI * 2.0;
		double s = Math.sqrt(1.0 - u * u);
		return new double[] {s * Math.cos(phi), u, s * Math.sin(phi)};
	}

	// ------------------------------------------------------------------ рендер
	// Стиль как в референсе: почти без яркого огненного шара. Бурая пыльная шапка с красноватым отсветом,
	// тёмные лучи обломков по земле, узкий чёрный столб дыма со спиралью, россыпь тёмных кусков
	// и много маленьких язычков пламени у земли.

	void render(Gfx g, long now) {
		long age = now - startMs;
		if (age < 0) {
			return;
		}
		float oldAmbient = g.ambient;

		g.push();
		g.world(x, y, z);
		fireball(g, age);
		debris(g, age);
		g.pop();

		g.push();
		g.world(x, groundY, z);
		smokeCloud(g, age);
		swirl(g, age);
		if (ground) {
			dust(g, age);
		}
		if (fire) {
			flames(g, now, age);
		}
		g.pop();
		g.ambient = oldAmbient;
	}

	/** Детерминированный "случайный" float 0..1 из двух чисел (без выделения памяти). */
	static float rh(int i, int k) {
		int h = i * 374761393 + k * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / 16777216f;
	}

	/** Цвет высокого языка пламени по высоте u: жёлто-белый, оранжевый, красно-розовый, дымчатый. */
	static int flameColor(float u, int alpha) {
		float r, gg, b;
		if (u < 0.25f) {
			float t = u / 0.25f;
			r = 255f;
			gg = Gfx.lerp(214f, 150f, t);
			b = Gfx.lerp(110f, 40f, t);
		} else if (u < 0.6f) {
			float t = (u - 0.25f) / 0.35f;
			r = Gfx.lerp(255f, 238f, t);
			gg = Gfx.lerp(150f, 88f, t);
			b = Gfx.lerp(40f, 34f, t);
		} else {
			float t = Math.min(1f, (u - 0.6f) / 0.4f);
			r = Gfx.lerp(238f, 150f, t);
			gg = Gfx.lerp(88f, 48f, t);
			b = Gfx.lerp(34f, 46f, t);
		}
		return Gfx.argb(alpha, Math.round(r), Math.round(gg), Math.round(b));
	}

	/** Цвет пламени по "возрасту" u: белый-жёлтый, оранжевый, красный, затем сажа. */
	static int fireColor(float u, int alpha) {
		float r, gg, b;
		if (u < 0.2f) {
			float t = u / 0.2f;
			r = 255f;
			gg = Gfx.lerp(248f, 190f, t);
			b = Gfx.lerp(215f, 90f, t);
		} else if (u < 0.5f) {
			float t = (u - 0.2f) / 0.3f;
			r = 255f;
			gg = Gfx.lerp(190f, 100f, t);
			b = Gfx.lerp(90f, 20f, t);
		} else if (u < 0.8f) {
			float t = (u - 0.5f) / 0.3f;
			r = Gfx.lerp(255f, 150f, t);
			gg = Gfx.lerp(100f, 34f, t);
			b = Gfx.lerp(20f, 12f, t);
		} else {
			float t = Math.min(1f, (u - 0.8f) / 0.2f);
			r = Gfx.lerp(150f, 26f, t);
			gg = Gfx.lerp(34f, 24f, t);
			b = Gfx.lerp(12f, 22f, t);
		}
		return Gfx.argb(alpha, Math.round(r), Math.round(gg), Math.round(b));
	}

	/**
	 * Реалистичный огненный шар из сотен мягких светящихся сгустков: они разлетаются с торможением, поднимаются
	 * как горячий газ и по пути остывают от белого к жёлтому, оранжевому, красному и тёмному дыму.
	 */
	private void fireball(Gfx g, long age) {
		if (age > 2400) {
			return;
		}
		float[] cam = g.camLocal();
		float t = age / 1000f;
		// ослепительная вспышка в первые мгновения
		float fl = 1f - Gfx.smooth(age / 230f);
		if (fl > 0.01f) {
			float r0 = scale * (1.6f + 2.4f * Gfx.smooth(age / 160f));
			g.disc(Gfx.p(0f, 0f, 0f), r0, cam, Gfx.argb(Math.round(255 * fl), 255, 250, 225), Gfx.argb(0, 255, 190, 90));
			g.disc(Gfx.p(0f, 0f, 0f), r0 * 0.5f, cam, Gfx.argb(Math.round(255 * fl), 255, 255, 245), Gfx.argb(0, 255, 240, 200));
		}
		int n = Math.round(56 + 70 * Settings.particles());
		for (int i = 0; i < n; i++) {
			float life = 0.55f + rh(i, 4) * 1.15f;
			float u = t / life;
			if (u >= 1f) {
				continue;
			}
			float u1 = rh(i, 1) * 2f - 1f, phi = rh(i, 2) * Gfx.TAU;
			float s = (float) Math.sqrt(1f - u1 * u1);
			float dx = s * (float) Math.cos(phi), dy = u1 * 0.7f + 0.2f, dz = s * (float) Math.sin(phi);
			float v0 = (3.4f + rh(i, 3) * 7.0f) * scale;
			final float k = 2.7f;
			float reach = v0 / k * (1f - (float) Math.exp(-k * t));
			float rise = (0.5f + rh(i, 7) * 1.1f) * scale * t * t;
			float px = dx * reach, py = dy * reach + rise, pz = dz * reach;
			float size = scale * (0.7f + rh(i, 5) * 0.6f) * (0.6f + 1.2f * Gfx.smooth(u * 1.5f));
			float a = Math.min(1f, t / 0.05f) * (1f - Gfx.smooth((u - 0.4f) / 0.6f));
			float far = Gfx.clamp01(reach / (v0 / k));
			float uc = Gfx.clamp01(u * 0.85f + 0.32f * far);
			boolean soot = rh(i, 8) < 0.22f;
			float aa = a * (u > 0.7f ? 0.55f : 0.8f);
			float[] pos = Gfx.p(px, py, pz);
			if (soot) {
				g.disc(pos, size * 1.25f, cam, Gfx.argb(Math.round(255 * aa * 0.55f), 70, 26, 12), Gfx.argb(0, 60, 24, 12));
				continue;
			}
			g.disc(pos, size * 1.35f, cam, fireColor(uc, Math.round(255 * aa * 0.34f)), fireColor(uc, 0));
			g.disc(Gfx.p(px, py, pz), size * 0.78f, cam, fireColor(uc * 0.85f, Math.round(255 * aa * 0.8f)), fireColor(uc, 0));
			if (u < 0.35f && far < 0.7f) {
				g.disc(Gfx.p(px, py, pz), size * 0.42f, cam, fireColor(uc * 0.4f, Math.round(255 * a)), fireColor(uc * 0.4f, 0));
			}
		}
	}

	/**
	 * Клубящийся дым из сотен мягких тёмных спрайтов: в начале подсвечен огнём, затем остывает до серого,
	 * поднимается столбом и расползается шапкой.
	 */
	private void smokeCloud(Gfx g, long age) {
		if (age > 7200) {
			return;
		}
		float[] cam = g.camLocal();
		float t = age / 1000f;
		float y0 = (float) (y - groundY);
		float pq = Settings.particles();
		int n = Math.round(34 + 56 * pq);
		for (int i = 0; i < n; i++) {
			float ti = t - rh(i, 31) * 0.5f;
			if (ti < 0f) {
				continue;
			}
			float life = 3.4f + rh(i, 32) * 2.8f;
			float u = ti / life;
			if (u >= 1f) {
				continue;
			}
			float ang = rh(i, 33) * Gfx.TAU;
			float riseMax = (1.2f + rh(i, 35) * 5.6f) * scale;
			float rise = riseMax * (1f - (float) Math.exp(-ti / 1.5f));
			float mush = 0.55f + 0.9f * (riseMax / (6.8f * scale));
			float spread = (0.2f + rh(i, 34) * 0.8f) * scale * 1.7f * mush * (1f - (float) Math.exp(-2.0f * ti));
			float px = (float) Math.cos(ang) * spread + Gfx.fsin(ti * 0.9f + i) * 0.18f * scale;
			float pz = (float) Math.sin(ang) * spread;
			float py = y0 * 0.6f + rise;
			float size = scale * (0.7f + 1.7f * Gfx.smooth(u)) * (0.8f + 0.5f * rh(i, 36));
			float hot = Math.max(0f, 1f - ti / 0.9f);
			float base = Gfx.lerp(12f, 40f, Gfx.clamp01(py / (8f * scale))) + rh(i, 37) * 9f;
			int rr = Math.round(base + 150f * hot), gg = Math.round(base + 46f * hot), bb = Math.round(base + 6f * hot);
			float al = 0.84f * Gfx.smooth(ti / 0.25f) * (1f - Gfx.smooth((u - 0.55f) / 0.45f));
			g.disc(Gfx.p(px, py, pz), size, cam, Gfx.argb(Math.round(255 * al), rr, gg, bb), Gfx.argb(0, rr, gg, bb));
		}
	}

	/** Спираль чёрных кусочков вокруг столба. */
	private void swirl(Gfx g, long age) {
		if (age < 500 || age > 5200) {
			return;
		}
		g.ambient = 0.5f;
		float rise = 1f - (float) Math.exp(-(age - 500) / 1400f);
		float fade = 1f - Gfx.smooth((age - 3800f) / 1400f);
		if (fade <= 0.01f) {
			return;
		}
		int n = Math.round(6 + 8 * Settings.particles());
		for (int k = 0; k < n; k++) {
			float u = k / (float) n;
			float hgt = (0.5f + u * 6.8f) * scale * rise;
			float ang = u * 11f + age * 0.0035f;
			float rad = (0.55f + u * 0.9f) * scale * Math.min(1f, rise * 1.5f);
			float sz = 0.06f * scale * (1f + (k % 3) * 0.4f) * fade;
			g.push();
			g.translate((float) Math.cos(ang) * rad, hgt, (float) Math.sin(ang) * rad);
			g.rotY(ang + k);
			g.rotX(age * 0.004f + k);
			g.box(sz * 2f, sz * 1.4f, sz * 1.6f, Gfx.argb(255, 30, 26, 24), true);
			g.pop();
		}
	}

	private void debris(Gfx g, long age) {
		if (age > 2600) {
			return;
		}
		g.ambient = 0.5f;
		float t = age / 1000f;
		final float gravity = 26f;
		int nd = Math.round(14 + 14 * Settings.particles());
		for (int i = 0; i < nd; i++) {
			Random rnd = new Random(i * 7331L + 17);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float hs = (3f + rnd.nextFloat() * 8f) * (float) Math.sqrt(scale);
			float vy = (5f + rnd.nextFloat() * 9f) * (float) Math.sqrt(scale);
			float size = (0.07f + rnd.nextFloat() * 0.14f) * scale;
			float vx = (float) Math.cos(ang) * hs, vz = (float) Math.sin(ang) * hs;
			float yRel = (float) (groundY - y) + size;
			float disc = vy * vy + 2f * gravity * (0f - yRel);
			float tl = disc > 0 ? (vy + (float) Math.sqrt(disc)) / gravity : 0f;
			float te = Math.min(t, tl);
			float px = vx * te, pz = vz * te;
			float py = Math.max(yRel, vy * te - 0.5f * gravity * te * te);
			float shrink = 1f - Gfx.smooth((age - 2000) / 600f);
			if (shrink <= 0.01f) {
				continue;
			}
			g.push();
			g.translate(px, py, pz);
			g.rotY(ang + t * 4f * (i % 2 == 0 ? 1 : -1));
			g.rotX(t * 3f + i);
			int base = (i % 3 == 0) ? Gfx.argb(255, 78, 60, 44) : Gfx.argb(255, 36, 31, 28);
			g.box(size * 2f * shrink, size * 1.4f * shrink, size * 1.6f * shrink, base, true);
			float glow = 1f - Gfx.smooth(age / 1100f);
			if (glow > 0.02f) {
				g.box(size * 2.2f * shrink, size * 1.6f * shrink, size * 1.8f * shrink,
						Gfx.argb(Math.round(90 * glow), 255, 120, 25), false);
			}
			g.pop();
		}
	}

	/** Кольцо пыли, расходящееся по земле. */
	private void dust(Gfx g, long age) {
		if (age > 3000) {
			return;
		}
		float[] cam = g.camLocal();
		float t = age / 1000f;
		int nn = Math.round(8 + 6 * Settings.particles());
		float rad = scale * (1.0f + 3.4f * (1f - (float) Math.exp(-t * 1.6f)));
		float al = 0.38f * (1f - Gfx.smooth(t / 3.0f)) * Gfx.smooth(t / 0.12f);
		for (int i = 0; i < nn; i++) {
			float ang = i * Gfx.TAU / nn + rh(i, 41) * 0.4f;
			float r = rad * (0.8f + 0.4f * rh(i, 42));
			float sz = scale * (0.8f + 0.9f * t) * (0.8f + 0.4f * rh(i, 43));
			g.disc(Gfx.p((float) Math.cos(ang) * r, 0.35f * scale + 0.4f * scale * t, (float) Math.sin(ang) * r), sz, cam,
					Gfx.argb(Math.round(255 * al), 112, 98, 84), Gfx.argb(0, 112, 98, 84));
		}
	}

	/**
	 * Реалистичный огонь на земле: десятки языков пламени из мягких спрайтов. Каждый поднимается, колышется,
	 * сужается и остывает от жёлто-белого основания к красной вершине; над огнём клубится тёмный дым и летят искры.
	 */
	private void flames(Gfx g, long now, long age) {
		if (age < 350) {
			return;
		}
		long fa = age - 350;
		float in = Gfx.smooth(fa / 600f);
		float out = 1f - Gfx.smooth((fa - (FIRE_MS - 2800)) / 2800f);
		float f = in * out;
		if (f <= 0.01f) {
			return;
		}
		float scorch = Gfx.smooth(fa / 900f) * (1f - Gfx.smooth((fa - (FIRE_MS - 600)) / 1800f));
		g.push();
		g.translate(0f, 0.02f, 0f);
		g.flatRing(0f, 2.3f * scale, 28, Gfx.argb(Math.round(215 * scorch), 10, 8, 8), Gfx.argb(0, 12, 10, 10));
		g.pop();
		g.push();
		g.translate(0f, 0.04f, 0f);
		g.flatRing(0f, 2.0f * scale, 24, Gfx.argb(Math.round(70 * f), 255, 130, 30), Gfx.argb(0, 255, 70, 0));
		g.pop();

		float[] cam = g.camLocal();
		float T = fa / 1000f;
		float pq = Settings.particles();
		// тёмный дым над огнём
		int ms = Math.round(9 + 11 * pq);
		for (int i = 0; i < ms; i++) {
			float L = 1.8f + rh(i, 11) * 1.4f;
			float c = (T + rh(i, 12) * L) / L;
			int cyc = (int) Math.floor(c);
			float tau = c - cyc;
			int sd = i * 131 + cyc;
			float ang = rh(sd, 13) * Gfx.TAU, dist = (float) Math.sqrt(rh(sd, 14)) * 1.3f * scale;
			float px = (float) Math.cos(ang) * dist + Gfx.fsin(T * 0.8f + i) * 0.25f * scale * tau;
			float pz = (float) Math.sin(ang) * dist;
			float py = scale * (0.9f + 3.4f * tau);
			float sz = scale * (0.45f + 1.3f * tau);
			float al = f * 0.6f * Gfx.smooth(tau / 0.2f) * (1f - Gfx.smooth((tau - 0.5f) / 0.5f));
			g.disc(Gfx.p(px, py, pz), sz * 1.15f, cam, Gfx.argb(Math.round(255 * al), 20, 18, 18), Gfx.argb(0, 16, 15, 15));
		}
		// высокие тонкие языки пламени (как огонь в Minecraft): жёлто-белое основание, оранжевая середина, розовые кончики
		int nc = Math.round(5 + 5 * pq);
		for (int c = 0; c < nc; c++) {
			float ang = rh(c, 51) * Gfx.TAU, dist = (float) Math.sqrt(rh(c, 52)) * 1.5f * scale;
			float bx = (float) Math.cos(ang) * dist, bz = (float) Math.sin(ang) * dist;
			float H = (3.2f + rh(c, 53) * 2.0f) * scale * (0.85f + 0.15f * Gfx.fsin(T * 2.3f + c * 1.9f));
			float W = (0.42f + rh(c, 54) * 0.22f) * scale;
			final int S = 11;
			for (int j = 0; j < S; j++) {
				float u = j / (float) (S - 1);
				float y = u * H + 0.05f * scale;
				float sway = (Gfx.fsin(T * (2.0f + rh(c, 55)) + u * 4.5f + c) * 0.2f + Gfx.fsin(T * 4.3f + u * 9f + c * 2f) * 0.08f) * scale * u;
				float sway2 = Gfx.fsin(T * 1.7f + u * 3.5f + c * 1.3f) * 0.16f * scale * u;
				float rx = W * (float) Math.pow(1f - u, 0.65) * (0.8f + 0.2f * Gfx.fsin(T * 5f + j + c)) + 0.03f * scale;
				float ry = H / S * 1.5f;
				int a0 = Math.round(255 * f * (1f - u * u * 0.85f));
				float[] pos = Gfx.p(bx + sway, y, bz + sway2);
				int col = flameColor(u, a0);
				g.flameDisc(pos, rx * 1.7f, ry * 1.3f, cam, flameColor(u, Math.round(a0 * 0.28f)), flameColor(u, 0));
				g.flameDisc(Gfx.p(bx + sway, y, bz + sway2), rx, ry, cam, col, flameColor(u, 0));
			}
			// тонкий дым над кончиком
			float topY = H + 0.3f * scale;
			for (int k = 0; k < 3; k++) {
				float ph = (T * 0.5f + rh(c, 60 + k) + k * 0.33f) % 1f;
				float al = f * 0.55f * (1f - ph) * Gfx.smooth(ph / 0.15f);
				g.disc(Gfx.p(bx + Gfx.fsin(T + c + k) * 0.25f * scale, topY + ph * 2.2f * scale, bz), scale * (0.35f + 0.8f * ph), cam,
						Gfx.argb(Math.round(255 * al), 26, 24, 24), Gfx.argb(0, 22, 20, 20));
			}
		}
		// ровное свечение у основания
		for (int i = 0; i < Math.round(6 + 6 * pq); i++) {
			float ang = rh(i, 70) * Gfx.TAU, dist = (float) Math.sqrt(rh(i, 71)) * 1.9f * scale;
			float fl = 0.7f + 0.3f * Gfx.fsin(T * 6f + i * 2.1f);
			g.disc(Gfx.p((float) Math.cos(ang) * dist, 0.15f * scale, (float) Math.sin(ang) * dist), scale * 0.5f * fl, cam,
					Gfx.argb(Math.round(200 * f * fl), 255, 205, 110), Gfx.argb(0, 255, 120, 30));
		}
		// искры
		int ne = Math.round(6 + 8 * pq);
		for (int i = 0; i < ne; i++) {
			float L = 1.0f + rh(i, 21) * 1.2f;
			float c = (T + rh(i, 22) * L) / L;
			int cyc = (int) Math.floor(c);
			float tau = c - cyc;
			int sd = i * 71 + cyc;
			float ang = rh(sd, 23) * Gfx.TAU, dist = rh(sd, 24) * 1.4f * scale;
			float px = (float) Math.cos(ang) * dist + (rh(sd, 25) - 0.5f) * 1.2f * scale * tau;
			float pz = (float) Math.sin(ang) * dist + (rh(sd, 26) - 0.5f) * 1.2f * scale * tau;
			float py = 0.2f * scale + 3.2f * scale * tau;
			float al = f * (1f - tau);
			g.billboard(Gfx.p(px, py, pz), 0.022f * scale, cam, Gfx.argb(Math.round(255 * al), 255, 190, 80));
		}
	}
}
