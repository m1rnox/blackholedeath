package com.blackholedeath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;

/**
 * Стрела из вашего лука или арбалета: через 1,5 секунды полёта в неё на огромной скорости влетает шахед и «сбивает» взрывом,
 * а сама стрела продолжает лететь дальше как ни в чём не бывало.
 */
final class ArrowShahed implements DeathFx.Fx {
	private static final int AIR_FLIGHT_TICKS = 14;
	private static final int GROUND_FLIGHT_TICKS = 28;
	private final float scale;
	private final float half;
	private final int flightTicks;
	private final boolean landing;

	private static final class Tracked {
		final Entity arrow;
		long loadTick;
		boolean mine;
		boolean decided;
		boolean fired;
		double lx, ly, lz;

		Tracked(Entity arrow, long loadTick) {
			this.arrow = arrow;
			this.loadTick = loadTick;
		}
	}

	private static final Map<Integer, Tracked> TRACKED = new HashMap<>();

	static void init() {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (isArrow(entity)) {
				TRACKED.put(entity.getId(), new Tracked(entity, -1));
			}
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> TRACKED.remove(entity.getId()));
	}

	static void reset() {
		TRACKED.clear();
	}

	/** Стрела ли это (проверка по имени класса, чтобы не зависеть от пакета в конкретной версии игры). */
	private static boolean isArrow(Entity e) {
		for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
			if (c.getSimpleName().equals("AbstractArrow")) {
				return true;
			}
		}
		return false;
	}

	/** Хозяин стрелы, если его удалось узнать: true/false, либо null, если неизвестно. */
	private static Boolean ownedBy(Entity arrow, Entity player) {
		try {
			java.lang.reflect.Method m = null;
			for (Class<?> c = arrow.getClass(); c != null && m == null; c = c.getSuperclass()) {
				try {
					m = c.getMethod("getOwner");
				} catch (NoSuchMethodException ignored) {
					// ищем выше
				}
			}
			if (m == null) {
				return null;
			}
			Object o = m.invoke(arrow);
			if (o == null) {
				return null;
			}
			return o == player;
		} catch (Throwable t) {
			return null;
		}
	}

	static void tick(Minecraft mc, ClientLevel level, long tick, long now) {
		if (!Settings.arrowShahed || mc.player == null) {
			TRACKED.clear();
			return;
		}
		java.util.Iterator<Tracked> it = TRACKED.values().iterator();
		List<ArrowShahed> spawn = null;
		while (it.hasNext()) {
			Tracked t = it.next();
			Entity a = t.arrow;
			if (a.isRemoved() || a.level() != level) {
				it.remove();
				// стрела исчезла (попала в моба/игрока): шахед на последнее место, если включён режим «упала»
				if (t.mine && t.loadTick >= 0 && tick - t.loadTick > 3 && Settings.arrowLanding) {
					if (spawn == null) {
						spawn = new ArrayList<>();
					}
					spawn.add(new ArrowShahed(level, null, t.lx, t.ly, t.lz, tick, now));
				}
				continue;
			}
			if (t.loadTick < 0) {
				t.loadTick = tick;
				// решаем сразу, наша ли стрела: по хозяину, а если он неизвестен — по близости к игроку и направлению взгляда
				Boolean own = ownedBy(a, mc.player);
				if (own != null) {
					t.mine = own;
				} else {
					Vec3 v = a.getDeltaMovement();
					Vec3 look = mc.player.getLookAngle();
					double dx = a.getX() - mc.player.getX(), dy = a.getY() - mc.player.getY(), dz = a.getZ() - mc.player.getZ();
					double len = Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
					double dot = len < 1.0e-4 ? 0 : (v.x * look.x + v.y * look.y + v.z * look.z) / len;
					t.mine = dx * dx + dy * dy + dz * dz < 4.5 * 4.5 && dot > 0.85;
				}
				t.decided = true;
			}
			if (!t.mine) {
				continue;
			}
			long age = tick - t.loadTick;
			t.lx = a.getX();
			t.ly = a.getY();
			t.lz = a.getZ();
			Vec3 v = a.getDeltaMovement();
			boolean flying = v.x * v.x + v.y * v.y + v.z * v.z > 0.04;
			if (!flying && age > 3) {
				// стрела приземлилась: если она не успела долететь до заданного времени, анимации в полёте не будет
				it.remove();
				if (Settings.arrowLanding) {
					if (spawn == null) {
						spawn = new ArrayList<>();
					}
					spawn.add(new ArrowShahed(level, null, t.lx, t.ly, t.lz, tick, now));
				}
				continue;
			}
			if (!t.fired && Settings.arrowDelay > 0f && age >= Math.round(Settings.arrowDelay * 20f)) {
				t.fired = true;
				if (spawn == null) {
					spawn = new ArrayList<>();
				}
				spawn.add(new ArrowShahed(level, a, tick, now));
			}
		}
		if (spawn != null) {
			for (ArrowShahed fx : spawn) {
				DeathFx.add(fx);
			}
		}
	}

	// ------------------------------------------------------------------ сам шахед

	private final Entity arrow; // null — режим падения на место
	private final ClientLevel level;
	private final long startTick, startMs;
	private final double sx, sy, sz;
	private double tx, ty, tz;
	private double vx, vy, vz;
	private float dx, dy, dz;
	private ExplosionFx boom;

	/** Режим «упала»: шахед падает сверху на фиксированную точку, как на убитого моба. */
	private ArrowShahed(ClientLevel level, Entity none, double x, double y, double z, long tick, long now) {
		this.arrow = null;
		this.level = level;
		this.startTick = tick;
		this.startMs = now;
		this.landing = true;
		this.scale = 3.3f;
		this.half = ShahedModel.LENGTH * scale * 0.5f;
		this.flightTicks = GROUND_FLIGHT_TICKS;
		this.tx = x;
		this.ty = y;
		this.tz = z;
		java.util.Random rnd = new java.util.Random(Double.doubleToLongBits(x + z) ^ tick);
		double ang = rnd.nextDouble() * Math.PI * 2.0;
		this.sx = tx + Math.cos(ang) * 9.0;
		this.sz = tz + Math.sin(ang) * 9.0;
		this.sy = ty + 34.0;
		updateDir(sx, sy, sz);
		Sounds.play(level, Sounds.SHAHED_FALL, tx, ty, tz, 7.0f, 1.0f);
	}

	private ArrowShahed(ClientLevel level, Entity arrow, long tick, long now) {
		this.arrow = arrow;
		this.level = level;
		this.startTick = tick;
		this.startMs = now;
		this.landing = false;
		this.scale = 2.6f;
		this.half = ShahedModel.LENGTH * scale * 0.5f;
		this.flightTicks = AIR_FLIGHT_TICKS;
		updateTarget();
		// шахед влетает сбоку-сверху-сзади, поэтому виден в кадре
		java.util.Random rnd = new java.util.Random(arrow.getId() * 17L + tick);
		double ang = Math.atan2(-vz, -vx) + (rnd.nextDouble() - 0.5) * 2.2;
		this.sx = tx + Math.cos(ang) * 46.0;
		this.sz = tz + Math.sin(ang) * 46.0;
		this.sy = ty + 22.0 + rnd.nextDouble() * 10.0;
		updateDir(tx, ty, tz);
		// звук: тот же вой падения, ускоренный вдвое, чтобы уложиться в 0,7 с; точка — где стрела будет в момент попадания
		double lead = AIR_FLIGHT_TICKS;
		Sounds.play(level, Sounds.SHAHED_FALL, tx + vx * lead, ty + vy * lead, tz + vz * lead, 6.0f, 2.0f);
	}

	private void updateTarget() {
		if (!arrow.isRemoved()) {
			tx = arrow.getX();
			ty = arrow.getY();
			tz = arrow.getZ();
			Vec3 v = arrow.getDeltaMovement();
			vx = v.x;
			vy = v.y;
			vz = v.z;
		} else {
			tx += vx;
			ty += vy;
			tz += vz;
		}
	}

	private void updateDir(double px, double py, double pz) {
		double ax = tx - px, ay = ty - py, az = tz - pz;
		double len = Math.max(1.0e-6, Math.sqrt(ax * ax + ay * ay + az * az));
		dx = (float) (ax / len);
		dy = (float) (ay / len);
		dz = (float) (az / len);
	}

	private double progress(long now) {
		double t = Gfx.clamp01((now - startMs) / (flightTicks * 50f));
		return landing ? Math.pow(t, 1.25) : t * t * (0.35 + 0.65 * t);       // разгоняется к цели
	}

	private double[] pos(long now) {
		double p = progress(now);
		return new double[] {
			sx + (tx - sx) * p - dx * half * p,
			sy + (ty - sy) * p - dy * half * p,
			sz + (tz - sz) * p - dz * half * p
		};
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
	public void tick(ClientLevel lv, long tick, long now) {
		if (boom != null) {
			boom.tick(lv, now);
			return;
		}
		if (!landing) {
			updateTarget();
		}
		double[] b = pos(now);
		updateDir(b[0], b[1], b[2]);
		// дымный след за самолётом
		java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
		for (int i = 0; i < 4; i++) {
			double o = 0.5 + r.nextDouble() * 1.5;
			lv.addParticle(ParticleTypes.LARGE_SMOKE, b[0] - dx * o * 2, b[1] - dy * o * 2, b[2] - dz * o * 2, 0, 0.02, 0);
		}
		if (tick - startTick >= flightTicks) {
			if (landing) {
				boom = new ExplosionFx(lv, tx, ty + 0.3, tz, ty, 1.3f, true, true, now);
			} else {
				// взрыв точно в стреле; сама стрела не затрагивается и летит дальше
				boom = new ExplosionFx(lv, tx, ty, tz, ty - 200.0, 1.0f, true, false, now);
			}
		}
	}

	@Override
	public void render(Gfx g, long now) {
		if (boom != null) {
			boom.render(g, now);
			return;
		}
		double[] b = pos(now);
		float oldAmbient = g.ambient;
		g.ambient = 0.55f;
		g.push();
		g.world(b[0], b[1], b[2]);
		g.rotY((float) Math.atan2(dx, dz));
		g.rotX(-(float) Math.asin(dy));
		g.scale(scale, scale, scale);
		if (ShahedModel.available()) {
			ShahedModel.draw(g);
		} else {
			g.box(1.2f, 0.2f, 2.4f, Gfx.argb(255, 70, 74, 78), true);
		}
		g.pop();
		// яркий хвост от двигателя
		float[] cam = g.camLocal();
		g.push();
		g.world(b[0], b[1], b[2]);
		g.disc(Gfx.p(-dx * half, -dy * half, -dz * half), 1.2f, cam, Gfx.argb(200, 255, 190, 90), Gfx.argb(0, 255, 90, 20));
		g.pop();
		g.ambient = oldAmbient;
	}
}
