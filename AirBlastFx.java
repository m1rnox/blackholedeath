package com.blackholedeath;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Моба подбрасывает вверх (до 4 блоков, останавливается у препятствия) и он взрывается в воздухе. */
final class AirBlastFx implements DeathFx.Fx {
	private static final int RISE_TICKS = 9;

	private final Mob mob;
	private final double sx, sy, sz;
	private final float height;
	private final double rise;
	private final long startTick;
	private float spin;
	private ExplosionFx boom;

	AirBlastFx(ClientLevel level, Mob mob, long tick, long now) {
		this.mob = mob;
		this.startTick = tick;
		this.sx = mob.getX();
		this.sy = mob.getY();
		this.sz = mob.getZ();
		this.height = mob.getBbHeight();
		this.rise = freeHeight(level, sx, sy, sz, mob.getBbWidth(), height);
		Sounds.play(level, Sounds.WHOOSH, sx, sy, sz, 2.0f, 0.9f);
		Sounds.play(level, Sounds.BURN_CRACK, sx, sy + 1.0, sz, 1.2f, 1.4f);
	}

	private static boolean blocked(ClientLevel level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		BlockState state = level.getBlockState(pos);
		return !state.getCollisionShape(level, pos).isEmpty();
	}

	/** Сколько блоков (до 4) над мобом свободно. */
	private static double freeHeight(ClientLevel level, double x, double y, double z, float w, float h) {
		double half = w / 2.0;
		for (double dy = 0.25; dy <= 4.0; dy += 0.25) {
			double top = y + h + dy;
			if (blocked(level, x, top, z) || blocked(level, x - half, top, z - half)
					|| blocked(level, x + half, top, z - half) || blocked(level, x - half, top, z + half)
					|| blocked(level, x + half, top, z + half)) {
				return Math.max(0.0, dy - 0.25);
			}
		}
		return 4.0;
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
		if (boom != null) {
			boom.tick(level, now);
			return;
		}
		if (k < RISE_TICKS) {
			if (!mob.isRemoved()) {
				float t = (k + 1) / (float) RISE_TICKS;
				float e = 1f - (1f - t) * (1f - t);
				mob.setPos(sx, sy + rise * e, sz);
				spin += 55f;
				mob.setYRot(spin);
				mob.setYBodyRot(spin);
				mob.setYHeadRot(spin);
			}
			level.addParticle(ParticleTypes.CLOUD, sx, sy + 0.1, sz, 0, 0.05, 0);
			level.addParticle(ParticleTypes.CLOUD, sx + 0.3, sy + 0.1, sz - 0.3, 0.05, 0.03, -0.05);
		} else {
			double cy = sy + rise + height * 0.5;
			boom = new ExplosionFx(level, sx, cy, sz, sy, 1.5f, false, true, now);
			if (!mob.isRemoved()) {
				MobGear.strip(mob);
				AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
				if (scale != null) {
					scale.setBaseValue(0.0625);
				}
			}
		}
	}

	@Override
	public void render(Gfx g, long now) {
		if (boom != null) {
			boom.render(g, now);
		}
	}
}
