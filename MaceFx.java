package com.blackholedeath;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Эпичная анимация убийства булавой с одного удара: с неба падает гигантская булава, взрыв, ударные кольца, трещины в земле,
 * молнии, столб света, обломки, дождь метеоритов, огромная надпись на экране.
 */
final class MaceFx implements DeathFx.Fx {
	/** Время падения булавы до удара, мс. */
	private static final long FALL = 1150;
	private static final long LIFE = 11500;

	private static final class Pending {
		final LivingEntity e;
		final float hpBefore;
		final long tick;
		double x, y, z;

		Pending(LivingEntity e, float hpBefore, long tick) {
			this.e = e;
			this.hpBefore = hpBefore;
			this.tick = tick;
			this.x = e.getX();
			this.y = e.getY();
			this.z = e.getZ();
		}
	}

	private static final List<Pending> PENDING = new ArrayList<>();
	private static final List<MaceFx> ACTIVE = new ArrayList<>();

	// ------------------------------------------------------------------ обнаружение убийства

	static void reset() {
		PENDING.clear();
		ACTIVE.clear();
	}

	/** Вызывается, когда локальный игрок ударил сущность. */
	static void onAttack(Minecraft mc, Entity target, long tick) {
		if (!Settings.maceFx || mc.player == null || !(target instanceof LivingEntity le)) {
			return;
		}
		var stack = mc.player.getMainHandItem();
		if (stack == null || !stack.is(Items.MACE)) {
			return;
		}
		float hp = le.getHealth() + le.getAbsorptionAmount();
		// ваншот: цель была почти со всем здоровьем
		if (hp < le.getMaxHealth() * 0.9f || hp <= 0f) {
			return;
		}
		for (Pending p : PENDING) {
			if (p.e == target) {
				return;
			}
		}
		PENDING.add(new Pending(le, hp, tick));
	}

	/** Раз в тик, до обработки обычной анимации смерти. */
	static void tick(Minecraft mc, ClientLevel level, long tick, long now) {
		for (int i = PENDING.size() - 1; i >= 0; i--) {
			Pending p = PENDING.get(i);
			boolean dead = p.e.isDeadOrDying() || p.e.getHealth() <= 0f;
			if (!dead && !p.e.isRemoved()) {
				p.x = p.e.getX();
				p.y = p.e.getY();
				p.z = p.e.getZ();
			}
			if (dead || (p.e.isRemoved() && tick - p.tick <= 12)) {
				PENDING.remove(i);
				if (Settings.maceFx) {
					DeathFx.suppress(p.e.getId());
					MaceFx fx = new MaceFx(level, p.x, p.y, p.z, p.e.getBbHeight(), now);
					ACTIVE.add(fx);
					DeathFx.add(fx);
				}
			} else if (tick - p.tick > 24) {
				PENDING.remove(i);
			}
		}
	}

	// ------------------------------------------------------------------ сама анимация

	private final ClientLevel level;
	private final double x, gy, z;
	private final float victimH;
	private final long startMs;
	private boolean impact = false, thunder1 = false, thunder2 = false;
	private ExplosionFx boom;

	private MaceFx(ClientLevel level, double x, double y, double z, float victimH, long now) {
		this.level = level;
		this.x = x;
		this.gy = y + 0.02;
		this.z = z;
		this.victimH = victimH;
		this.startMs = now;
		Sounds.play(level, Sounds.MACE_CHARGE, x, y + 12, z, 5.0f, 1.0f);
	}

	@Override
	public boolean done(long now) {
		return now - startMs > LIFE;
	}

	@Override
	public void tick(ClientLevel lv, long tick, long now) {
		long age = now - startMs;
		if (!impact && age >= FALL) {
			impact = true;
			Sounds.play(lv, Sounds.MACE_IMPACT, x, gy, z, 10.0f, 1.0f);
			boom = new ExplosionFx(lv, x, gy + 0.6, z, gy, 2.1f, true, true, now);
			var rnd = java.util.concurrent.ThreadLocalRandom.current();
			float pq = Settings.particles();
			int n = Math.round(60 * pq);
			for (int i = 0; i < n; i++) {
				double a = rnd.nextDouble() * Math.PI * 2, sp = 0.3 + rnd.nextDouble() * 1.4;
				lv.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, x, gy + 0.3, z, Math.cos(a) * sp, 0.2 + rnd.nextDouble() * 0.9, Math.sin(a) * sp);
			}
		}
		if (impact && boom != null) {
			boom.tick(lv, now);
		}
		if (impact && !thunder1 && age >= FALL + 350) {
			thunder1 = true;
			Sounds.play(lv, Sounds.THUNDER, x, gy + 30, z, 9.0f, 1.0f);
		}
		if (impact && !thunder2 && age >= FALL + 1500) {
			thunder2 = true;
			Sounds.play(lv, Sounds.THUNDER, x + 8, gy + 30, z - 8, 7.0f, 0.8f);
		}
	}

	@Override
	public float darkness(double px, double py, double pz, long now) {
		long age = now - startMs;
		float d = 0.42f * Gfx.smooth(age / 700f) * (1f - Gfx.smooth((age - FALL - 200f) / 1700f));
		return Math.max(0f, d);
	}

	@Override
	public float flash(Vec3 eye, Vec3 look, long now) {
		long k = now - startMs - FALL;
		float f = 0f;
		if (k >= 0 && k < 900) {
			f = (k < 60 ? k / 60f : 1f - Gfx.smooth((k - 60) / 840f)) * 0.95f;
		}
		// вспышки молний
		long kk = now - startMs - FALL - 350;
		if (kk > 0 && kk < 1800) {
			int fr = (int) (kk / 90);
			if (ExplosionFx.rh(fr, 91) > 0.62f) {
				f = Math.max(f, 0.35f * (1f - kk / 1800f));
			}
		}
		return f;
	}

	// ------------------------------------------------------------------ рендер

	@Override
	public void render(Gfx g, long now) {
		long age = now - startMs;
		if (age < 0) {
			return;
		}
		float oldAmbient = g.ambient;
		g.ambient = 1f;
		g.push();
		g.world(x, gy, z);
		float[] cam = g.camLocal();
		if (age < FALL) {
			falling(g, cam, age);
		} else {
			float k = (age - FALL) / 1000f;
			float pq = Settings.particles();
			pillar(g, cam, k);
			shock(g, cam, k);
			cracks(g, k);
			dome(g, k);
			rocks(g, k, pq);
			lightning(g, cam, now, k);
			meteorRain(g, cam, k, pq);
			sparksRing(g, cam, k, pq);
		}
		g.pop();
		if (boom != null) {
			g.ambient = oldAmbient;
			boom.render(g, now);
		}
		g.ambient = oldAmbient;
	}

	private static final int GOLD = Gfx.argb(255, 255, 200, 80);

	private void falling(Gfx g, float[] cam, long age) {
		float u = age / (float) FALL;
		float e = u * u * (0.4f + 0.6f * u);
		float h = 60f * (1f - e);
		float tw = Gfx.smooth(u / 0.5f);
		// метка на земле: сужающееся кольцо и перекрестие
		g.push();
		g.translate(0f, 0.05f, 0f);
		float rr = 9f * (1f - 0.65f * u);
		g.flatRing(rr - 0.35f, rr, 48, Gfx.argb(Math.round(200 * tw), 255, 90, 40), Gfx.argb(Math.round(200 * tw), 255, 90, 40));
		g.flatRing(0f, rr, 48, Gfx.argb(Math.round(60 * tw), 255, 60, 20), Gfx.argb(Math.round(10 * tw), 255, 60, 20));
		for (int i = 0; i < 4; i++) {
			float a = i * Gfx.TAU / 4f + u * 2f;
			g.groundStroke((float) Math.cos(a) * rr * 0.3f, (float) Math.sin(a) * rr * 0.3f, (float) Math.cos(a) * rr * 1.15f, (float) Math.sin(a) * rr * 1.15f,
					0.1f, Gfx.argb(Math.round(220 * tw), 255, 200, 120));
		}
		g.pop();
		// огненный след за булавой
		int n = Math.round(30 * (0.5f + 0.5f * Settings.particles()));
		for (int i = 0; i < n; i++) {
			float f = i / (float) n;
			float yy = h + 3f + f * 28f;
			float wob = Gfx.fsin(age * 0.02f + i) * 0.4f * f;
			float al = (1f - f) * 0.9f;
			g.disc(Gfx.p(wob, yy, 0f), 2.4f * (1f - 0.4f * f), cam, Gfx.argb(Math.round(200 * al), 255, 150 - Math.round(80 * f), 40), Gfx.argb(0, 255, 60, 0));
		}
		// ореол и сама булава
		g.disc(Gfx.p(0f, h + 2f, 0f), 7f, cam, Gfx.argb(110, 255, 190, 90), Gfx.argb(0, 255, 120, 20));
		g.push();
		g.translate(0f, h, 0f);
		g.rotY(age * 0.004f);
		g.rotZ(0.06f * Gfx.fsin(age * 0.01f));
		mace(g, 3.4f);
		g.pop();
	}

	/** Гигантская булава: головой вниз, начало координат в нижней точке. */
	private static void mace(Gfx g, float s) {
		g.push();
		g.scale(s, s, s);
		// рукоять
		g.push();
		g.translate(0f, 1.75f, 0f);
		g.box(0.17f, 2.6f, 0.17f, Gfx.argb(255, 120, 78, 44), true);
		for (int i = 0; i < 4; i++) {
			g.push();
			g.translate(0f, -0.9f + i * 0.55f, 0f);
			g.box(0.23f, 0.07f, 0.23f, Gfx.argb(255, 60, 40, 28), true);
			g.pop();
		}
		g.pop();
		// навершие рукояти
		g.push();
		g.translate(0f, 3.1f, 0f);
		g.sphere(0.17f, 0.17f, 0.17f, Gfx.argb(255, 230, 190, 70), 3, 8, true);
		g.pop();
		// голова: железный шар с шипами
		g.push();
		g.translate(0f, 0.5f, 0f);
		g.sphere(0.55f, 0.55f, 0.55f, Gfx.argb(255, 78, 80, 92), 6, 14, true);
		g.torus(0.56f, 0.05f, 24, 6, Gfx.argb(255, 235, 190, 70), true);
		for (int ring = 0; ring < 3; ring++) {
			float ya = (ring - 1) * 0.9f;
			int cnt = ring == 1 ? 12 : 8;
			for (int i = 0; i < cnt; i++) {
				g.push();
				g.rotY(i * Gfx.TAU / cnt + ring * 0.3f);
				g.rotZ(-ya);
				g.translate(0.62f, 0f, 0f);
				g.box(0.48f, 0.13f, 0.13f, Gfx.argb(255, 205, 208, 220), true);
				g.pop();
			}
		}
		g.push();
		g.translate(0f, -0.72f, 0f);
		g.box(0.13f, 0.5f, 0.13f, Gfx.argb(255, 205, 208, 220), true);
		g.pop();
		g.pop();
		g.pop();
	}

	// ------------------------------------------------------------------ после удара

	private void pillar(Gfx g, float[] cam, float k) {
		if (k > 3.2f) {
			return;
		}
		float in = Gfx.smooth(k / 0.12f), out = 1f - Gfx.smooth((k - 0.6f) / 2.6f);
		float a = in * out;
		if (a <= 0.01f) {
			return;
		}
		float rad = 2.6f * (1f - 0.35f * Gfx.smooth(k / 3f));
		g.cylinder(rad, rad * 0.6f, 90f, 24, Gfx.argb(Math.round(70 * a), 255, 210, 120), false, false);
		g.cylinder(rad * 0.45f, rad * 0.3f, 90f, 20, Gfx.argb(Math.round(150 * a), 255, 245, 215), false, false);
		g.disc(Gfx.p(0f, 1.2f, 0f), 7f * (0.8f + 0.2f * out), cam, Gfx.argb(Math.round(190 * a), 255, 235, 170), Gfx.argb(0, 255, 160, 40));
	}

	private void shock(Gfx g, float[] cam, float k) {
		for (int i = 0; i < 4; i++) {
			float kk = k - i * 0.16f;
			if (kk < 0f || kk > 2.8f) {
				continue;
			}
			float u = kk / 2.8f;
			float R = 22f * (1f - (1f - u) * (1f - u) * (1f - u));
			float a = (1f - u) * (1f - u);
			float th = 1.2f + 2.4f * (1f - u);
			g.push();
			g.translate(0f, 0.08f + i * 0.015f, 0f);
			int c0 = i % 2 == 0 ? 255 : 255;
			g.flatRing(Math.max(0f, R - th), R, 64, Gfx.argb(0, 255, 160, 50), Gfx.argb(Math.round(230 * a), 255, i % 2 == 0 ? 230 : 160, i % 2 == 0 ? 160 : 60));
			g.flatRing(R, R + th * 0.35f, 64, Gfx.argb(Math.round(240 * a), 255, 255, 235), Gfx.argb(0, 255, 255, 235));
			g.pop();
		}
		// вертикальное кольцо-ударная волна (конденсационный диск)
		if (k < 1.6f) {
			float u = k / 1.6f;
			float R = 3f + 17f * (1f - (1f - u) * (1f - u));
			g.push();
			g.translate(0f, 1.2f + 3f * u, 0f);
			g.torus(R, 0.35f * (1f - u) + 0.05f, 48, 8, Gfx.argb(Math.round(170 * (1f - u)), 255, 245, 225), false);
			g.torus(R, 1.0f * (1f - u) + 0.1f, 48, 8, Gfx.argb(Math.round(50 * (1f - u)), 255, 200, 120), false);
			g.pop();
		}
	}

	private void cracks(Gfx g, float k) {
		float grow = Gfx.smooth(k / 0.5f);
		float fade = 1f - Gfx.smooth((k - 5.5f) / 3.5f);
		if (grow <= 0f || fade <= 0.01f) {
			return;
		}
		g.push();
		g.translate(0f, 0.06f, 0f);
		int n = Math.round(14 * (0.6f + 0.4f * Settings.particles()));
		for (int c = 0; c < n; c++) {
			float a = c * Gfx.TAU / n + (ExplosionFx.rh(c, 61) - 0.5f) * 0.3f;
			float len = (7f + 9f * ExplosionFx.rh(c, 62)) * grow;
			float px = 0f, pz = 0f, ang = a;
			int segs = 9;
			float step = len / segs;
			for (int s = 0; s < segs; s++) {
				float nang = ang + (ExplosionFx.rh(c * 31 + s, 63) - 0.5f) * 0.7f;
				float nx = px + (float) Math.cos(nang) * step, nz = pz + (float) Math.sin(nang) * step;
				float w = 0.28f * (1f - s / (float) segs) + 0.04f;
				float heat = Math.max(0f, 1f - k / 4f);
				g.groundStroke(px, pz, nx, nz, w * 2.2f, Gfx.argb(Math.round(150 * fade), 12, 8, 8));
				g.groundStroke(px, pz, nx, nz, w, Gfx.argb(Math.round(255 * fade), 255, Math.round(90 + 120 * heat), Math.round(20 + 60 * heat)));
				if (s == 3 || s == 6) {
					float ba = nang + (s == 3 ? 0.7f : -0.7f);
					g.groundStroke(nx, nz, nx + (float) Math.cos(ba) * step * 2f, nz + (float) Math.sin(ba) * step * 2f, w * 0.5f,
							Gfx.argb(Math.round(230 * fade), 255, 140, 40));
				}
				px = nx;
				pz = nz;
				ang = nang;
			}
		}
		g.flatRing(0f, 3.2f * grow, 40, Gfx.argb(Math.round(230 * fade), 8, 6, 6), Gfx.argb(0, 8, 6, 6));
		g.pop();
	}

	private void dome(Gfx g, float k) {
		if (k > 1.5f) {
			return;
		}
		float u = k / 1.5f;
		float R = 2f + 13f * (1f - (1f - u) * (1f - u));
		float a = (1f - u) * (1f - u);
		g.sphere(R, R * 0.8f, R, Gfx.argb(Math.round(60 * a), 255, 215, 140), 8, 24, false);
		g.sphere(R * 0.7f, R * 0.56f, R * 0.7f, Gfx.argb(Math.round(70 * a), 255, 250, 235), 8, 20, false);
	}

	private void rocks(Gfx g, float k, float pq) {
		if (k > 4.5f) {
			return;
		}
		int n = Math.round(55 * (0.5f + 0.5f * pq));
		final float grav = 22f;
		for (int i = 0; i < n; i++) {
			float ang = ExplosionFx.rh(i, 71) * Gfx.TAU;
			float hs = 3f + 11f * ExplosionFx.rh(i, 72);
			float vy = 9f + 18f * ExplosionFx.rh(i, 73);
			float px = (float) Math.cos(ang) * hs * k, pz = (float) Math.sin(ang) * hs * k;
			float py = 0.4f + vy * k - 0.5f * grav * k * k;
			if (py < 0f) {
				py = 0f;
				if (k > 0.3f + 2f * vy / grav) {
					continue;
				}
			}
			float sz = 0.2f + 0.55f * ExplosionFx.rh(i, 74);
			float hot = Math.max(0f, 1f - k * 0.8f);
			g.push();
			g.translate(px, py, pz);
			g.rotY(k * 6f + i);
			g.rotX(k * 5f + i * 2f);
			int col = Gfx.argb(255, Math.round(70 + 170 * hot), Math.round(60 + 70 * hot), Math.round(52 + 10 * hot));
			g.box(sz, sz * 0.8f, sz * 0.9f, col, true);
			g.pop();
		}
	}

	private void lightning(Gfx g, float[] cam, long now, float k) {
		if (k < 0.15f || k > 3.2f) {
			return;
		}
		long frame = now / 70L;
		float fade = 1f - Gfx.smooth((k - 1.8f) / 1.4f);
		int bolts = Math.round(5 + 4 * Settings.particles());
		for (int b = 0; b < bolts; b++) {
			int sd = (int) (frame * 31 + b * 977);
			if (ExplosionFx.rh(sd, 81) > 0.55f) {
				continue;
			}
			float a = ExplosionFx.rh(b, 82) * Gfx.TAU;
			float d = 4f + 14f * ExplosionFx.rh(b + (int) (frame / 5), 83);
			float tx = (float) Math.cos(a) * d, tz = (float) Math.sin(a) * d;
			float[] prev = Gfx.p(tx + (ExplosionFx.rh(sd, 84) - 0.5f) * 8f, 60f, tz + (ExplosionFx.rh(sd, 85) - 0.5f) * 8f);
			float px = prev[0], py = prev[1], pz = prev[2];
			int segs = 11;
			for (int s = 1; s <= segs; s++) {
				float u = s / (float) segs;
				float j = s == segs ? 0f : 2.2f * (1f - u * 0.5f);
				float nx = px + (tx - px) / (segs - s + 1) + (ExplosionFx.rh(sd + s, 86) - 0.5f) * j;
				float nz = pz + (tz - pz) / (segs - s + 1) + (ExplosionFx.rh(sd + s, 87) - 0.5f) * j;
				float ny = py + (0.1f - py) / (segs - s + 1);
				g.ribbon(Gfx.p(px, py, pz), Gfx.p(nx, ny, nz), 0.5f, cam, Gfx.argb(Math.round(55 * fade), 150, 190, 255));
				g.ribbon(Gfx.p(px, py, pz), Gfx.p(nx, ny, nz), 0.12f, cam, Gfx.argb(Math.round(255 * fade), 235, 245, 255));
				px = nx;
				py = ny;
				pz = nz;
			}
			g.disc(Gfx.p(tx, 0.5f, tz), 2.4f, cam, Gfx.argb(Math.round(200 * fade), 210, 230, 255), Gfx.argb(0, 150, 190, 255));
		}
	}

	private void meteorRain(Gfx g, float[] cam, float k, float pq) {
		if (k < 0.5f || k > 7f) {
			return;
		}
		int n = Math.round(22 * (0.4f + 0.6f * pq));
		for (int i = 0; i < n; i++) {
			float life = 1.0f + 0.7f * ExplosionFx.rh(i, 91);
			float st = 0.5f + 4.5f * ExplosionFx.rh(i, 92);
			float t = k - st;
			if (t < 0f || t > life) {
				continue;
			}
			float u = t / life;
			float a = ExplosionFx.rh(i, 93) * Gfx.TAU, d = 6f + 20f * ExplosionFx.rh(i, 94);
			float tx = (float) Math.cos(a) * d, tz = (float) Math.sin(a) * d;
			float yy = 50f * (1f - u * u);
			float sx = tx + 14f * (1f - u), sz2 = tz;
			float[] head = Gfx.p(sx, yy, sz2);
			float[] tail = Gfx.p(sx + 3f, yy + 7f, sz2);
			g.ribbon(tail, head, 0.45f, cam, Gfx.argb(110, 255, 120, 30));
			g.ribbon(tail, head, 0.16f, cam, Gfx.argb(235, 255, 230, 160));
			g.disc(Gfx.p(sx, yy, sz2), 1.5f, cam, Gfx.argb(240, 255, 210, 120), Gfx.argb(0, 255, 90, 10));
			if (u > 0.93f) {
				float e = (u - 0.93f) / 0.07f;
				g.disc(Gfx.p(tx, 0.5f, tz), 1.5f + 3f * e, cam, Gfx.argb(Math.round(200 * (1f - e)), 255, 200, 100), Gfx.argb(0, 255, 90, 10));
			}
		}
	}

	private void sparksRing(Gfx g, float[] cam, float k, float pq) {
		if (k > 5f) {
			return;
		}
		int n = Math.round(90 * (0.4f + 0.6f * pq));
		for (int i = 0; i < n; i++) {
			float a = ExplosionFx.rh(i, 101) * Gfx.TAU;
			float sp = 6f + 14f * ExplosionFx.rh(i, 102);
			float vy = 5f + 16f * ExplosionFx.rh(i, 103);
			float t = k;
			float px = (float) Math.cos(a) * sp * t * 0.6f, pz = (float) Math.sin(a) * sp * t * 0.6f;
			float py = 0.3f + vy * t - 7f * t * t;
			if (py < 0f) {
				continue;
			}
			float al = 1f - Gfx.smooth(t / 5f);
			float[] p0 = Gfx.p(px, py, pz);
			float t0 = Math.max(0f, t - 0.08f);
			float[] p1 = Gfx.p((float) Math.cos(a) * sp * t0 * 0.6f, 0.3f + vy * t0 - 7f * t0 * t0, (float) Math.sin(a) * sp * t0 * 0.6f);
			g.ribbon(p1, p0, 0.07f, cam, Gfx.argb(Math.round(230 * al), 255, 190, 80));
		}
	}

	// ------------------------------------------------------------------ надпись на экране

	/** Буквы 5x7 для надписи (кириллица). Строки: биты слева направо. */
	private static final String[][] FONT = {
		{"В", "11110", "10001", "10001", "11110", "10001", "10001", "11110"},
		{"А", "01110", "10001", "10001", "11111", "10001", "10001", "10001"},
		{"Н", "10001", "10001", "10001", "11111", "10001", "10001", "10001"},
		{"Ш", "10101", "10101", "10101", "10101", "10101", "10101", "11111"},
		{"О", "01110", "10001", "10001", "10001", "10001", "10001", "01110"},
		{"Т", "11111", "00100", "00100", "00100", "00100", "00100", "00100"}
	};

	static void extract(GuiGraphicsExtractor g, Minecraft mc) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		for (int i = ACTIVE.size() - 1; i >= 0; i--) {
			MaceFx fx = ACTIVE.get(i);
			if (fx.done(now)) {
				ACTIVE.remove(i);
			}
		}
		for (MaceFx fx : ACTIVE) {
			fx.overlay(g, mc, now);
		}
	}

	private void overlay(GuiGraphicsExtractor g, Minecraft mc, long now) {
		long age = now - startMs;
		long k = age - FALL;
		int w = g.guiWidth(), h = g.guiHeight();
		// виньетка: золотые полосы по краям при падении булавы
		if (age < FALL + 200) {
			float u = Math.min(1f, age / (float) FALL);
			int a = Math.round(120 * u);
			int bar = Math.round(h * 0.12f * u);
			g.fill(0, 0, w, bar, Gfx.argb(a, 10, 0, 0));
			g.fill(0, h - bar, w, h, Gfx.argb(a, 10, 0, 0));
		}
		if (k < 150 || k > 3400) {
			return;
		}
		float in = Gfx.smooth((k - 150) / 260f);
		float out = 1f - Gfx.smooth((k - 2700f) / 700f);
		float a = in * out;
		if (a <= 0.01f) {
			return;
		}
		// всплеск размера и дрожание в начале
		float pop = 1f + 0.9f * (1f - Gfx.smooth((k - 150) / 420f));
		int cell = Math.max(3, Math.round(Math.min(w / 40f, h / 16f) * pop));
		int n = FONT.length, cw = 5 * cell + cell, tw = n * cw - cell;
		int shake = k < 900 ? Math.round(cell * 0.5f * (1f - k / 900f)) : 0;
		int ox = (w - tw) / 2 + (int) (ExplosionFx.rh((int) (now / 40), 111) * 2 * shake - shake);
		int oy = h / 5 - (7 * cell) / 2 + (int) (ExplosionFx.rh((int) (now / 40), 112) * 2 * shake - shake);
		int alpha = Math.round(255 * a);
		// тёмная плашка под текстом
		g.fill(0, oy - cell * 2, w, oy + 7 * cell + cell * 2, Gfx.argb(Math.round(110 * a), 10, 4, 0));
		g.fill(0, oy - cell * 2, w, oy - cell * 2 + 2, Gfx.argb(alpha, 255, 190, 70));
		g.fill(0, oy + 7 * cell + cell * 2 - 2, w, oy + 7 * cell + cell * 2, Gfx.argb(alpha, 255, 190, 70));
		for (int li = 0; li < n; li++) {
			String[] gl = FONT[li];
			for (int row = 0; row < 7; row++) {
				String bits = gl[1 + row];
				for (int col = 0; col < 5; col++) {
					if (bits.charAt(col) != '1') {
						continue;
					}
					int x0 = ox + li * cw + col * cell, y0 = oy + row * cell;
					// тень, затем огненный градиент по высоте буквы
					g.fill(x0 + cell / 3, y0 + cell / 3, x0 + cell + cell / 3, y0 + cell + cell / 3, Gfx.argb(Math.round(190 * a), 40, 0, 0));
					float f = row / 6f;
					g.fill(x0, y0, x0 + cell, y0 + cell, Gfx.argb(alpha, 255, Math.round(245 - 150 * f), Math.round(190 - 150 * f)));
				}
			}
		}
		String sub = "БУЛАВА! РАЗНЕСЛА ЦЕЛЬ С ОДНОГО УДАРА";
		g.text(mc.font, sub, (w - mc.font.width(sub)) / 2, oy + 7 * cell + cell * 3 + 2, Gfx.argb(alpha, 255, 225, 150), true);
	}
}
