package com.blackholedeath;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Сожжение: по телу бегут лавовые трещины, потом моб рассыпается на чёрные угольные куски. */
final class BurnFx implements DeathFx.Fx {
	private static final int SHATTER_TICK = 13;
	private static final long CHUNK_MS = 4200;

	private final Mob mob;
	private final double fx, fy, fz;
	private final float w, h, hw;
	private final float bodyYaw;
	private final long startTick, startMs;
	private final List<float[][]> cracks = new ArrayList<>();

	private boolean shattered = false;
	private long shatterMs;
	private double[][] pos, prev, vel;
	private float[] size;
	private float[][] rot, spinV;

	BurnFx(ClientLevel level, Mob mob, long tick, long now) {
		this.mob = mob;
		this.startTick = tick;
		this.startMs = now;
		this.fx = mob.getX();
		this.fy = mob.getY();
		this.fz = mob.getZ();
		this.w = mob.getBbWidth();
		this.h = mob.getBbHeight();
		this.hw = w / 2f * 0.9f;
		this.bodyYaw = mob.yBodyRot;
		buildCracks(mob.getId());
		Sounds.play(level, Sounds.BURN_CRACK, fx, fy + h * 0.5, fz, 3.0f, 1.0f);
		Sounds.play(level, Sounds.FIRE_LOOP, fx, fy + h * 0.5, fz, 2.0f, 1.0f);
	}

	private void buildCracks(int seed) {
		Random rnd = new Random(seed * 131L + 7);
		int perFace = 4;
		for (int face = 0; face < 5; face++) {
			for (int c = 0; c < perFace; c++) {
				int segs = 7;
				float[][] line = new float[segs + 1][];
				float u = (rnd.nextFloat() * 2f - 1f) * hw;
				float v = face == 4 ? (rnd.nextFloat() * 2f - 1f) * hw : rnd.nextFloat() * h;
				float ang = rnd.nextFloat() * Gfx.TAU;
				float step = 0.1f * Math.max(h, 0.7f);
				float vMin = face == 4 ? -hw : 0f, vMax = face == 4 ? hw : h;
				for (int s = 0; s <= segs; s++) {
					u = Math.max(-hw, Math.min(hw, u));
					v = Math.max(vMin, Math.min(vMax, v));
					line[s] = facePoint(face, u, v);
					ang += (rnd.nextFloat() - 0.5f) * 1.4f;
					u += (float) Math.cos(ang) * step;
					v += (float) Math.sin(ang) * step;
				}
				cracks.add(line);
			}
		}
	}

	/** Точка на поверхности вытянутого бокса (в системе тела; ноги в y = 0). */
	private float[] facePoint(int face, float u, float v) {
		float o = hw * 1.04f;
		return switch (face) {
			case 0 -> Gfx.p(o, v, u);
			case 1 -> Gfx.p(-o, v, u);
			case 2 -> Gfx.p(u, v, o);
			case 3 -> Gfx.p(u, v, -o);
			default -> Gfx.p(u, h * 1.02f, v);
		};
	}

	private float deathAngle(long now) {
		float f = (float) Math.sqrt(Math.max(0f, (now - startMs) / 1000f * 1.6f));
		return Math.min(1f, f) * Gfx.PI / 2f;
	}

	private Matrix4f bodyMatrix(long now) {
		return new Matrix4f().translate((float) fx, (float) fy, (float) fz)
				.rotateY((float) Math.toRadians(180.0 - bodyYaw)).rotateZ(deathAngle(now));
	}

	@Override
	public boolean done(long now) {
		return shattered && now - shatterMs > CHUNK_MS;
	}

	@Override
	public void tick(ClientLevel level, long tick, long now) {
		int k = (int) (tick - startTick);
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		if (!shattered) {
			if (k % 2 == 0) {
				level.addParticle(ParticleTypes.FLAME, fx + (rnd.nextDouble() - 0.5) * w, fy + rnd.nextDouble() * h * 0.6, fz + (rnd.nextDouble() - 0.5) * w, 0, 0.04, 0);
				level.addParticle(ParticleTypes.SMOKE, fx + (rnd.nextDouble() - 0.5) * w, fy + rnd.nextDouble() * h * 0.6, fz + (rnd.nextDouble() - 0.5) * w, 0, 0.05, 0);
			}

			if (k >= SHATTER_TICK) {
				shatter(level, now);
			}
		} else {
			stepChunks();
		}
	}

	private void shatter(ClientLevel level, long now) {
		shattered = true;
		shatterMs = now;
		if (!mob.isRemoved()) {
			MobGear.strip(mob);
			AttributeInstance scale = mob.getAttribute(Attributes.SCALE);
			if (scale != null) {
				scale.setBaseValue(0.0625);
			}
		}
		int nx = Math.max(2, Math.round(w / 0.24f));
		int ny = Math.max(3, Math.round(h / 0.24f));
		while (nx * ny * nx > 150) {
			nx = Math.max(2, nx - 1);
			ny = Math.max(3, ny - 1);
			if (nx == 2 && ny == 3) {
				break;
			}
		}
		int total = nx * ny * nx;
		pos = new double[total][3];
		prev = new double[total][3];
		vel = new double[total][3];
		size = new float[total];
		rot = new float[total][3];
		spinV = new float[total][3];

		Matrix4f mat = bodyMatrix(now);
		Vector3f c = mat.transformPosition(new Vector3f(0f, h * 0.5f, 0f));
		Random rnd = new Random(mob.getId() * 17L + 3);
		float cell = Math.min(2f * hw / nx, h / ny);
		int idx = 0;
		for (int i = 0; i < nx; i++) {
			for (int j = 0; j < ny; j++) {
				for (int k = 0; k < nx; k++) {
					float lx = ((i + 0.5f) / nx - 0.5f) * 2f * hw;
					float ly = (j + 0.5f) / ny * h;
					float lz = ((k + 0.5f) / nx - 0.5f) * 2f * hw;
					Vector3f wp = mat.transformPosition(new Vector3f(lx, ly, lz));
					pos[idx][0] = wp.x;
					pos[idx][1] = wp.y;
					pos[idx][2] = wp.z;
					prev[idx][0] = wp.x;
					prev[idx][1] = wp.y;
					prev[idx][2] = wp.z;
					double ox = wp.x - c.x, oy = wp.y - c.y, oz = wp.z - c.z;
					double ol = Math.max(0.05, Math.sqrt(ox * ox + oy * oy + oz * oz));
					double sp = 0.05 + rnd.nextDouble() * 0.09;
					vel[idx][0] = ox / ol * sp + (rnd.nextDouble() - 0.5) * 0.04;
					vel[idx][1] = oy / ol * sp * 0.6 + 0.07 + rnd.nextDouble() * 0.12;
					vel[idx][2] = oz / ol * sp + (rnd.nextDouble() - 0.5) * 0.04;
					size[idx] = cell * 0.5f * (0.75f + rnd.nextFloat() * 0.5f);
					for (int a = 0; a < 3; a++) {
						rot[idx][a] = rnd.nextFloat() * Gfx.TAU;
						spinV[idx][a] = (rnd.nextFloat() - 0.5f) * 0.5f;
					}
					idx++;
				}
			}
		}
		ThreadLocalRandom r = ThreadLocalRandom.current();
		for (int i = 0; i < 24; i++) {
			level.addParticle(ParticleTypes.LAVA, c.x, c.y, c.z, (r.nextDouble() - 0.5) * 0.5, 0.3, (r.nextDouble() - 0.5) * 0.5);
			level.addParticle(ParticleTypes.LARGE_SMOKE, c.x + (r.nextDouble() - 0.5) * w, c.y, c.z + (r.nextDouble() - 0.5) * w, 0, 0.05, 0);
		}
		for (int i = 0; i < 16; i++) {
			level.addParticle(ParticleTypes.ASH, c.x + (r.nextDouble() - 0.5) * w, c.y, c.z + (r.nextDouble() - 0.5) * w, 0, 0.02, 0);
		}
		Sounds.play(level, Sounds.BURN_SHATTER, c.x, c.y, c.z, 4.0f, 1.0f);
	}

	private void stepChunks() {
		for (int i = 0; i < pos.length; i++) {
			for (int a = 0; a < 3; a++) {
				prev[i][a] = pos[i][a];
				pos[i][a] += vel[i][a];
				rot[i][a] += spinV[i][a];
			}
			vel[i][1] -= 0.06;
			vel[i][0] *= 0.99;
			vel[i][2] *= 0.99;
			double floor = fy + size[i];
			if (pos[i][1] < floor) {
				pos[i][1] = floor;
				if (vel[i][1] < 0) {
					vel[i][1] *= -0.3;
				}
				vel[i][0] *= 0.6;
				vel[i][2] *= 0.6;
				for (int a = 0; a < 3; a++) {
					spinV[i][a] *= 0.6f;
				}
			}
		}
	}

	@Override
	public void render(Gfx g, long now) {
		if (!shattered) {
			renderCracks(g, now);
		} else {
			renderChunks(g, now);
		}
	}

	private void renderCracks(Gfx g, long now) {
		float p = Gfx.clamp01((now - startMs) / (SHATTER_TICK * 50f));
		float sizeF = Math.max(0.8f, Math.min(2f, 0.6f + h * 0.4f));
		g.push();
		g.world(fx, fy, fz);
		g.rotY((float) Math.toRadians(180.0 - bodyYaw));
		g.rotZ(deathAngle(now));
		for (int c = 0; c < cracks.size(); c++) {
			float[][] line = cracks.get(c);
			float delay = (c % 8) * 0.05f;
			float pc = Gfx.clamp01((p - delay) / (1f - delay));
			float visible = pc * (line.length - 1);
			int full = (int) Math.floor(visible);
			for (int s = 0; s < line.length - 1 && s <= full; s++) {
				float[] a = line[s];
				float[] b = line[s + 1];
				if (s == full) {
					float t = visible - full;
					b = Gfx.p(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t);
					if (t < 0.02f) {
						break;
					}
				}
				g.tube(a, b, 0.032f * sizeF, 0.026f * sizeF, 5, Gfx.argb(120, 255, 90, 10), false);
				g.tube(a, b, 0.012f * sizeF, 0.01f * sizeF, 4, Gfx.argb(255, 255, 225, 120), false);
			}
		}
		g.pop();
	}

	private void renderChunks(Gfx g, long now) {
		long age = now - shatterMs;
		float a = Tracker.alpha(now);
		float shrink = 1f - Gfx.smooth((age - (CHUNK_MS - 700)) / 700f);
		if (shrink <= 0.01f) {
			return;
		}
		float glow = 1f - Gfx.smooth(age / 1600f);
		float oldAmbient = g.ambient;
		g.ambient = 0.55f;
		for (int i = 0; i < pos.length; i++) {
			double x = prev[i][0] + (pos[i][0] - prev[i][0]) * a;
			double y = prev[i][1] + (pos[i][1] - prev[i][1]) * a;
			double z = prev[i][2] + (pos[i][2] - prev[i][2]) * a;
			float s = size[i] * shrink;
			g.push();
			g.world(x, y, z);
			g.rotY(rot[i][0]);
			g.rotX(rot[i][1]);
			g.rotZ(rot[i][2]);
			int coal = (i % 3 == 0) ? Gfx.argb(255, 34, 31, 31) : Gfx.argb(255, 18, 16, 17);
			g.box(s * 2f, s * 1.7f, s * 1.9f, coal, true);
			if (glow > 0.03f) {
				g.box(s * 2.12f, s * 1.82f, s * 2.02f, Gfx.argb(Math.round(190 * glow), 255, 100, 15), false);
			}
			g.pop();
		}
		g.ambient = oldAmbient;
	}
}
