package com.blackholedeath;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Шахед врезается именно в убитого моба: моб на клиенте остаётся "живым" и неуязвимым, пока бомба падает,
 * затем взрыв прямо в нём. Модель настоящая (ShahedData), падение около секунды.
 */
final class ShahedFx implements DeathFx.Fx {
	private static final int HIT_TICK = 28;
	private static final float SCALE = 3.3f;
	private static final float HALF = ShahedModel.LENGTH * SCALE * 0.5f;

	private Mob mob;
	private final ClientLevel level;
	private double tx, ty, tz;
	private final double sx, sy, sz;
	private float dx, dy, dz;
	private final float lookYaw;
	private final float startYaw;
	private final long startTick, startMs;
	private ExplosionFx boom;
	private boolean revived = false;
	private boolean reviveFailed = false;
	private int reviveAttempts = 0;
	private double footX, footY, footZ;
	private int lastEngineK = -100;
	private boolean whistled = false;
	private double lastDist = -1;
	private long lastDistMs = 0;

	ShahedFx(ClientLevel level, Mob mob, long tick, long now) {
		this.mob = mob;
		this.level = level;
		this.startTick = tick;
		this.startMs = now;
		updateTarget();
		Random rnd = new Random(mob.getId() * 31L);
		double ang = rnd.nextDouble() * Math.PI * 2.0;
		this.sx = tx + Math.cos(ang) * 9.0;
		this.sz = tz + Math.sin(ang) * 9.0;
		this.sy = ty + 34.0;
		updateDir();
		this.lookYaw = (float) Math.toDegrees(Math.atan2(-(sx - tx), (sz - tz)));
		this.startYaw = mob.getYRot();
		DeathFx.PROTECTED.add(mob.getId());
		// звук двигателя играется короткими кусками прямо в точке, где сейчас шахед (см. tick), поэтому не отстаёт от него
	}

	private void updateTarget() {
		if (!mob.isRemoved()) {
			tx = mob.getX();
			ty = mob.getY() + mob.getBbHeight() * 0.5;
			tz = mob.getZ();
			footX = mob.getX();
			footY = mob.getY();
			footZ = mob.getZ();
		}
	}

	private void updateDir() {
		double vx = tx - sx, vy = ty - sy, vz = tz - sz;
		double len = Math.max(1.0e-6, Math.sqrt(vx * vx + vy * vy + vz * vz));
		dx = (float) (vx / len);
		dy = (float) (vy / len);
		dz = (float) (vz / len);
	}

	private double progress(long now) {
		double t = Gfx.clamp01((now - startMs) / (HIT_TICK * 50f));
		return Math.pow(t, 1.25);
	}

	private double[] bombPos(long now) {
		double p = progress(now);
		return new double[] {
			sx + (tx - sx) * p - dx * HALF * p,
			sy + (ty - sy) * p - dy * HALF * p,
			sz + (tz - sz) * p - dz * HALF * p
		};
	}

	/** Верх ближайшего твёрдого блока под мобом (до 24 блоков вниз). */
	private double groundBelow() {
		double feet = mob.isRemoved() ? ty : mob.getY();
		for (double y = feet + 0.2; y > feet - 24.0; y -= 0.25) {
			BlockPos pos = BlockPos.containing(tx, y, tz);
			BlockState st = level.getBlockState(pos);
			if (!st.getCollisionShape(level, pos).isEmpty()) {
				return pos.getY() + 1.0;
			}
		}
		return feet;
	}

	@Override
	public boolean done(long now) {
		return boom != null && boom.done(now);
	}

	@Override
	public float flash(Vec3 eye, Vec3 look, long now) {
		return boom == null ? 0f : boom.flash(eye, look, now);
	}

	@Override
	public void tick(ClientLevel level, long tick, long now) {
		int k = (int) (tick - startTick);
		if (boom == null) {
			updateTarget();
			updateDir();
			if (mob.isRemoved() && !reviveFailed) {
				// сервер убрал тело (примерно через секунду после смерти): возвращаем моба в мир на клиенте;
				// если не вышло (или его убрали снова) — ставим вместо него точную копию того же вида
				boolean ok = reviveAttempts < 3 && reviveMob();
				reviveAttempts++;
				if (!ok) {
					ok = makeDecoy();
				}
				reviveFailed = !ok;
			}
			if (mob.isRemoved() && reviveFailed) {
				// вернуть не удалось: не летим вхолостую, бомба сразу попадает в то место, где стоял моб
				k = HIT_TICK;
			}
			if (!mob.isRemoved()) {
				// моб "ещё жив": не падает и не умирает, пока в него не врежется бомба
				mob.deathTime = 0;
				if (mob.isDeadOrDying()) {
					mob.setHealth(1.0f);
				}
				float diff = lookYaw - startYaw;
				diff -= 360f * (float) Math.floor((diff + 180f) / 360f);
				float yaw = startYaw + diff * Gfx.smooth((now - startMs) / 300f);
				double pp = progress(now);
				double hd = Math.hypot((sx - tx) * (1.0 - pp), (sz - tz) * (1.0 - pp)) + 0.5;
				float pitch = (float) -Math.toDegrees(Math.atan2((sy - ty) * (1.0 - pp), hd));
				mob.setYRot(yaw);
				mob.setYBodyRot(yaw);
				mob.setYHeadRot(yaw);
				mob.setXRot(Math.max(-80f, Math.min(10f, pitch)));
			}
			// тонкий дымный след за бомбой
			double[] b = bombPos(now);
			ThreadLocalRandom rnd = ThreadLocalRandom.current();
			int puffs = Math.max(1, Math.round(2 * Settings.particles()));
			for (int i = 0; i < puffs; i++) {
				level.addParticle(ParticleTypes.SMOKE, b[0] - dx * HALF + (rnd.nextDouble() - 0.5) * 0.2,
						b[1] - dy * HALF, b[2] - dz * HALF + (rnd.nextDouble() - 0.5) * 0.2, 0, 0.02, 0);
			}
			engineSound(level, b, k, now);
			if (k >= HIT_TICK) {
				DeathFx.PROTECTED.remove(mob.getId());
				boom = new ExplosionFx(level, tx, ty, tz, groundBelow(), 1.3f, true, true, now);
				if (revived && !mob.isRemoved()) {
					mob.discard();
				} else if (!mob.isRemoved()) {
					MobGear.strip(mob);
					AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
					if (scale != null) {
						scale.setBaseValue(0.0625);
					}
				}
			}
		} else {
			boom.tick(level, now);
		}
	}

	/**
	 * Звук падения: одна запись длиной 1,4 с (ровно время полёта), которая кончается в момент удара.
	 * Играется один раз сразу в точке удара без задержки на расстояние, поэтому не отстаёт от шахеда.
	 */
	private void engineSound(ClientLevel level, double[] b, int k, long now) {
		if (!whistled) {
			whistled = true;
			if (k < HIT_TICK - 8) {
				Sounds.play(level, Sounds.SHAHED_FALL, tx, ty, tz, 7.0f, 1.0f);
			}
		}
	}

	/** Запасной вариант: новая копия моба того же вида в том же месте и с той же экипировкой (только на клиенте). */
	private boolean makeDecoy() {
		try {
			Object type = mob.getType();
			java.lang.reflect.Method create = null;
			Object reason = null;
			for (java.lang.reflect.Method m : type.getClass().getMethods()) {
				if (m.getName().equals("create") && m.getParameterCount() == 2 && m.getParameterTypes()[0].isInstance(level)
						&& m.getParameterTypes()[1].isEnum()) {
					Object[] cs = m.getParameterTypes()[1].getEnumConstants();
					reason = cs[0];
					for (Object c : cs) {
						if (c.toString().equals("LOAD")) {
							reason = c;
						}
					}
					create = m;
					break;
				}
			}
			if (create == null) {
				return false;
			}
			Object o = create.invoke(type, level, reason);
			if (!(o instanceof Mob d)) {
				return false;
			}
			d.setPos(footX, footY, footZ);
			d.setYRot(mob.getYRot());
			d.setXRot(mob.getXRot());
			d.setYBodyRot(mob.getYRot());
			d.setYHeadRot(mob.getYRot());
			for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
				try {
					d.setItemSlot(slot, mob.getItemBySlot(slot));
				} catch (Throwable ignored) {
					// слот не поддерживается
				}
			}
			java.lang.reflect.Method add = null;
			for (java.lang.reflect.Method m : level.getClass().getMethods()) {
				if (m.getName().equals("addEntity") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(d.getClass())) {
					add = m;
					break;
				}
			}
			if (add == null) {
				return false;
			}
			add.invoke(level, d);
			if (d.isRemoved()) {
				return false;
			}
			DeathFx.PROTECTED.remove(mob.getId());
			mob = d;
			revived = true;
			DeathFx.PROTECTED.add(d.getId());
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Возвращает убранного сервером моба обратно на клиентский уровень (через рефлексию, чтобы не зависеть от версии игры). */
	private boolean reviveMob() {
		try {
			java.lang.reflect.Method unset = null;
			for (Class<?> c = mob.getClass(); c != null && unset == null; c = c.getSuperclass()) {
				try {
					unset = c.getDeclaredMethod("unsetRemoved");
				} catch (NoSuchMethodException ignored) {
					// ищем выше по иерархии
				}
			}
			if (unset == null) {
				return false;
			}
			unset.setAccessible(true);
			unset.invoke(mob);
			java.lang.reflect.Method add = null;
			for (java.lang.reflect.Method m : level.getClass().getMethods()) {
				if (m.getName().equals("addEntity") && m.getParameterCount() == 1
						&& m.getParameterTypes()[0].isAssignableFrom(mob.getClass())) {
					add = m;
					break;
				}
			}
			if (add == null) {
				return false;
			}
			add.invoke(level, mob);
			mob.deathTime = 0;
			mob.setHealth(1.0f);
			revived = !mob.isRemoved();
			return revived;
		} catch (Throwable t) {
			return false;
		}
	}

	@Override
	public void render(Gfx g, long now) {
		if (boom == null) {
			double[] b = bombPos(now);
			if (ShahedModel.available()) {
				float oldAmbient = g.ambient;
				g.ambient = 0.55f;
				g.push();
				g.world(b[0], b[1], b[2]);
				g.rotY((float) Math.atan2(dx, dz));
				g.rotX(-(float) Math.asin(dy));
				g.scale(SCALE, SCALE, SCALE);
				ShahedModel.draw(g);
				g.pop();
				g.ambient = oldAmbient;
			} else {
				drawBomb(g, now, b[0], b[1], b[2]);
			}
		} else {
			boom.render(g, now);
		}
	}

	/** Объёмная модель: дельта-крыло, боевая часть, двигатель с оребрением, пропеллер, надпись A146. */
	private void drawBomb(Gfx g, long now, double bx, double by, double bz) {
		float oldAmbient = g.ambient;
		g.ambient = 0.6f;
		g.push();
		g.world(bx, by, bz);
		g.rotY((float) Math.atan2(dx, dz));
		g.rotX(-(float) Math.asin(dy));
		g.scale(1.6f, 1.6f, 1.6f);

		final float L = 3.2f, W = 2.7f;
		int wTop = Gfx.argb(255, 74, 78, 82), wTop2 = Gfx.argb(255, 62, 66, 70);
		int wSide = Gfx.argb(255, 52, 55, 58), wBot = Gfx.argb(255, 40, 42, 45);
		int panel = Gfx.argb(255, 40, 42, 46), screw = Gfx.argb(255, 28, 30, 33);
		int metal = Gfx.argb(255, 70, 73, 77), dark = Gfx.argb(255, 22, 23, 25);

		float[][] delta = {{0f, L * 0.42f}, {-W / 2f, -L * 0.38f}, {-W * 0.2f, -L * 0.45f}, {W * 0.2f, -L * 0.45f}, {W / 2f, -L * 0.38f}};
		// нижняя и верхняя пластины крыла (двойной профиль)
		g.prism(delta, -0.07f, 0.0f, wTop2, wSide, wBot);
		g.prism(new float[][] {{0f, L * 0.40f}, {-W * 0.48f, -L * 0.35f}, {W * 0.48f, -L * 0.35f}}, 0.0f, 0.065f, wTop, wSide, wTop);
		// скруглённые передние кромки
		g.tube(Gfx.p(0f, 0.0f, L * 0.43f), Gfx.p(-W / 2f, -0.01f, -L * 0.38f), 0.052f, 0.04f, 10, wTop2, true);
		g.tube(Gfx.p(0f, 0.0f, L * 0.43f), Gfx.p(W / 2f, -0.01f, -L * 0.38f), 0.052f, 0.04f, 10, wTop2, true);
		// задняя кромка с рулями-элевонами
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * W * 0.34f, 0.0f, -L * 0.435f);
			g.box(W * 0.28f, 0.05f, 0.12f, wSide, true);
			g.pop();
		}
		// ребра жёсткости: панели и ряды заклёпок
		for (int i = 0; i < 6; i++) {
			float zz = -0.75f + i * 0.34f;
			float half = W * (0.46f - 0.06f * i) * 0.5f + 0.05f;
			g.push();
			g.translate(0f, 0.067f, zz);
			g.box(half * 1.9f, 0.004f, 0.016f, panel, false);
			g.pop();
			for (int k = -6; k <= 6; k++) {
				g.push();
				g.translate(k * half * 0.16f, 0.069f, zz + 0.04f);
				g.box(0.014f, 0.008f, 0.014f, screw, false);
				g.pop();
			}
		}
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.55f, 0.069f, -0.1f);
			g.rotY(side * 0.34f);
			g.box(0.02f, 0.006f, 2.0f, panel, false);
			g.pop();
		}
		// люк на крыле
		g.push();
		g.translate(0.6f, 0.07f, 0.05f);
		g.box(0.3f, 0.01f, 0.3f, panel, true);
		for (int k = 0; k < 4; k++) {
			g.push();
			g.translate((k % 2 - 0.5f) * 0.12f, 0.008f, (k / 2 - 0.5f) * 0.12f);
			g.box(0.035f, 0.01f, 0.035f, screw, false);
			g.pop();
		}
		g.pop();
		// надпись A146 (семисегментная)
		g.push();
		g.translate(0.62f, 0.072f, -0.55f);
		g.rotY(Gfx.PI);
		label(g, "A146", 0.085f, Gfx.argb(255, 170, 170, 170));
		g.pop();

		// фюзеляж: обтекаемый корпус вдоль оси
		g.push();
		g.translate(0f, 0.08f, -0.05f);
		g.sphere(0.2f, 0.17f, 1.25f, Gfx.argb(255, 60, 64, 68), 18, 32, true);
		g.pop();

		// боевая часть и обтекатель (нос)
		g.push();
		g.translate(0f, 0.075f, 0.55f);
		g.rotX(Gfx.PI / 2f);
		g.cylinder(0.215f, 0.215f, 0.9f, 28, Gfx.argb(255, 50, 54, 58), true, false);
		g.push();
		g.translate(0f, 0.18f, 0f);
		g.cylinder(0.222f, 0.222f, 0.09f, 28, Gfx.argb(255, 150, 40, 34), true, false);
		g.translate(0f, 0.12f, 0f);
		g.cylinder(0.222f, 0.222f, 0.03f, 28, Gfx.argb(255, 235, 235, 235), true, false);
		g.pop();
		g.push();
		g.translate(0f, 0.9f, 0f);
		g.sphere(0.215f, 0.62f, 0.215f, Gfx.argb(255, 46, 50, 54), 20, 28, true);
		g.pop();
		g.pop();

		// воздухозаборник и двигатель
		g.push();
		g.translate(0f, 0.2f, -1.15f);
		g.sphere(0.17f, 0.12f, 0.42f, Gfx.argb(255, 66, 69, 73), 12, 20, true);
		g.pop();
		// головки цилиндров двигателя с оребрением
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.14f, 0.2f, -1.2f);
			g.rotZ(-side * Gfx.PI / 2f);
			g.cylinder(0.075f, 0.075f, 0.22f, 14, metal, true, true);
			for (int k = 0; k < 5; k++) {
				g.push();
				g.translate(0f, 0.03f + k * 0.04f, 0f);
				g.torus(0.085f, 0.012f, 18, 5, Gfx.argb(255, 98, 102, 106), true);
				g.pop();
			}
			g.pop();
		}
		// выхлопные трубы
		for (int side = -1; side <= 1; side += 2) {
			g.tube(Gfx.p(side * 0.1f, 0.13f, -1.25f), Gfx.p(side * 0.22f, 0.04f, -1.62f), 0.032f, 0.028f, 8, dark, true);
		}
		// кожух двигателя и задний обтекатель
		g.push();
		g.translate(0f, 0.08f, -1.38f);
		g.rotX(-Gfx.PI / 2f);
		g.cylinder(0.14f, 0.1f, 0.4f, 20, Gfx.argb(255, 70, 74, 78), true, true);
		g.pop();

		// концевые шайбы-стабилизаторы: наклонены наружу, чуть вниз и вверх
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * (W / 2f - 0.05f), 0.0f, -L * 0.38f + 0.02f);
			g.rotZ(-side * 0.2f);
			g.push();
			g.rotZ(Gfx.PI / 2f);
			g.prism(new float[][] {{-0.02f, 0.32f}, {-0.02f, -0.5f}, {0.5f, -0.38f}, {0.5f, -0.05f}}, -0.03f, 0.03f,
					Gfx.argb(255, 74, 78, 82), Gfx.argb(255, 50, 53, 56), Gfx.argb(255, 62, 66, 70));
			g.pop();
			g.push();
			g.rotZ(Gfx.PI / 2f);
			g.prism(new float[][] {{-0.02f, 0.2f}, {-0.02f, -0.45f}, {-0.36f, -0.34f}, {-0.36f, 0.02f}}, -0.03f, 0.03f,
					Gfx.argb(255, 74, 78, 82), Gfx.argb(255, 50, 53, 56), Gfx.argb(255, 62, 66, 70));
			g.pop();
			g.push();
			g.translate(side * 0.0f, 0.34f, -0.34f);
			g.box(0.07f, 0.12f, 0.12f, panel, false);
			g.pop();
			g.pop();
		}

		// пропеллер-толкатель (два лопасти + размытие диска)
		g.push();
		g.translate(0f, 0.08f, -1.62f);
		g.sphere(0.075f, 0.075f, 0.1f, Gfx.argb(255, 52, 54, 58), 10, 16, true);
		g.push();
		g.translate(0f, 0f, -0.05f);
		g.rotZ(now * 0.07f);
		for (int blade = 0; blade < 2; blade++) {
			g.push();
			g.rotZ(blade * Gfx.PI);
			g.translate(0f, 0.34f, 0f);
			g.rotY(0.4f);
			g.box(0.06f, 0.62f, 0.015f, Gfx.argb(255, 26, 26, 30), true);
			g.push();
			g.translate(0f, 0.28f, 0f);
			g.box(0.1f, 0.06f, 0.016f, Gfx.argb(255, 26, 26, 30), true);
			g.pop();
			g.pop();
		}
		g.pop();
		g.push();
		g.translate(0f, 0f, -0.05f);
		g.rotX(Gfx.PI / 2f);
		g.cylinder(0.7f, 0.7f, 0.01f, 36, Gfx.argb(36, 200, 200, 205), false, true);
		g.pop();
		g.pop();

		// выхлоп двигателя (объёмный факел)
		g.push();
		g.translate(0f, 0.05f, -1.95f);
		g.rotX(-Gfx.PI / 2f);
		float fl = 0.8f + 0.2f * (float) Math.sin(now * 0.05);
		g.cylinder(0.1f, 0f, 1.7f * fl, 12, Gfx.argb(130, 255, 140, 30), false, false);
		g.cylinder(0.05f, 0f, 1.0f * fl, 10, Gfx.argb(200, 255, 235, 150), false, false);
		g.pop();

		g.pop();
		g.ambient = oldAmbient;
	}

	/** Рисует текст из цифр и "A" семисегментным шрифтом на плоскости XZ (читается сверху). */
	private static void label(Gfx g, String text, float h, int color) {
		// сегменты: a,b,c,d,e,f,g как битовая маска
		int[] mask = new int[128];
		mask['A'] = 0b1110111;
		mask['1'] = 0b0000110;
		mask['4'] = 0b1100110;
		mask['6'] = 0b1111101;
		float w = h * 0.6f, t = h * 0.14f;
		for (int i = 0; i < text.length(); i++) {
			int m = mask[text.charAt(i)];
			g.push();
			g.translate(i * (w + h * 0.3f), 0f, 0f);
			// горизонтальные: a (верх), g (середина), d (низ)
			if ((m & 1) != 0) seg(g, 0f, h * 0.5f, w, t, color, true);
			if ((m & 64) != 0) seg(g, 0f, 0f, w, t, color, true);
			if ((m & 8) != 0) seg(g, 0f, -h * 0.5f, w, t, color, true);
			// вертикальные: b, c (справа), f, e (слева)
			if ((m & 2) != 0) seg(g, w / 2f, h * 0.25f, h * 0.5f, t, color, false);
			if ((m & 4) != 0) seg(g, w / 2f, -h * 0.25f, h * 0.5f, t, color, false);
			if ((m & 32) != 0) seg(g, -w / 2f, h * 0.25f, h * 0.5f, t, color, false);
			if ((m & 16) != 0) seg(g, -w / 2f, -h * 0.25f, h * 0.5f, t, color, false);
			g.pop();
		}
	}

	private static void seg(Gfx g, float x, float z, float len, float t, int color, boolean horizontal) {
		g.push();
		g.translate(x, 0f, z);
		g.box(horizontal ? len : t, 0.006f, horizontal ? t : len, color, false);
		g.pop();
	}
}
