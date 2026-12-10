package com.blackholedeath;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Mob;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;

/** Следит за мобами и локальным игроком и дает плавно интерполированные позиции для рендера. */
final class Tracker {
	static final class Snap {
		double px, py, pz, cx, cy, cz;
		float pyaw, cyaw, ppitch, cpitch;
		boolean init;

		void push(double x, double y, double z, float yaw, float pitch) {
			if (!init) {
				px = x;
				py = y;
				pz = z;
				pyaw = yaw;
				ppitch = pitch;
				init = true;
			} else {
				px = cx;
				py = cy;
				pz = cz;
				pyaw = cyaw;
				ppitch = cpitch;
			}
			cx = x;
			cy = y;
			cz = z;
			cyaw = yaw;
			cpitch = pitch;
		}

		double x(float a) {
			return px + (cx - px) * a;
		}

		double y(float a) {
			return py + (cy - py) * a;
		}

		double z(float a) {
			return pz + (cz - pz) * a;
		}

		float yaw(float a) {
			return lerpAngle(pyaw, cyaw, a);
		}

		float pitch(float a) {
			return ppitch + (cpitch - ppitch) * a;
		}
	}

	static final Map<Integer, Mob> MOBS = new HashMap<>();
	static final Map<Integer, Snap> SNAPS = new HashMap<>();
	static final Snap PLAYER = new Snap();
	static long tickMs = 0;
	/** Угол тела игрока (градусы), сглаженный. */
	static float bodyYaw = 0f;
	/** Фаза шага и амплитуда для анимации конечностей. */
	static float walkPhase = 0f;
	static float walkAmp = 0f;
	private static float prevWalkPhase = 0f;
	private static float prevWalkAmp = 0f;

	private Tracker() { }

	static void init() {
		ArrowShahed.init();
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				MOBS.put(mob.getId(), mob);
			}
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				MOBS.remove(mob.getId());
				SNAPS.remove(mob.getId());
				DeathFx.forget(mob.getId());
			}
		});
	}

	/** При смене мира убираем только мобов из старого мира. */
	static void retain(net.minecraft.client.multiplayer.ClientLevel level) {
		MOBS.values().removeIf(m -> m.level() != level);
		SNAPS.keySet().retainAll(MOBS.keySet());
		PLAYER.init = false;
	}

	static void clearAll() {
		MOBS.clear();
		SNAPS.clear();
		PLAYER.init = false;
	}

	static void tick(Minecraft mc, long now) {
		tickMs = now;
		for (Mob mob : MOBS.values()) {
			if (mob.isRemoved()) {
				continue;
			}
			Snap s = SNAPS.computeIfAbsent(mob.getId(), k -> new Snap());
			s.push(mob.getX(), mob.getY(), mob.getZ(), mob.getYHeadRot(), mob.getXRot());
		}
		if (mc.player != null) {
			PLAYER.push(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot());
			double dx = PLAYER.cx - PLAYER.px, dz = PLAYER.cz - PLAYER.pz;
			float speed = (float) Math.sqrt(dx * dx + dz * dz);

			// тело игрока догоняет голову
			float head = PLAYER.cyaw;
			float diff = wrap(head - bodyYaw);
			if (Math.abs(diff) > 50f) {
				bodyYaw = head - Math.signum(diff) * 50f;
			}
			bodyYaw += wrap(head - bodyYaw) * (speed > 0.02f ? 0.35f : 0.08f);

			prevWalkPhase = walkPhase;
			prevWalkAmp = walkAmp;
			walkPhase += speed * 7.0f;
			walkAmp += (Math.min(1f, speed * 6f) - walkAmp) * 0.4f;
		}
	}

	static float alpha(long now) {
		return Math.max(0f, Math.min(1f, (now - tickMs) / 50f));
	}

	static float phase(long now) {
		return prevWalkPhase + (walkPhase - prevWalkPhase) * alpha(now);
	}

	static float amp(long now) {
		return prevWalkAmp + (walkAmp - prevWalkAmp) * alpha(now);
	}

	static float wrap(float a) {
		a = a % 360f;
		if (a >= 180f) {
			a -= 360f;
		}
		if (a < -180f) {
			a += 360f;
		}
		return a;
	}

	static float lerpAngle(float a, float b, float t) {
		return a + wrap(b - a) * t;
	}
}
