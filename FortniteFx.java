package com.blackholedeath;

import java.util.Random;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Анимация убийства кирой в стиле Fortnite: тело становится голубым голографическим силуэтом, над головой зависает дрон
 * и тянет к голове луч-«поводок» с прожектором, затем тело рассыпается на белые и голубые кубики, они падают кучей и гаснут,
 * луч сужается, дрон улетает вверх. Звук (fn_death) играет с самого начала.
 */
final class FortniteFx implements DeathFx.Fx {
	/** Когда тело рассыпается (секунды от начала) и когда всё закончено. */
	static final float T_SHATTER = 0.50f, T_END = 2.30f;

	private final LivingEntity ent;
	private final Sim sim;
	private final long startMs;
	private long lastTick = Long.MIN_VALUE;
	private boolean shatterDone;

	FortniteFx(ClientLevel level, LivingEntity ent, long tick, long now) {
		this.ent = ent;
		this.startMs = now;
		this.lastTick = tick;
		this.sim = new Sim(ent.getX(), ent.getY(), ent.getZ(), ent.getBbWidth(), ent.getBbHeight(), ent.yBodyRot, ent.getId() * 31L + 7L);
		Sounds.play(level, Sounds.FN_DEATH, sim.fx, sim.fy + sim.h * 0.8, sim.fz, 1.6f, 1.0f);
	}

	@Override
	public boolean done(long now) {
		return (now - startMs) / 1000f > T_END;
	}

	@Override
	public void tick(ClientLevel level, long tick, long now) {
		if (tick == lastTick) {
			return;
		}
		lastTick = tick;
		float t = (now - startMs) / 1000f;
		if (!shatterDone && t >= T_SHATTER) {
			shatterDone = true;
			if (!ent.isRemoved()) {
				MobGear.strip(ent);
				AttributeInstance scale = ent.getAttribute(Attributes.SCALE);
				if (scale != null) {
					scale.setBaseValue(0.0625);
				}
			}
			sim.shatter(t);
		}
		if (sim.shattered) {
			sim.step();
		}
	}

	@Override
	public void render(Gfx g, long now) {
		sim.render(g, (now - startMs) / 1000f, Tracker.alpha(now));
	}

	// ------------------------------------------------------------------ сама сцена (не зависит от Minecraft: удобно проверять картинкой)

	static final class Sim {
		final double fx, fy, fz;
		final float w, h, hw, yaw;
		final long seed;
		boolean shattered;
		float shatterAt;
		private double[][] pos, prev, vel;
		private float[] size;
		private float[][] rot, spinV;
		private int[] kind;

		Sim(double fx, double fy, double fz, float w, float h, float yawDeg, long seed) {
			this.fx = fx;
			this.fy = fy;
			this.fz = fz;
			this.w = Math.max(0.3f, w);
			this.h = Math.max(0.4f, h);
			this.hw = this.w / 2f * 0.9f;
			this.yaw = yawDeg;
			this.seed = seed;
		}

		float deathAngle(float t) {
			float f = (float) Math.sqrt(Math.max(0f, t * 1.6f));
			return Math.min(1f, f) * Gfx.PI / 2f;
		}

		Matrix4f bodyMatrix(float t) {
			return new Matrix4f().translate((float) fx, (float) fy, (float) fz)
					.rotateY((float) Math.toRadians(180.0 - yaw)).rotateZ(deathAngle(t));
		}

		void shatter(float t) {
			shattered = true;
			shatterAt = t;
			float cellT = 0.19f;
			int nx = Math.max(2, Math.round(w / cellT));
			int ny = Math.max(3, Math.round(h / cellT));
			while (nx * ny * nx > 210 && !(nx == 2 && ny == 3)) {
				nx = Math.max(2, nx - 1);
				ny = Math.max(3, ny - 1);
			}
			int total = nx * ny * nx;
			pos = new double[total][3];
			prev = new double[total][3];
			vel = new double[total][3];
			size = new float[total];
			rot = new float[total][3];
			spinV = new float[total][3];
			kind = new int[total];
			Matrix4f mat = bodyMatrix(t);
			Vector3f c = mat.transformPosition(new Vector3f(0f, h * 0.5f, 0f));
			Random rnd = new Random(seed);
			float cell = Math.min(2f * hw / nx, h / ny);
			int idx = 0;
			for (int i = 0; i < nx; i++) {
				for (int j = 0; j < ny; j++) {
					for (int k = 0; k < nx; k++) {
						float lx = ((i + 0.5f) / nx - 0.5f) * 2f * hw;
						float ly = (j + 0.5f) / ny * h;
						float lz = ((k + 0.5f) / nx - 0.5f) * 2f * hw;
						Vector3f wp = mat.transformPosition(new Vector3f(lx, ly, lz));
						for (int a = 0; a < 3; a++) {
							float v = a == 0 ? wp.x : a == 1 ? wp.y : wp.z;
							pos[idx][a] = v;
							prev[idx][a] = v;
						}
						double ox = wp.x - c.x, oy = wp.y - c.y, oz = wp.z - c.z;
						double ol = Math.max(0.05, Math.sqrt(ox * ox + oy * oy + oz * oz));
						double sp = 0.06 + rnd.nextDouble() * 0.10;
						vel[idx][0] = ox / ol * sp + (rnd.nextDouble() - 0.5) * 0.05;
						vel[idx][1] = oy / ol * sp * 0.5 + 0.05 + rnd.nextDouble() * 0.12;
						vel[idx][2] = oz / ol * sp + (rnd.nextDouble() - 0.5) * 0.05;
						size[idx] = cell * 0.5f * (0.70f + rnd.nextFloat() * 0.6f);
						for (int a = 0; a < 3; a++) {
							rot[idx][a] = rnd.nextFloat() * Gfx.TAU;
							spinV[idx][a] = (rnd.nextFloat() - 0.5f) * 0.6f;
						}
						float r = rnd.nextFloat();
						kind[idx] = r < 0.55f ? 0 : r < 0.88f ? 1 : 2;
						idx++;
					}
				}
			}
		}

		/** Один тик (1/20 с) физики кубиков. */
		void step() {
			for (int i = 0; i < pos.length; i++) {
				for (int a = 0; a < 3; a++) {
					prev[i][a] = pos[i][a];
					pos[i][a] += vel[i][a];
					rot[i][a] += spinV[i][a];
				}
				vel[i][1] -= 0.055;
				vel[i][0] *= 0.99;
				vel[i][2] *= 0.99;
				double floor = fy + size[i];
				if (pos[i][1] < floor) {
					pos[i][1] = floor;
					if (vel[i][1] < 0) {
						vel[i][1] *= -0.28;
					}
					vel[i][0] *= 0.55;
					vel[i][2] *= 0.55;
					for (int a = 0; a < 3; a++) {
						spinV[i][a] *= 0.55f;
					}
				}
			}
		}

		void render(Gfx g, float t, float partial) {
			if (t < 0f || t > T_END) {
				return;
			}
			float oldAmbient = g.ambient;
			g.ambient = 1f;
			float droneS = Math.max(0.7f, Math.min(1.5f, 0.25f + 0.42f * h));
			float droneBase = h * 1.55f + 0.55f;
			// дрон: появляется в начале, под конец улетает вверх
			float appear = Gfx.smooth((t - 0.04f) / 0.22f);
			float leave = Math.max(0f, t - 1.45f);
			float droneY = droneBase + (float) Math.sin(t * 5.0) * 0.04f + leave * leave * 7.5f;
			float droneA = appear * (1f - Gfx.smooth((t - 1.55f) / 0.60f));
			// луч-прожектор
			float beamIn = Gfx.smooth((t - 0.10f) / 0.30f);
			float beamOut = 1f - Gfx.smooth((t - 1.55f) / 0.55f);
			float beamA = beamIn * beamOut;
			float narrow = 1f - 0.72f * Gfx.smooth((t - 1.05f) / 0.55f);

			g.push();
			g.world(fx, fy, fz);
			float[] cam = g.camLocal();

			// луч: широкий мягкий и узкий яркий внутри; на земле светлое пятно
			if (beamA > 0.01f) {
				float rg = (hw * 1.5f + 0.25f) * narrow;
				float ry = 0.10f * droneS;
				float top = droneY - 0.10f * droneS;
				g.cylinder(rg, ry, top, 22, Gfx.argb(Math.round(62 * beamA), 120, 195, 255), false, false);
				g.cylinder(rg * 0.55f, ry * 0.8f, top, 18, Gfx.argb(Math.round(70 * beamA), 190, 235, 255), false, false);
				g.push();
				g.translate(0f, 0.03f, 0f);
				g.flatRing(0f, rg * 1.15f, 26, Gfx.argb(Math.round(150 * beamA), 220, 245, 255), Gfx.argb(0, 150, 210, 255));
				g.pop();
			}

			// «поводок» от дрона к голове: сначала пунктир, потом сплошная линия
			float headY = (shattered ? h * 0.45f : h * 1.0f);
			float tetherIn = Gfx.smooth((t - 0.06f) / 0.14f);
			float tetherOut = 1f - Gfx.smooth((t - (T_SHATTER + 0.35f)) / 0.45f);
			if (tetherIn > 0.01f && tetherOut > 0.01f) {
				float solid = Gfx.smooth((t - 0.20f) / 0.16f);
				float[] a = {0f, droneY - 0.12f * droneS, 0f};
				float[] b = {0f, headY + 0.05f, 0f};
				float len = a[1] - b[1];
				if (solid < 0.99f) {
					int n = Math.max(3, (int) (len / 0.16f));
					float run = (t * 3.5f) % 1f;
					for (int i = 0; i < n; i++) {
						float u = ((i + run) / n);
						if (u > 1f) {
							continue;
						}
						float y = a[1] + (b[1] - a[1]) * u;
						g.push();
						g.translate(0f, y, 0f);
						g.box(0.045f, 0.065f, 0.045f, Gfx.argb(Math.round(255 * tetherIn * tetherOut * (1f - solid)), 200, 240, 255), false);
						g.pop();
					}
				}
				if (solid > 0.01f) {
					float aa = solid * tetherIn * tetherOut;
					g.tube(a, b, 0.045f, 0.03f, 6, Gfx.argb(Math.round(90 * aa), 110, 190, 255), false);
					g.tube(a, b, 0.014f, 0.012f, 5, Gfx.argb(Math.round(255 * aa), 235, 250, 255), false);
				}
			}

			// голографическое тело (вместо настоящего, которое ещё видно под ним)
			if (t < T_SHATTER + 0.04f) {
				float holo = Gfx.smooth((t - 0.06f) / 0.26f);
				float white = Gfx.smooth((t - (T_SHATTER - 0.16f)) / 0.16f);
				g.push();
				g.rotY((float) Math.toRadians(180.0 - yaw));
				g.rotZ(deathAngle(t));
				int body = Gfx.argb(Math.round(150 * holo), Math.round(70 + 120 * white), Math.round(165 + 70 * white), 255);
				g.push();
				g.translate(0f, h * 0.5f, 0f);
				g.box(w * 0.98f, h * 1.01f, w * 0.98f, body, false);
				g.pop();
				// бегущие светлые полосы
				for (int i = 0; i < 5; i++) {
					float yy = (((t * 1.9f) + i / 5f) % 1f) * h;
					g.push();
					g.translate(0f, yy, 0f);
					g.box(w * 1.04f, 0.025f + 0.01f * h, w * 1.04f, Gfx.argb(Math.round(170 * holo), 190, 235, 255), false);
					g.pop();
				}
				g.pop();
			}

			// вспышка в момент распада
			float fl = (t - T_SHATTER) / 0.30f;
			if (shattered && fl >= 0f && fl < 1f) {
				float[] c0 = {0f, h * 0.5f, 0f};
				float a = (1f - fl) * (1f - fl);
				g.disc(c0, h * (0.55f + 0.75f * fl), cam, Gfx.argb(Math.round(200 * a), 215, 240, 255), Gfx.argb(0, 150, 210, 255));
				g.disc(c0, h * (0.26f + 0.30f * fl), cam, Gfx.argb(Math.round(235 * a), 255, 255, 255), Gfx.argb(0, 220, 240, 255));
			}
			g.pop();

			// кубики
			if (shattered && pos != null) {
				float age = t - shatterAt;
				float fade = 1f - Gfx.smooth((age - 0.55f) / 1.15f);
				if (fade > 0.01f) {
					for (int i = 0; i < pos.length; i++) {
						double x = prev[i][0] + (pos[i][0] - prev[i][0]) * partial;
						double y = prev[i][1] + (pos[i][1] - prev[i][1]) * partial;
						double z = prev[i][2] + (pos[i][2] - prev[i][2]) * partial;
						float s = size[i] * (0.55f + 0.45f * fade);
						int alpha = Math.round(255 * Math.min(1f, fade * 1.4f));
						int c = kind[i] == 0 ? Gfx.argb(alpha, 240, 248, 255) : kind[i] == 1 ? Gfx.argb(alpha, 160, 218, 255) : Gfx.argb(alpha, 95, 190, 255);
						g.push();
						g.world(x, y, z);
						g.rotY(rot[i][0]);
						g.rotX(rot[i][1]);
						g.rotZ(rot[i][2]);
						g.box(s * 2f, s * 1.8f, s * 1.9f, c, false);
						if (age < 1.1f) {
							g.box(s * 2.5f, s * 2.3f, s * 2.4f, Gfx.argb(Math.round(70 * fade), 130, 205, 255), false);
						}
						g.pop();
					}
				}
			}

			// дрон
			if (droneA > 0.02f) {
				g.push();
				g.world(fx, fy + droneY, fz);
				g.rotY(t * 0.5f);
				drawDrone(g, droneS, droneA, t, g.camLocal(), beamA);
				g.pop();
			}
			g.ambient = oldAmbient;
		}

		private static void drawDrone(Gfx g, float s, float a, float t, float[] cam, float beam) {
			int dark = Gfx.argb(Math.round(255 * a), 52, 58, 70);
			int mid = Gfx.argb(Math.round(255 * a), 92, 102, 118);
			int light = Gfx.argb(Math.round(255 * a), 214, 222, 232);
			g.push();
			g.scale(s, s, s);
			// корпус и купол
			g.box(0.36f, 0.12f, 0.36f, dark, true);
			g.push();
			g.translate(0f, 0.095f, 0f);
			g.box(0.26f, 0.07f, 0.26f, mid, true);
			g.pop();
			// кольцо вентилятора
			g.push();
			g.translate(0f, 0.17f, 0f);
			g.torus(0.30f, 0.032f, 22, 7, light, true);
			g.rotY(t * 24f);
			g.box(0.56f, 0.012f, 0.045f, Gfx.argb(Math.round(150 * a), 200, 215, 230), false);
			g.box(0.045f, 0.012f, 0.56f, Gfx.argb(Math.round(150 * a), 200, 215, 230), false);
			g.pop();
			g.push();
			g.translate(0f, 0.17f, 0f);
			g.flatRing(0f, 0.30f, 22, Gfx.argb(Math.round(55 * a), 160, 205, 245), Gfx.argb(Math.round(35 * a), 160, 205, 245));
			g.pop();
			// стойки и «ножки»
			for (int i = 0; i < 4; i++) {
				float sx = (i & 1) == 0 ? 1f : -1f, sz = (i & 2) == 0 ? 1f : -1f;
				float[] top = {sx * 0.16f, 0.07f, sz * 0.16f}, bot = {sx * 0.27f, -0.14f, sz * 0.27f};
				g.tube(top, bot, 0.022f, 0.016f, 5, dark, true);
				g.push();
				g.translate(sx * 0.16f, 0.15f, sz * 0.16f);
				g.box(0.075f, 0.075f, 0.075f, Gfx.argb(Math.round(255 * a), 255, 150, 35), false);
				g.pop();
				g.push();
				g.translate(sx * 0.16f, 0.15f, sz * 0.16f);
				g.box(0.12f, 0.12f, 0.12f, Gfx.argb(Math.round(90 * a), 255, 150, 40), false);
				g.pop();
			}
			// линза прожектора снизу и яркий блик
			g.push();
			g.translate(0f, -0.075f, 0f);
			g.box(0.20f, 0.04f, 0.20f, Gfx.argb(Math.round(255 * a), 235, 248, 255), false);
			g.pop();
			g.pop();
			float[] c0 = {0f, -0.10f * s, 0f};
			float glow = (0.45f + 0.55f * beam) * a;
			g.disc(c0, 0.42f * s, cam, Gfx.argb(Math.round(150 * glow), 180, 225, 255), Gfx.argb(0, 140, 200, 255));
			g.disc(c0, 0.17f * s, cam, Gfx.argb(Math.round(240 * glow), 255, 255, 255), Gfx.argb(Math.round(40 * glow), 230, 245, 255));
		}
	}
}
