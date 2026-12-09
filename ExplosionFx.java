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
		Sounds.play(level, fire ? Sounds.EXPLOSION : Sounds.EXPLOSION_AIR, x, y, z, 8.0f, 1.0f, true);
		Sounds.play(level, Sounds.DEBRIS, x, y, z, 4.0f, 1.0f, true);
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
		core(g, age);
		debris(g, age);
		g.pop();

		g.push();
		g.world(x, groundY, z);
		streaks(g, age);
		dome(g, age);
		smokeColumn(g, age);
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

	/** Короткая оранжевая вспышка в самом начале. */
	private void core(Gfx g, long age) {
		if (age > 520) {
			return;
		}
		float t = age / 520f;
		float r = scale * (0.6f + 1.2f * (1f - (1f - t) * (1f - t)));
		float a = 1f - Gfx.smooth(t);
		g.lumpy(r, r * 0.9f, r, 0.2f, 2.2f, age * 0.004f, Gfx.argb(Math.round(190 * a), 255, 150, 50), 12, 20, false);
		float hot = 1f - Gfx.smooth(age / 160f);
		if (hot > 0.01f) {
			g.sphere(r * 0.6f, r * 0.6f, r * 0.6f, Gfx.argb(Math.round(255 * hot), 255, 240, 200), 10, 16, false);
		}
	}

	/** Тёмные лучи (следы обломков), разлетающиеся от центра почти по земле. */
	private void streaks(Gfx g, long age) {
		if (age > 900) {
			return;
		}
		float[] cam = g.camLocal();
		float grow = 1f - (1f - Gfx.clamp01(age / 380f)) * (1f - Gfx.clamp01(age / 380f));
		float fade = 1f - Gfx.smooth((age - 250f) / 650f);
		if (fade <= 0f) {
			return;
		}
		int n = Math.round(8 + 8 * Settings.particles());
		float yBase = (float) (y - groundY);
		for (int i = 0; i < n; i++) {
			Random rnd = new Random(i * 523L + 3);
			float ang = i * Gfx.TAU / n + rnd.nextFloat() * 0.3f;
			float elev = 0.05f + rnd.nextFloat() * 0.45f;
			float len = (3f + rnd.nextFloat() * 5f) * scale * grow;
			float cE = (float) Math.cos(elev), sE = (float) Math.sin(elev);
			float dx = (float) Math.cos(ang) * cE, dz = (float) Math.sin(ang) * cE;
			float in = len * 0.3f;
			g.ribbon(Gfx.p(dx * in, yBase * 0.6f + sE * in, dz * in), Gfx.p(dx * len, yBase * 0.6f + sE * len, dz * len),
					0.08f * scale * (1f - 0.5f * grow), cam, Gfx.argb(Math.round(210 * fade), 58, 44, 36));
		}
	}

	/** Приземистая бурая пыльная шапка с красноватым отсветом, который быстро гаснет. */
	private void dome(Gfx g, long age) {
		if (age > 3600) {
			return;
		}
		g.ambient = 0.62f;
		float e = 1f - (float) Math.exp(-age / 230f);
		float r = 3.0f * scale * e;
		float fade = 1f - Gfx.smooth((age - 1300f) / 2300f);
		if (r < 0.05f || fade <= 0f) {
			return;
		}
		float rise = 0.4f * scale + age * 0.0007f * scale;
		float glow = 1f - Gfx.smooth((age - 250f) / 800f);
		int base = Gfx.lerpColor(Gfx.argb(255, 86, 74, 66), Gfx.argb(255, 120, 82, 66), 0.4f);
		int redTop = Gfx.lerpColor(Gfx.argb(255, 92, 78, 70), Gfx.argb(255, 150, 62, 30), glow);
		float time = age * 0.0012f;
		g.push();
		g.translate(0f, rise, 0f);
		g.push();
		g.translate(0f, r * 0.45f, 0f);
		g.lumpy(r, r * 0.72f, r, 0.26f, 5.1f, time, Gfx.withAlpha(base, Math.round(215 * fade)), 16, 26, true);
		g.pop();
		g.push();
		g.translate(0f, r * 0.95f, 0f);
		g.lumpy(r * 0.66f, r * 0.56f, r * 0.66f, 0.28f, 8.3f, time, Gfx.withAlpha(redTop, Math.round(205 * fade)), 14, 22, true);
		g.pop();
		if (glow > 0.02f) {
			g.push();
			g.translate(0f, r * 0.4f, 0f);
			g.lumpy(r * 0.45f, r * 0.4f, r * 0.45f, 0.2f, 1.7f, time, Gfx.argb(Math.round(150 * glow), 255, 120, 30), 10, 16, false);
			g.pop();
		}
		g.pop();
	}

	/** Узкий тёмный столб дыма, наверху краснеющий-чернеющий. */
	private void smokeColumn(Gfx g, long age) {
		g.ambient = 0.55f;
		final int puffs = 10;
		for (int i = 0; i < puffs; i++) {
			long ta = age - (200L + i * 130L);
			if (ta < 0 || ta > 5200) {
				continue;
			}
			float u = i / (float) (puffs - 1);
			float h = (0.8f + u * 6.6f) * scale * (1f - (float) Math.exp(-ta / 1300f));
			float sway = Gfx.fsin(ta * 0.0009f + i * 1.3f) * 0.25f * scale * u;
			float rad = scale * (0.55f + 0.45f * u) * (0.8f + 0.3f * Gfx.smooth(ta / 1500f));
			float alpha = 0.8f * (1f - Gfx.smooth(ta / 5200f)) * Gfx.smooth(ta / 300f);
			float red = Math.max(0f, 1f - ta / 1400f) * u;
			float shade = Gfx.lerp(52f, 22f, u);
			int c = Gfx.argb(Math.round(alpha * 255f), Math.round(shade + 80f * red), Math.round(shade + 14f * red), Math.round(shade));
			g.push();
			g.translate(sway, 0.4f * scale + h, sway * 0.5f);
			g.lumpy(rad, rad * 1.05f, rad, 0.24f, i * 1.9f, ta * 0.0008f, c, 12, 18, true);
			g.pop();
		}
		long tc = age - 900;
		if (tc > 0 && tc < 5000) {
			float h = 0.6f * scale + 7.6f * scale * (1f - (float) Math.exp(-tc / 1500f));
			float rx = 1.6f * scale * Gfx.smooth(tc / 1500f) * (1f + tc / 8000f);
			float alpha = 0.85f * (1f - Gfx.smooth((tc - 3200f) / 1800f));
			if (alpha > 0.01f) {
				float red = Math.max(0f, 1f - tc / 1800f);
				g.push();
				g.translate(0f, h, 0f);
				g.lumpy(rx, rx * 0.8f, rx, 0.26f, 9.3f, tc * 0.0006f,
						Gfx.argb(Math.round(alpha * 255f), Math.round(30f + 75f * red), Math.round(24f + 18f * red), Math.round(22f + 8f * red)), 14, 22, true);
				g.pop();
			}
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
		int n = Math.round(12 + 14 * Settings.particles());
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
						Gfx.argb(Math.round(190 * glow), 255, 120, 25), false);
			}
			g.pop();
		}
	}

	private void dust(Gfx g, long age) {
		if (age > 2600) {
			return;
		}
		g.ambient = 0.7f;
		float alpha = 0.4f * (1f - Gfx.smooth(age / 2600f)) * Gfx.smooth(age / 150f);
		int nn = Math.round(7 + 5 * Settings.particles());
		for (int i = 0; i < nn; i++) {
			float ang = i * Gfx.TAU / nn + (i % 2) * 0.2f;
			float rad = scale * (0.9f + age * 0.0035f) * (0.8f + 0.4f * ((i * 53 % 10) / 10f));
			g.push();
			g.translate((float) Math.cos(ang) * rad, 0.3f * scale, (float) Math.sin(ang) * rad);
			g.lumpy(scale * 0.85f, scale * 0.38f, scale * 0.85f, 0.2f, i * 2.3f, age * 0.0006f,
					Gfx.argb(Math.round(alpha * 255f), 112, 100, 86), 8, 12, true);
			g.pop();
		}
	}

	/** Много маленьких язычков пламени по кругу вокруг воронки, как в референсе. */
	private void flames(Gfx g, long now, long age) {
		if (age < 350) {
			return;
		}
		long fa = age - 350;
		float in = Gfx.smooth(fa / 500f);
		float out = 1f - Gfx.smooth((fa - (FIRE_MS - 2800)) / 2800f);
		float f = in * out;
		if (f <= 0.01f) {
			return;
		}
		float scorch = Gfx.smooth(fa / 900f) * (1f - Gfx.smooth((fa - (FIRE_MS - 600)) / 1800f));
		g.push();
		g.translate(0f, 0.02f, 0f);
		g.flatRing(0f, 2.1f * scale, 28, Gfx.argb(Math.round(215 * scorch), 10, 8, 8), Gfx.argb(0, 12, 10, 10));
		g.pop();
		g.push();
		g.translate(0f, 0.04f, 0f);
		g.flatRing(0f, 1.7f * scale, 24, Gfx.argb(Math.round(60 * f), 255, 130, 30), Gfx.argb(0, 255, 70, 0));
		g.pop();

		float time = now * 0.008f;
		int n = Math.round(12 + 12 * Settings.particles());
		for (int i = 0; i < n; i++) {
			Random rnd = new Random(i * 911L + 5);
			float ang = rnd.nextFloat() * Gfx.TAU;
			float dist = (float) Math.sqrt(rnd.nextFloat()) * 1.7f * scale;
			float flick = 0.65f + 0.35f * Gfx.fsin(time * (1.8f + rnd.nextFloat()) + i * 2.1f);
			float h = (0.22f + rnd.nextFloat() * 0.4f) * scale * flick;
			float rb = (0.06f + rnd.nextFloat() * 0.05f) * scale;
			float lean = Gfx.fsin(time * 0.7f + i) * 0.25f;
			g.push();
			g.translate((float) Math.cos(ang) * dist, 0.03f, (float) Math.sin(ang) * dist);
			g.rotZ(lean);
			g.cylinder(rb, 0f, h, 5, Gfx.argb(Math.round(230 * f), 255, 120, 20), false, false);
			g.cylinder(rb * 0.55f, 0f, h * 0.7f, 5, Gfx.argb(Math.round(240 * f), 255, 225, 100), false, false);
			g.pop();
		}
	}
}
