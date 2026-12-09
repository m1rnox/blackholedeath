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
	static final long FIRE_MS = 12000;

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

		level.addParticle(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 0, 0, 0);
		Sounds.play(level, fire ? Sounds.EXPLOSION : Sounds.EXPLOSION_AIR, x, y, z, 12.0f, 1.0f, true);
		Sounds.play(level, Sounds.DEBRIS, x, y, z, 6.0f, 1.0f, true);
		if (fire) {
			Sounds.play(level, Sounds.FIRE_LOOP, x, groundY, z, 4.0f, 1.0f);
		}
	}

	boolean done(long now) {
		return now - startMs > (fire ? FIRE_MS + 1500 : 7000);
	}

	/** Яркость белой вспышки на экране 0..1: меньше, если игрок отвернулся. */
	float flash(Vec3 eye, Vec3 look, long now) {
		long age = now - startMs;
		if (age < 0 || age > 650) {
			return 0f;
		}
		float base = age < 70 ? age / 70f : 1f - Gfx.smooth((age - 70) / 580f);
		double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0e-3) {
			return Math.min(0.97f, base);
		}
		double dot = (look.x * dx + look.y * dy + look.z * dz) / dist;
		float view = 0.12f + 0.88f * Gfx.clamp01((float) ((dot + 0.35) / 1.35));
		float distF = Gfx.clamp01(1f - (float) (dist / 90.0));
		return Math.min(0.97f, base * view * distF * 1.2f);
	}

	void tick(ClientLevel level, long now) {
		long age = now - startMs;
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		if (age < 1100) {
			for (int i = 0; i < 18; i++) {
				double[] d = dir(rnd);
				double sp = (0.4 + rnd.nextDouble() * 1.2) * scale * 0.6;
				level.addParticle(ParticleTypes.FLAME, x, y, z, d[0] * sp, Math.abs(d[1]) * sp + 0.15, d[2] * sp);
			}
			for (int i = 0; i < 10; i++) {
				double[] d = dir(rnd);
				double sp = (0.2 + rnd.nextDouble() * 0.6) * scale * 0.6;
				level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, d[0] * sp, Math.abs(d[1]) * sp + 0.1, d[2] * sp);
			}
			for (int i = 0; i < 5; i++) {
				double[] d = dir(rnd);
				level.addParticle(ParticleTypes.LAVA, x, y, z, d[0] * 0.7, 0.5, d[2] * 0.7);
			}
		}
		if (fire && age > 400 && age < FIRE_MS - 1500) {
			for (int i = 0; i < 3; i++) {
				double ox = (rnd.nextDouble() - 0.5) * 3.4 * scale;
				double oz = (rnd.nextDouble() - 0.5) * 3.4 * scale;
				level.addParticle(ParticleTypes.FLAME, x + ox, groundY + 0.15, z + oz, 0, 0.07, 0);
			}
			if (rnd.nextInt(2) == 0) {
				double ox = (rnd.nextDouble() - 0.5) * 2.6 * scale;
				double oz = (rnd.nextDouble() - 0.5) * 2.6 * scale;
				level.addParticle(ParticleTypes.LARGE_SMOKE, x + ox, groundY + 1.0, z + oz, 0, 0.1, 0);
			}
			if (rnd.nextInt(6) == 0) {
				level.addParticle(ParticleTypes.LAVA, x, groundY + 0.5, z, (rnd.nextDouble() - 0.5) * 0.4, 0.35, (rnd.nextDouble() - 0.5) * 0.4);
			}
			if (now >= nextFireSound) {
				nextFireSound = now + 3600;
				Sounds.play(level, Sounds.FIRE_LOOP, x, groundY, z, 4.0f, 0.95f + rnd.nextFloat() * 0.1f);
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

	void render(Gfx g, long now) {
		long age = now - startMs;
		if (age < 0) {
			return;
		}
		float oldAmbient = g.ambient;

		g.push();
		g.world(x, y, z);
		fireball(g, age);
		shockDome(g, age);
		sparks(g, age);
		debris(g, age);
		g.pop();

		g.push();
		g.world(x, groundY, z);
		smokeColumn(g, age);
		if (ground) {
			groundRings(g, age);
			dust(g, age);
			groundFlash(g, age);
		}
		if (fire) {
			fire(g, now, age);
		}
		g.pop();
		g.ambient = oldAmbient;
	}

	/** Огненный шар: 3 больших слоя + бурлящие сгустки + раскалённое ядро + сажа по краю. */
	private void fireball(Gfx g, long age) {
		if (age > 2600) {
			return;
		}
		float rMax = 5.0f * scale;
		float e = 1f - (float) Math.pow(1f - Gfx.clamp01(age / 800f), 2.4);
		float r = rMax * e;
		float fade = 1f - Gfx.smooth((age - 900) / 1700f);
		if (r < 0.05f || fade <= 0f) {
			return;
		}
		float rise = r * 0.35f + age * 0.0012f * scale;
		float time = age * 0.004f;
		g.push();
		g.translate(0f, rise, 0f);
		// сажистая оболочка
		g.lumpy(r * 1.06f, r * 0.98f, r * 1.06f, 0.22f, 0.7f, time, Gfx.argb(Math.round(110 * fade), 30, 12, 6), 32, 48, false);
		g.lumpy(r, r * 0.93f, r, 0.2f, 1.3f, time, Gfx.argb(Math.round(150 * fade), 215, 45, 8), 32, 48, false);
		g.lumpy(r * 0.8f, r * 0.74f, r * 0.8f, 0.16f, 4.1f, time, Gfx.argb(Math.round(195 * fade), 255, 125, 20), 28, 44, false);
		g.lumpy(r * 0.54f, r * 0.5f, r * 0.54f, 0.12f, 7.7f, time, Gfx.argb(Math.round(235 * fade), 255, 215, 120), 24, 36, false);
		// сгустки, "выкипающие" из шара
		for (int i = 0; i < 9; i++) {
			Random rnd = new Random(i * 313L + 11);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float lat = (rnd.nextFloat() - 0.2f) * 1.1f;
			float d = r * (0.7f + 0.4f * Gfx.smooth(age / 1100f));
			float br = r * (0.28f + rnd.nextFloat() * 0.2f);
			g.push();
			g.translate((float) Math.cos(ang) * (float) Math.cos(lat) * d, (float) Math.sin(lat) * d, (float) Math.sin(ang) * (float) Math.cos(lat) * d);
			g.lumpy(br, br, br, 0.2f, i * 2.1f, time, Gfx.argb(Math.round(150 * fade), 255, 90 + (i * 17 % 70), 12), 14, 22, false);
			g.pop();
		}
		float hot = fade * (1f - Gfx.smooth(age / 600f));
		if (hot > 0.01f) {
			g.sphere(r * 0.38f, r * 0.38f, r * 0.38f, Gfx.argb(Math.round(255 * hot), 255, 255, 235), 20, 32, false);
		}
		g.pop();
	}

	/** Ударная волна: тонкий купол и яркий передний фронт. */
	private void shockDome(Gfx g, long age) {
		if (age > 900) {
			return;
		}
		float t = age / 900f;
		float e = 1f - (1f - t) * (1f - t);
		float r = scale * 17f * e;
		float a = 0.22f * (1f - t);
		g.sphere(r, r * 0.85f, r, Gfx.argb(Math.round(a * 255f), 255, 225, 190), 24, 40, false);
		g.sphere(r * 0.97f, r * 0.82f, r * 0.97f, Gfx.argb(Math.round(a * 140f), 255, 255, 255), 20, 32, false);
	}

	private void sparks(Gfx g, long age) {
		if (age > 2600) {
			return;
		}
		float[] cam = g.camLocal();
		float t = age / 1000f;
		final float gravity = 18f;
		for (int i = 0; i < 90; i++) {
			Random rnd = new Random(i * 4421L + 9);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float elev = rnd.nextFloat() * 1.3f - 0.1f;
			float sp = (10f + rnd.nextFloat() * 24f) * (float) Math.sqrt(scale);
			float vx = (float) Math.cos(ang) * (float) Math.cos(elev) * sp, vz = (float) Math.sin(ang) * (float) Math.cos(elev) * sp, vy = (float) Math.sin(elev) * sp + 4f;
			float life = 1.0f + rnd.nextFloat() * 1.5f;
			if (t > life) {
				continue;
			}
			float groundRel = (float) (groundY - y);
			float px = vx * t, pz = vz * t, py = Math.max(groundRel, vy * t - 0.5f * gravity * t * t);
			float tp = Math.max(0f, t - 0.05f);
			float qx = vx * tp, qz = vz * tp, qy = Math.max(groundRel, vy * tp - 0.5f * gravity * tp * tp);
			float a = 1f - Gfx.smooth(t / life);
			g.ribbon(Gfx.p(qx, qy, qz), Gfx.p(px, py, pz), 0.05f * scale, cam, Gfx.argb(Math.round(200 * a), 255, 150, 40));
			g.ribbon(Gfx.p(qx, qy, qz), Gfx.p(px, py, pz), 0.018f * scale, cam, Gfx.argb(Math.round(255 * a), 255, 245, 200));
		}
	}

	/** Столб дыма с грибовидной вихревой шапкой. */
	private void smokeColumn(Gfx g, long age) {
		g.ambient = 0.6f;
		final int puffs = 22;
		for (int i = 0; i < puffs; i++) {
			long delay = 150L + i * 95L;
			long ta = age - delay;
			if (ta < 0 || ta > 6500) {
				continue;
			}
			float u = i / (float) puffs;
			float h = 11.0f * scale * (1f - (float) Math.exp(-ta / 1700f)) * (0.35f + u * 0.75f);
			float swirl = ta * 0.0006f + i;
			float spread = 0.6f * scale * (1f + ta / 2500f);
			float ox = (float) Math.sin(swirl * 2.1f) * spread, oz = (float) Math.cos(swirl * 1.7f) * spread;
			float rad = Math.min(3.6f * scale, scale * (1.1f + ta / 1600f * 1.6f) * (0.8f + 0.4f * ((i * 37 % 10) / 10f)));
			float alpha = 0.6f * (1f - Gfx.smooth(ta / 6500f)) * Gfx.smooth(ta / 350f);
			float shade = Gfx.lerp(92f, 38f, u);
			// у основания дым подсвечен огнём
			float glow = Math.max(0f, 1f - ta / 1400f);
			int c = Gfx.argb(Math.round(alpha * 255f), Math.round(shade + 150f * glow), Math.round(shade + 60f * glow), Math.round(shade - 10f * glow));
			g.push();
			g.translate(ox, 1.0f * scale + h, oz);
			g.lumpy(rad, rad * 0.9f, rad, 0.22f, i * 1.7f, ta * 0.0008f, c, 16, 26, true);
			g.pop();
		}
		// шапка: рыхлый эллипсоид и тор, вращающийся наружу
		long tc = age - 900;
		if (tc > 0 && tc < 6000) {
			float h = 1.0f * scale + 11.5f * scale * (1f - (float) Math.exp(-tc / 1900f));
			float rx = 4.2f * scale * Gfx.smooth(tc / 1800f) * (1f + tc / 7000f);
			float alpha = 0.55f * (1f - Gfx.smooth((tc - 3800) / 2200f));
			if (alpha > 0.01f) {
				g.push();
				g.translate(0f, h, 0f);
				g.lumpy(rx, rx * 0.42f, rx, 0.2f, 9.3f, tc * 0.0005f, Gfx.argb(Math.round(alpha * 255f), 60, 54, 50), 22, 36, true);
				g.push();
				g.translate(0f, -rx * 0.12f, 0f);
				g.torus(rx * 0.82f, rx * 0.26f, 40, 14, Gfx.argb(Math.round(alpha * 190f), 74, 66, 60), true);
				g.pop();
				g.pop();
			}
		}
	}

	private void debris(Gfx g, long age) {
		if (age > 3600) {
			return;
		}
		g.ambient = 0.5f;
		float t = age / 1000f;
		final float gravity = 26f;
		for (int i = 0; i < 46; i++) {
			Random rnd = new Random(i * 7331L + 17);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float hs = (5f + rnd.nextFloat() * 12f) * (float) Math.sqrt(scale);
			float vy = (7f + rnd.nextFloat() * 13f) * (float) Math.sqrt(scale);
			float size = (0.1f + rnd.nextFloat() * 0.22f) * scale;
			float vx = (float) Math.cos(ang) * hs, vz = (float) Math.sin(ang) * hs;
			float yRel = (float) (groundY - y) + size;
			float disc = vy * vy + 2f * gravity * (0f - yRel);
			float tl = disc > 0 ? (vy + (float) Math.sqrt(disc)) / gravity : 0f;
			float te = Math.min(t, tl);
			float px = vx * te, pz = vz * te;
			float py = Math.max(yRel, vy * te - 0.5f * gravity * te * te);
			float shrink = 1f - Gfx.smooth((age - 2900) / 700f);
			if (shrink <= 0.01f) {
				continue;
			}
			g.push();
			g.translate(px, py, pz);
			g.rotY(ang + t * 4f * (i % 2 == 0 ? 1 : -1));
			g.rotX(t * 3f + i);
			int base = (i % 3 == 0) ? Gfx.argb(255, 95, 70, 48) : Gfx.argb(255, 48, 40, 36);
			g.box(size * 2f * shrink, size * 1.4f * shrink, size * 1.6f * shrink, base, true);
			float glow = 1f - Gfx.smooth(age / 1100f);
			if (glow > 0.02f) {
				g.box(size * 2.2f * shrink, size * 1.6f * shrink, size * 1.8f * shrink,
						Gfx.argb(Math.round(190 * glow), 255, 120, 25), false);
			}
			g.pop();
		}
	}

	private void groundRings(Gfx g, long age) {
		if (age > 1500) {
			return;
		}
		float t = age / 1500f;
		float e = 1f - (1f - t) * (1f - t) * (1f - t);
		float r = scale * (0.5f + 26f * e);
		float w = scale * (2.2f * (1f - t) + 0.3f);
		float a = 0.6f * (1f - t);
		g.push();
		g.translate(0f, 0.06f, 0f);
		g.flatRing(Math.max(0.01f, r - w), r, 96, Gfx.argb(0, 255, 240, 220), Gfx.argb(Math.round(a * 255f), 255, 232, 190));
		g.flatRing(r, r + w * 0.5f, 96, Gfx.argb(Math.round(a * 255f), 255, 232, 190), Gfx.argb(0, 200, 160, 110));
		g.pop();
		// белое конденсационное кольцо над землёй
		g.push();
		g.translate(0f, 0.5f * scale + t * 2f, 0f);
		g.torus(r, 0.22f * scale * (1f - t * 0.5f), 72, 8, Gfx.argb(Math.round(a * 140f), 235, 240, 245), false);
		g.pop();
	}

	private void groundFlash(Gfx g, long age) {
		if (age > 900) {
			return;
		}
		float a = (1f - Gfx.smooth(age / 900f)) * 0.8f;
		g.push();
		g.translate(0f, 0.04f, 0f);
		g.flatRing(0f, 9f * scale, 56, Gfx.argb(Math.round(a * 255f), 255, 240, 200), Gfx.argb(0, 255, 140, 40));
		g.pop();
	}

	private void dust(Gfx g, long age) {
		if (age > 3200) {
			return;
		}
		g.ambient = 0.7f;
		float alpha = 0.45f * (1f - Gfx.smooth(age / 3200f)) * Gfx.smooth(age / 200f);
		for (int i = 0; i < 22; i++) {
			float ang = i * Gfx.TAU / 22f + (i % 2) * 0.2f;
			float rad = scale * (1.8f + age * 0.0085f) * (0.8f + 0.4f * ((i * 53 % 10) / 10f));
			g.push();
			g.translate((float) Math.cos(ang) * rad, 0.4f * scale, (float) Math.sin(ang) * rad);
			g.lumpy(scale * 1.4f, scale * 0.55f, scale * 1.4f, 0.2f, i * 2.3f, age * 0.0006f,
					Gfx.argb(Math.round(alpha * 255f), 122, 106, 86), 10, 16, true);
			g.pop();
		}
	}

	private void fire(Gfx g, long now, long age) {
		if (age < 400) {
			return;
		}
		long fa = age - 400;
		float in = Gfx.smooth(fa / 800f);
		float out = 1f - Gfx.smooth((fa - (FIRE_MS - 3000)) / 3000f);
		float f = in * out;
		if (f <= 0.01f) {
			return;
		}
		float scorch = Gfx.smooth(fa / 1000f) * (1f - Gfx.smooth((fa - (FIRE_MS - 600)) / 1800f));
		g.push();
		g.translate(0f, 0.02f, 0f);
		g.flatRing(0f, 4.2f * scale, 48, Gfx.argb(Math.round(225 * scorch), 8, 6, 6), Gfx.argb(0, 10, 8, 8));
		g.pop();
		g.push();
		g.translate(0f, 0.05f, 0f);
		g.flatRing(0f, 5.5f * scale, 48, Gfx.argb(Math.round(90 * f), 255, 120, 20), Gfx.argb(0, 255, 60, 0));
		g.pop();

		float time = now * 0.006f;
		for (int i = 0; i < 12; i++) {
			Random rnd = new Random(i * 911L + 5);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float dist = rnd.nextFloat() * 2.4f * scale;
			float height = (1.4f + rnd.nextFloat() * 1.8f) * scale;
			float bx = (float) Math.cos(ang) * dist, bz = (float) Math.sin(ang) * dist;
			float flick = 0.85f + 0.15f * (float) Math.sin(time * 2.3f + i * 1.9f);
			for (int j = 0; j < 7; j++) {
				float u = j / 6f;
				float rad = 0.7f * scale * (1f - u * 0.88f) * (1f + 0.15f * (float) Math.sin(time * 3f + i + j));
				float sway = (float) Math.sin(time + i * 2f + u * 3f) * 0.22f * u * scale;
				float yy = u * height * 0.9f * flick + 0.2f * scale;
				int cr = Math.round(Gfx.lerp(235f, 255f, u));
				int cg = Math.round(Gfx.lerp(60f, 235f, u * u));
				int cb = Math.round(Gfx.lerp(10f, 130f, u * u));
				int alpha = Math.round((180f - 45f * u) * f * flick);
				g.push();
				g.translate(bx + sway, yy, bz + sway * 0.6f);
				g.lumpy(rad, rad * 1.3f, rad, 0.24f, i * 3f + j, time, Gfx.argb(alpha, cr, cg, cb), 12, 18, false);
				g.pop();
			}
		}
	}
}
