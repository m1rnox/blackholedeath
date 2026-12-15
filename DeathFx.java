package com.blackholedeath;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;

/** Определяет смерть мобов и запускает выбранный визуальный эффект. */
final class DeathFx {
	interface Fx {
		void tick(ClientLevel level, long tick, long now);

		void render(Gfx g, long now);

		boolean done(long now);

		default float darkness(double x, double y, double z, long now) {
			return 0f;
		}

		default float flash(Vec3 eye, Vec3 look, long now) {
			return 0f;
		}
	}

	private static final List<Fx> FX = new ArrayList<>();
	private static final Set<Integer> STARTED = new HashSet<>();
	/** Мобы, в которых летит Шахед: их нельзя ударить, они ещё "живы". */
	static final Set<Integer> PROTECTED = new HashSet<>();
	private static final Set<Integer> SUPPRESS = new HashSet<>();
	private static int lastAttackedId = -1;
	/** Последний удар локального игрока был кирой Fortnite (для особой анимации убийства). */
	private static boolean lastAttackPick;
	private static long lastAttackTick = -1000;
	private static long currentTick = 0;

	private DeathFx() { }

	static void init() {
		// Запоминаем, кого ударил именно локальный игрок (для режима "только мои убийства")
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
			Minecraft mc = Minecraft.getInstance();
			if (PROTECTED.contains(entity.getId())) {
				return InteractionResult.FAIL;
			}
			if (mc.player != null && player == mc.player) {
				lastAttackedId = entity.getId();
				lastAttackPick = Pickaxes.holdingPick(mc);
				Pvp.onAttack(entity);
				KnifeAssist.onAttackEntity(mc, entity);
				Pickaxes.onAttackEntity(mc, entity);
				MaceFx.onAttack(mc, entity, currentTick);
				lastAttackTick = currentTick;
			}
			return InteractionResult.PASS;
		});
	}

	/** Не запускать обычную анимацию смерти для этой сущности (её уже заняла булава). */
	static void suppress(int id) {
		SUPPRESS.add(id);
		STARTED.add(id);
	}

	static void add(Fx fx) {
		FX.add(fx);
	}

	static void reset() {
		MaceFx.reset();
		ArrowShahed.reset();
		SUPPRESS.clear();
		FX.clear();
		STARTED.clear();
		PROTECTED.clear();
	}

	static void forget(int id) {
		SUPPRESS.remove(id);
		STARTED.remove(id);
		PROTECTED.remove(id);
	}

	static void tick(Minecraft mc, ClientLevel level, long tick, long now) {
		currentTick = tick;
		MaceFx.tick(mc, level, tick, now);
		ArrowShahed.tick(mc, level, tick, now);

		if (Settings.pickDeathFx && lastAttackPick && tick - lastAttackTick <= 200 && Pickaxes.holdingPick(mc)) {
			fortniteKill(mc, level, tick, now);
		}

		if (Settings.death != Settings.Death.OFF) {
			for (Mob mob : new ArrayList<>(Tracker.MOBS.values())) {
				if (mob.isRemoved() || !mob.isDeadOrDying() || mob.deathTime > 6) {
					continue;
				}
				if (STARTED.contains(mob.getId())) {
					continue;
				}
				EntityType<?> type = mob.getType();
				// у этих боссов своя долгая анимация смерти
				if (type == EntityType.ENDER_DRAGON || type == EntityType.WITHER) {
					continue;
				}
				if (Settings.onlyMyKills && !(mob.getId() == lastAttackedId && tick - lastAttackTick <= 200)) {
					continue;
				}
				STARTED.add(mob.getId());
				Fx fx = switch (Settings.death) {
					case BLACK_HOLE -> new BlackHoleFx(mc, level, mob, tick, now);
					case SHAHED -> new ShahedFx(level, mob, tick, now);
					case AIR_BLAST -> new AirBlastFx(level, mob, tick, now);
					case BURN -> new BurnFx(level, mob, tick, now);
					default -> null;
				};
				if (fx != null) {
					FX.add(fx);
				}
			}
		}

		for (Iterator<Fx> it = FX.iterator(); it.hasNext();) {
			Fx fx = it.next();
			if (fx.done(now)) {
				it.remove();
				continue;
			}
			fx.tick(level, tick, now);
		}
	}

	/** Убийство кирой: вместо обычного эффекта запускаем анимацию Fortnite (для мобов и игроков, которых добил локальный игрок). */
	private static void fortniteKill(Minecraft mc, ClientLevel level, long tick, long now) {
		if (lastAttackedId < 0 || STARTED.contains(lastAttackedId)) {
			return;
		}
		LivingEntity victim = null;
		Mob mob = Tracker.MOBS.get(lastAttackedId);
		if (mob != null) {
			victim = mob;
		} else {
			for (LivingEntity p : level.players()) {
				if (p.getId() == lastAttackedId && p != mc.player) {
					victim = p;
					break;
				}
			}
		}
		if (victim == null || victim.isRemoved() || !victim.isDeadOrDying() || victim.deathTime > 6) {
			return;
		}
		EntityType<?> type = victim.getType();
		if (type == EntityType.ENDER_DRAGON || type == EntityType.WITHER) {
			return;
		}
		STARTED.add(victim.getId());
		FX.add(new FortniteFx(level, victim, tick, now));
	}

	static void render(Gfx g, long now) {
		for (Fx fx : FX) {
			fx.render(g, now);
		}
	}

	static float darknessAt(double x, double y, double z) {
		if (FX.isEmpty()) {
			return 0f;
		}
		long now = System.nanoTime() / 1_000_000L;
		float best = 0f;
		for (Fx fx : FX) {
			best = Math.max(best, fx.darkness(x, y, z, now));
		}
		return best;
	}

	static float flashAt(Vec3 eye, Vec3 look) {
		if (FX.isEmpty()) {
			return 0f;
		}
		long now = System.nanoTime() / 1_000_000L;
		float best = 0f;
		for (Fx fx : FX) {
			best = Math.max(best, fx.flash(eye, look, now));
		}
		return best;
	}
}
