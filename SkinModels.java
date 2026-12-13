package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * "Скины" Шрека, Йоды и Миньона: объёмные модели в стиле Minecraft (пиксельные кубы), нарисованные поверх игрока.
 * Видны только вам: настоящий игрок на клиенте делается невидимым, сервер об этом не знает.
 */
final class SkinModels {
	private static boolean wasActive = false;

	private SkinModels() { }

	static void tick(Minecraft mc) {
		if (mc.player == null) {
			return;
		}
		boolean active = Settings.skin != Settings.Skin.NONE;
		if (active) {
			mc.player.setInvisible(true);
		} else if (wasActive) {
			mc.player.setInvisible(false);
		}
		wasActive = active;
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.skin == Settings.Skin.NONE || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		float a = Tracker.alpha(now);
		double px = Tracker.PLAYER.x(a), py = Tracker.PLAYER.y(a), pz = Tracker.PLAYER.z(a);
		// от первого лица камера внутри модели - не рисуем
		double dx = cam.x - px, dy = cam.y - (py + 1.6), dz = cam.z - pz;
		if (dx * dx + dy * dy + dz * dz < 1.1 * 1.1) {
			return;
		}
		float amp = Tracker.amp(now);
		float phase = Tracker.phase(now);
		float swing = (float) Math.sin(phase) * amp * 0.8f;
		float bob = Math.abs((float) Math.sin(phase)) * 0.035f * amp;
		float headRel = Math.max(-70f, Math.min(70f, Tracker.wrap(Tracker.PLAYER.yaw(a) - Tracker.bodyYaw)));
		float pitch = Math.max(-60f, Math.min(60f, Tracker.PLAYER.pitch(a)));
		float t = now * 0.001f;

		cell = 0.11f / Settings.detail();
		float oldAmbient = g.ambient;
		g.ambient = 0.55f;
		g.push();
		boolean dance = Emotes.active();
		if (dance) {
			Emotes.prepare(now);
		}
		g.world(px, py + bob + (dance ? Emotes.P[0] : 0f), pz);
		g.rotY(-(float) Math.toRadians(Tracker.bodyYaw) + (dance ? Emotes.P[1] : 0f));
		if (dance) {
			Emotes.bodyLean(g);
		}
		float hr = -(float) Math.toRadians(headRel);
		float hp = (float) Math.toRadians(pitch);
		switch (Settings.skin) {
			case SHREK -> shrek(g, swing, hr, hp);
			case YODA -> yoda(g, swing, hr, hp, t);
			case MINION -> minion(g, swing, hr, hp, t);
			case REPO -> repo(g, swing, hr, hp, t);
			default -> { }
		}
		g.pop();
		g.ambient = oldAmbient;
	}


	// ------------------------------------------------------------------ позы для эмоций

	/** Нога: при ходьбе обычный шаг, при танце поза эмоции (если игрок стоит). */
	static void leg(Gfx g, int side, float swing) {
		if (Emotes.active() && !Emotes.walking) {
			int o = side < 0 ? 11 : 13;
			g.rotZ(side * Emotes.P[o + 1]);
			g.rotX(Emotes.P[o]);
		} else {
			g.rotX(side * swing);
		}
	}

	/** Плечо: обычный взмах при ходьбе или поза эмоции. oldZ: стандартный отвод руки в сторону. */
	static void shoulder(Gfx g, int side, float swing, float oldZ) {
		if (Emotes.active()) {
			int o = side < 0 ? 7 : 9;
			g.rotZ(side * Emotes.P[o + 1]);
			g.rotX(Emotes.P[o]);
		} else {
			g.rotX(-side * swing);
			g.rotZ(side * oldZ);
		}
	}

	/** Сгиб локтя (вызывать после translate в точку локтя). */
	static void elbow(Gfx g, int side) {
		if (Emotes.active()) {
			g.rotX(-Emotes.P[side < 0 ? 15 : 16]);
		}
	}

	/** Голова: взгляд игрока плюс движение эмоции. */
	static void head(Gfx g, float yaw, float pitch) {
		if (Emotes.active()) {
			g.rotY(yaw + Emotes.P[4]);
			g.rotZ(Emotes.P[5]);
			g.rotX(pitch * 0.3f + Emotes.P[6]);
		} else {
			g.rotY(yaw);
			g.rotX(pitch);
		}
	}

	// ------------------------------------------------------------------ кубики с "пикселями"

	private static float cell = 0.14f;

	static void cellFor(float detail) {
		cell = 0.11f / detail;
	}

	static int rgb(int r, int gg, int b) {
		return Gfx.argb(255, r, gg, b);
	}

	/** true: мягкие скруглённые формы со сглаженным светом; false: угловатые «пиксельные» кубы (как в Minecraft). */
	static boolean soft = true;

	private static float hash3(int x, int y, int z, int seed) {
		int h = x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ seed * 2654435;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 32767.5f - 1f;
	}

	/** Гладкий шум -1..1 (значения в узлах решётки, плавная интерполяция). */
	static float vnoise(float x, float y, float z, int seed) {
		int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
		float fx = x - ix, fy = y - iy, fz = z - iz;
		fx = fx * fx * (3f - 2f * fx);
		fy = fy * fy * (3f - 2f * fy);
		fz = fz * fz * (3f - 2f * fz);
		float c00 = Gfx.lerp(hash3(ix, iy, iz, seed), hash3(ix + 1, iy, iz, seed), fx);
		float c10 = Gfx.lerp(hash3(ix, iy + 1, iz, seed), hash3(ix + 1, iy + 1, iz, seed), fx);
		float c01 = Gfx.lerp(hash3(ix, iy, iz + 1, seed), hash3(ix + 1, iy, iz + 1, seed), fx);
		float c11 = Gfx.lerp(hash3(ix, iy + 1, iz + 1, seed), hash3(ix + 1, iy + 1, iz + 1, seed), fx);
		return Gfx.lerp(Gfx.lerp(c00, c10, fy), Gfx.lerp(c01, c11, fy), fz);
	}

	/** Значения вдоль оси куба -1..1: плотные у краёв (скругление) и один шаг по плоской середине. */
	private static float[] axisGrid(float f, int k) {
		if (f <= 0.001f || k < 1) {
			return new float[] {-1f, 1f};
		}
		f = Math.min(f, 1f);
		boolean full = f > 0.999f;
		float[] a = new float[full ? 2 * k + 1 : 2 * k + 2];
		for (int j = 0; j <= k; j++) {
			a[j] = -1f + f * j / k;
			a[a.length - 1 - j] = 1f - f * j / k;
		}
		return a;
	}

	/**
	 * Мягкий бокс: скруглённые рёбра и углы, плавный свет по нормалям, плавные пятна цвета вместо пикселей.
	 * Точки берутся с куба и «втягиваются» на скруглённую поверхность, поэтому нормали плавные.
	 */
	private static void softBox(Gfx g, float x, float y, float z, float sx, float sy, float sz, int c, float jit, int seed) {
		float[] h = {sx / 2f, sy / 2f, sz / 2f};
		float mn = Math.min(sx, Math.min(sy, sz));
		float r = Math.min(0.38f * mn, 0.04f + 0.14f * mn);
		int k = Settings.quality >= 2 ? 3 : Settings.quality == 1 ? 2 : 1;
		if (r < 0.006f || jit <= 0f) {
			r = 0f;   // мелкие детали лица (глаза, зубы) остаются чёткими плоскими пластинками
		}
		float[][] ag = new float[3][];
		for (int a = 0; a < 3; a++) {
			ag[a] = axisGrid(r <= 0f ? 0f : r / h[a], k);
		}
		g.push();
		g.translate(x, y, z);
		float spec = jit > 0f ? 0.16f : 0.30f, rim = jit > 0f ? 0.20f : 0.12f;
		for (int a = 0; a < 3; a++) {
			int ua = (a + 1) % 3, va = (a + 2) % 3;
			float[] gu = ag[ua], gv = ag[va];
			int nu = gu.length, nv = gv.length;
			for (int sgn = -1; sgn <= 1; sgn += 2) {
				float[][] P = new float[nu * nv][];
				int[] C = new int[nu * nv];
				for (int i = 0; i < nu; i++) {
					for (int j = 0; j < nv; j++) {
						float[] w = new float[3];
						w[a] = sgn * h[a];
						w[ua] = gu[i] * h[ua];
						w[va] = gv[j] * h[va];
						float[] q = new float[3], d = new float[3];
						float dl = 0f;
						for (int e = 0; e < 3; e++) {
							float inner = Math.max(0f, h[e] - r);
							q[e] = Math.max(-inner, Math.min(inner, w[e]));
							d[e] = w[e] - q[e];
							dl += d[e] * d[e];
						}
						dl = (float) Math.sqrt(dl);
						float[] nn = new float[3];
						if (r > 0f && dl > 1.0e-6f) {
							for (int e = 0; e < 3; e++) {
								nn[e] = d[e] / dl;
							}
						} else {
							nn[a] = sgn;
						}
						float px = q[0] + nn[0] * r, py = q[1] + nn[1] * r, pz = q[2] + nn[2] * r;
						if (r <= 0f) {
							px = w[0];
							py = w[1];
							pz = w[2];
						}
						int cc = c;
						if (jit > 0f) {
							float nz = vnoise((x + px) * 4.5f, (y + py) * 4.5f, (z + pz) * 4.5f, seed)
									+ 0.5f * vnoise((x + px) * 13f, (y + py) * 13f, (z + pz) * 13f, seed + 7);
							cc = Gfx.mul(c, 1f + jit * 1.3f * nz);
						}
						P[i * nv + j] = new float[] {px, py, pz};
						C[i * nv + j] = g.shadeSoft(cc, nn[0], nn[1], nn[2], px, py, pz, spec, rim);
					}
				}
				for (int i = 0; i < nu - 1; i++) {
					for (int j = 0; j < nv - 1; j++) {
						int i00 = i * nv + j, i10 = (i + 1) * nv + j, i11 = (i + 1) * nv + j + 1, i01 = i * nv + j + 1;
						g.quad(P[i00], P[i10], P[i11], P[i01], C[i00], C[i10], C[i11], C[i01]);
					}
				}
			}
		}
		g.pop();
	}

	/** Бокс с центром (x, y, z): грани разбиты на "пиксели" со слегка разным оттенком, как текстура Minecraft. */
	static void pb(Gfx g, float x, float y, float z, float sx, float sy, float sz, int c, float jit, int seed) {
		if (soft) {
			softBox(g, x, y, z, sx, sy, sz, c, jit, seed);
			return;
		}
		g.push();
		g.translate(x, y, z);
		float hx = sx / 2f, hy = sy / 2f, hz = sz / 2f;
		face(g, -hx, -hy, hz, sx, 0, 0, 0, sy, 0, 0, 0, 1, c, jit, seed, 0, sx, sy);
		face(g, hx, -hy, -hz, -sx, 0, 0, 0, sy, 0, 0, 0, -1, c, jit, seed, 1, sx, sy);
		face(g, hx, -hy, hz, 0, 0, -sz, 0, sy, 0, 1, 0, 0, c, jit, seed, 2, sz, sy);
		face(g, -hx, -hy, -hz, 0, 0, sz, 0, sy, 0, -1, 0, 0, c, jit, seed, 3, sz, sy);
		face(g, -hx, hy, hz, sx, 0, 0, 0, 0, -sz, 0, 1, 0, c, jit, seed, 4, sx, sz);
		face(g, -hx, -hy, -hz, sx, 0, 0, 0, 0, sz, 0, -1, 0, c, jit, seed, 5, sx, sz);
		g.pop();
	}

	private static void face(Gfx g, float ox, float oy, float oz, float ux, float uy, float uz,
			float vx, float vy, float vz, float nx, float ny, float nz, int color, float jit, int seed, int fid,
			float su, float sv) {
		int nu = jit > 0f ? Math.max(1, Math.round(su / cell)) : 1;
		int nv = jit > 0f ? Math.max(1, Math.round(sv / cell)) : 1;
		for (int i = 0; i < nu; i++) {
			float a0 = i / (float) nu, a1 = (i + 1) / (float) nu;
			for (int j = 0; j < nv; j++) {
				float b0 = j / (float) nv, b1 = (j + 1) / (float) nv;
				int h = seed * 73856093 ^ i * 19349663 ^ j * 83492791 ^ fid * 2654435;
				h ^= h >>> 13;
				h *= 0x5bd1e995;
				h ^= h >>> 15;
				float r = ((h & 1023) / 511.5f) - 1f;
				int cc = jit > 0f ? Gfx.mul(color, 1f + jit * r) : color;
				int k = g.shade(cc, nx, ny, nz);
				g.quad(Gfx.p(ox + ux * a0 + vx * b0, oy + uy * a0 + vy * b0, oz + uz * a0 + vz * b0),
						Gfx.p(ox + ux * a1 + vx * b0, oy + uy * a1 + vy * b0, oz + uz * a1 + vz * b0),
						Gfx.p(ox + ux * a1 + vx * b1, oy + uy * a1 + vy * b1, oz + uz * a1 + vz * b1),
						Gfx.p(ox + ux * a0 + vx * b1, oy + uy * a0 + vy * b1, oz + uz * a0 + vz * b1),
						k, k, k, k);
			}
		}
	}

	// ------------------------------------------------------------------ Шрек

	private static void shrek(Gfx g, float swing, float headYaw, float headPitch) {
		int skin = rgb(150, 182, 52), skinD = rgb(104, 136, 38), skinL = rgb(176, 202, 72);
		int shirt = rgb(228, 226, 208), shirtD = rgb(194, 190, 170);
		int vest = rgb(100, 62, 38), vestD = rgb(72, 44, 28);
		int pants = rgb(178, 130, 38), pantsD = rgb(146, 104, 30), boot = rgb(80, 52, 42);
		int white = rgb(245, 245, 240), black = rgb(20, 16, 14), iris = rgb(198, 112, 30), earIn = rgb(206, 150, 90);

		g.push();
		g.scale(0.86f, 0.86f, 0.86f);
		// ноги и ботинки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.18f, 0.92f, 0f);
			leg(g, side, swing);
			pb(g, 0f, -0.36f, 0f, 0.28f, 0.72f, 0.3f, pants, 0.12f, 10 + side);
			pb(g, 0f, -0.2f, 0f, 0.29f, 0.04f, 0.31f, pantsD, 0f, 0);
			pb(g, 0f, -0.82f, 0.06f, 0.32f, 0.22f, 0.44f, boot, 0.1f, 20 + side);
			g.pop();
		}
		// туловище: коричневый жилет, кремовая рубашка с рваным подолом
		pb(g, 0f, 1.32f, 0f, 0.82f, 0.8f, 0.46f, vest, 0.12f, 2);
		pb(g, 0f, 1.18f, 0.02f, 0.88f, 0.46f, 0.5f, shirt, 0.1f, 3);
		pb(g, 0f, 1.64f, 0.24f, 0.2f, 0.1f, 0.03f, shirtD, 0.08f, 4);
		pb(g, 0f, 1.5f, 0.245f, 0.1f, 0.2f, 0.03f, vestD, 0.08f, 5);
		for (int i = -3; i <= 3; i++) {
			float len = (i % 2 == 0) ? 0.14f : 0.08f;
			pb(g, i * 0.125f, 0.95f - len / 2f, 0.02f, 0.12f, len, 0.5f, shirt, 0.1f, 30 + i);
		}
		// руки: широкие кремовые рукава и зелёные кисти
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.6f, 1.64f, 0f);
			shoulder(g, side, swing, 0.05f);
			pb(g, 0f, -0.18f, 0f, 0.36f, 0.36f, 0.38f, shirt, 0.1f, 40 + side);
			g.translate(0f, -0.36f, 0f);
			elbow(g, side);
			pb(g, 0f, -0.19f, 0f, 0.36f, 0.38f, 0.38f, shirt, 0.1f, 42 + side);
			pb(g, 0f, -0.36f, 0f, 0.39f, 0.1f, 0.41f, shirtD, 0.06f, 50);
			pb(g, 0f, -0.5f, 0f, 0.3f, 0.2f, 0.32f, skin, 0.12f, 60 + side);
			g.pop();
		}
		// шея и голова
		pb(g, 0f, 1.74f, 0f, 0.3f, 0.12f, 0.3f, skinD, 0.1f, 6);
		g.push();
		g.translate(0f, 1.78f, 0f);
		head(g, headYaw, headPitch);
		pb(g, 0f, 0.3f, 0f, 0.66f, 0.6f, 0.62f, skin, 0.14f, 7);
		pb(g, 0f, 0.12f, 0.08f, 0.6f, 0.2f, 0.58f, skin, 0.14f, 8);
		// нависающая бровь и глаза
		pb(g, 0f, 0.4f, 0.315f, 0.6f, 0.08f, 0.04f, skinD, 0.06f, 9);
		for (int side = -1; side <= 1; side += 2) {
			pb(g, side * 0.15f, 0.3f, 0.318f, 0.16f, 0.08f, 0.03f, white, 0f, 0);
			pb(g, side * 0.15f, 0.3f, 0.335f, 0.08f, 0.08f, 0.03f, iris, 0f, 0);
			pb(g, side * 0.15f, 0.3f, 0.35f, 0.04f, 0.05f, 0.02f, black, 0f, 0);
			pb(g, side * 0.15f, 0.355f, 0.335f, 0.17f, 0.035f, 0.03f, skinD, 0f, 0);
			// трубообразные уши, смотрят вверх-наружу
			g.push();
			g.translate(side * 0.33f, 0.4f, -0.02f);
			g.rotZ(side * 0.7f);
			pb(g, side * 0.15f, 0f, 0f, 0.32f, 0.13f, 0.12f, skin, 0.12f, 70 + side);
			pb(g, side * 0.17f, 0f, 0.065f, 0.2f, 0.07f, 0.02f, earIn, 0.06f, 71);
			g.pop();
		}
		// короткий "росток" на макушке
		g.push();
		g.translate(-0.2f, 0.6f, 0f);
		g.rotZ(0.5f);
		pb(g, 0f, 0.1f, 0f, 0.08f, 0.22f, 0.07f, skinL, 0.1f, 80);
		g.pop();
		// нос "кубиком", рот и щёки
		pb(g, 0f, 0.15f, 0.37f, 0.17f, 0.3f, 0.2f, skinL, 0.1f, 81);
		pb(g, 0f, 0.05f, 0.318f, 0.34f, 0.05f, 0.03f, rgb(122, 70, 40), 0f, 0);
		pb(g, -0.18f, 0.12f, 0.31f, 0.1f, 0.1f, 0.04f, skinL, 0.08f, 82);
		pb(g, 0.18f, 0.12f, 0.31f, 0.1f, 0.1f, 0.04f, skinL, 0.08f, 83);
		g.pop();
		g.pop();
	}

	// ------------------------------------------------------------------ Йода (малыш, большие уши)

	private static void yoda(Gfx g, float swing, float headYaw, float headPitch, float t) {
		int skin = rgb(138, 172, 92), skinD = rgb(104, 136, 66), skinL = rgb(160, 192, 112);
		int robe = rgb(168, 138, 100), robeL = rgb(190, 160, 120), robeD = rgb(120, 92, 62);
		int black = rgb(18, 14, 12), white = rgb(250, 250, 250), earIn = rgb(208, 150, 140);

		// ступни, видны из-под мантии
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.09f, 0.06f, 0.06f);
			leg(g, side, swing * 0.6f);
			pb(g, 0f, 0f, 0.04f, 0.12f, 0.07f, 0.2f, skin, 0.1f, 90 + side);
			g.pop();
		}
		// мантия: два яруса и пояс
		pb(g, 0f, 0.2f, 0f, 0.42f, 0.34f, 0.34f, robe, 0.12f, 91);
		pb(g, 0f, 0.5f, 0f, 0.36f, 0.28f, 0.3f, robeL, 0.12f, 92);
		pb(g, 0f, 0.37f, 0f, 0.43f, 0.05f, 0.35f, robeD, 0.06f, 93);
		pb(g, 0f, 0.66f, 0.13f, 0.18f, 0.08f, 0.06f, robeD, 0.06f, 94);
		// руки: правая опущена, левая поднята
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.22f, 0.6f, 0.02f);
			if (Emotes.active()) {
				shoulder(g, side, swing, 0f);
			} else {
				if (side < 0) {
					g.rotX(-1.0f + Gfx.fsin(t * 2f) * 0.08f);
				} else {
					g.rotX(-swing * 0.8f - 0.25f);
				}
				g.rotZ(side * 0.25f);
			}
			pb(g, 0f, -0.06f, 0f, 0.11f, 0.12f, 0.11f, robe, 0.1f, 95 + side);
			g.translate(0f, -0.12f, 0f);
			elbow(g, side);
			pb(g, 0f, -0.07f, 0f, 0.11f, 0.14f, 0.11f, robe, 0.1f, 99 + side);
			pb(g, 0f, -0.15f, 0f, 0.1f, 0.1f, 0.1f, skin, 0.1f, 97 + side);
			g.pop();
		}
		// голова
		g.push();
		g.translate(0f, 0.98f, 0f);
		head(g, headYaw, headPitch);
		pb(g, 0f, 0f, 0f, 0.54f, 0.46f, 0.48f, skin, 0.12f, 100);
		pb(g, 0f, 0.25f, 0f, 0.44f, 0.05f, 0.4f, skinL, 0.1f, 101);
		for (int i = -1; i <= 1; i++) {
			pb(g, i * 0.07f, 0.3f, 0.04f, 0.025f, 0.07f, 0.025f, rgb(230, 230, 220), 0f, 0);
		}
		for (int side = -1; side <= 1; side += 2) {
			// огромные плоские уши: основание и кончик
			g.push();
			g.translate(side * 0.27f, 0.07f, -0.02f);
			g.rotZ(side * (0.12f + Gfx.fsin(t * 1.4f) * 0.04f));
			pb(g, side * 0.13f, 0f, 0f, 0.28f, 0.2f, 0.05f, skin, 0.1f, 110 + side);
			pb(g, side * 0.34f, 0.02f, 0f, 0.2f, 0.12f, 0.05f, skin, 0.1f, 112 + side);
			pb(g, side * 0.13f, 0f, 0.028f, 0.2f, 0.12f, 0.015f, earIn, 0.06f, 113);
			pb(g, side * 0.33f, 0.02f, 0.028f, 0.12f, 0.06f, 0.015f, earIn, 0.06f, 114);
			g.pop();
			// большие чёрные глаза с бликами
			pb(g, side * 0.14f, -0.02f, 0.245f, 0.13f, 0.15f, 0.03f, black, 0f, 0);
			pb(g, side * 0.125f, 0.03f, 0.262f, 0.04f, 0.04f, 0.02f, white, 0f, 0);
		}
		pb(g, 0f, -0.1f, 0.248f, 0.04f, 0.03f, 0.02f, skinD, 0f, 0);
		pb(g, 0f, -0.16f, 0.244f, 0.12f, 0.02f, 0.02f, skinD, 0f, 0);
		g.pop();
	}

	// ------------------------------------------------------------------ Миньон

	private static void minion(Gfx g, float swing, float headYaw, float headPitch, float t) {
		int yellow = rgb(250, 208, 40), blue = rgb(56, 96, 170), blueD = rgb(38, 68, 132);
		int black = rgb(22, 22, 24), gray = rgb(150, 154, 160), white = rgb(250, 250, 250), brown = rgb(110, 70, 40);

		g.push();
		g.scale(0.82f, 0.82f, 0.82f);
		// ноги и ботинки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.12f, 0.3f, 0f);
			leg(g, side, swing);
			pb(g, 0f, -0.1f, 0f, 0.17f, 0.22f, 0.19f, blue, 0.1f, 120 + side);
			pb(g, 0f, -0.25f, 0.04f, 0.21f, 0.1f, 0.3f, black, 0f, 0);
			g.pop();
		}
		// туловище: синий комбинезон снизу, жёлтая "капсула" сверху
		pb(g, 0f, 0.46f, 0f, 0.52f, 0.36f, 0.48f, blue, 0.1f, 121);
		pb(g, 0f, 0.82f, 0f, 0.5f, 0.38f, 0.46f, yellow, 0.1f, 122);
		pb(g, 0f, 0.66f, 0.245f, 0.36f, 0.22f, 0.02f, blue, 0.08f, 123);
		pb(g, 0f, 0.56f, 0.27f, 0.13f, 0.1f, 0.02f, blueD, 0.06f, 124);
		for (int side = -1; side <= 1; side += 2) {
			pb(g, side * 0.16f, 0.84f, 0.245f, 0.06f, 0.26f, 0.02f, blue, 0.06f, 125);
			pb(g, side * 0.265f, 0.72f, 0f, 0.025f, 0.42f, 0.2f, blue, 0.06f, 126);
		}
		// руки в чёрных перчатках
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.31f, 0.86f, 0f);
			shoulder(g, side, swing, 0.35f);
			pb(g, 0f, -0.075f, 0f, 0.09f, 0.15f, 0.09f, yellow, 0.08f, 127 + side);
			g.translate(0f, -0.15f, 0f);
			elbow(g, side);
			pb(g, 0f, -0.075f, 0f, 0.09f, 0.15f, 0.09f, yellow, 0.08f, 129 + side);
			pb(g, 0f, -0.18f, 0f, 0.15f, 0.14f, 0.15f, black, 0f, 0);
			g.pop();
		}
		// голова: очки с белыми глазами, волосы
		g.push();
		g.translate(0f, 1.04f, 0f);
		head(g, headYaw, headPitch);
		pb(g, 0f, 0f, 0f, 0.5f, 0.5f, 0.46f, yellow, 0.1f, 130);
		pb(g, 0f, 0.28f, 0f, 0.42f, 0.08f, 0.38f, yellow, 0.1f, 131);
		pb(g, 0f, 0.06f, 0f, 0.53f, 0.08f, 0.49f, black, 0f, 0);
		for (int side = -1; side <= 1; side += 2) {
			float ex = side * 0.115f;
			pb(g, ex, 0.06f, 0.235f, 0.2f, 0.2f, 0.06f, gray, 0.04f, 132);
			pb(g, ex, 0.06f, 0.268f, 0.15f, 0.15f, 0.03f, white, 0f, 0);
			pb(g, ex, 0.06f, 0.286f, 0.08f, 0.08f, 0.03f, brown, 0f, 0);
			pb(g, ex, 0.06f, 0.3f, 0.04f, 0.04f, 0.02f, black, 0f, 0);
		}
		for (int i = -2; i <= 2; i++) {
			g.push();
			g.translate(i * 0.07f, 0.32f, 0f);
			g.rotZ(i * 0.18f);
			pb(g, 0f, 0.07f, 0f, 0.012f, 0.14f, 0.012f, black, 0f, 0);
			g.pop();
		}
		pb(g, 0f, -0.14f, 0.236f, 0.14f, 0.025f, 0.02f, black, 0f, 0);
		g.pop();
		g.pop();
	}

	// ------------------------------------------------------------------ R.E.P.O.

	private static void repo(Gfx g, float swing, float headYaw, float headPitch, float t) {
		int body = rgb(236, 142, 36), bodyD = rgb(190, 104, 24), bodyL = rgb(252, 176, 74);
		int metal = rgb(96, 104, 114), metalD = rgb(62, 68, 78);
		int white = rgb(250, 250, 250), black = rgb(18, 18, 22), visor = rgb(34, 40, 52), lamp = rgb(255, 240, 150);

		g.push();
		g.scale(0.9f, 0.9f, 0.9f);
		// ноги: короткие металлические ботинки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.15f, 0.46f, 0f);
			leg(g, side, swing);
			pb(g, 0f, -0.14f, 0f, 0.2f, 0.28f, 0.22f, metal, 0.08f, 400 + side);
			pb(g, 0f, -0.34f, 0.04f, 0.24f, 0.14f, 0.34f, metalD, 0.06f, 410 + side);
			g.pop();
		}
		// туловище: округлый оранжевый корпус с нагрудной панелью
		pb(g, 0f, 0.82f, 0f, 0.62f, 0.5f, 0.46f, body, 0.1f, 401);
		pb(g, 0f, 0.62f, 0f, 0.54f, 0.1f, 0.4f, bodyD, 0.08f, 402);
		pb(g, 0f, 0.86f, 0.235f, 0.3f, 0.2f, 0.02f, metalD, 0.05f, 403);
		pb(g, -0.07f, 0.88f, 0.25f, 0.06f, 0.06f, 0.02f, rgb(80, 255, 140), 0f, 0);
		pb(g, 0.07f, 0.88f, 0.25f, 0.06f, 0.06f, 0.02f, rgb(255, 90, 90), 0f, 0);
		// руки: тонкие металлические с круглыми кистями
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.4f, 0.98f, 0f);
			shoulder(g, side, swing, 0.12f);
			pb(g, 0f, -0.09f, 0f, 0.12f, 0.18f, 0.12f, metal, 0.08f, 404 + side);
			g.translate(0f, -0.18f, 0f);
			elbow(g, side);
			pb(g, 0f, -0.09f, 0f, 0.12f, 0.18f, 0.12f, metal, 0.08f, 408 + side);
			pb(g, 0f, -0.24f, 0f, 0.18f, 0.16f, 0.18f, body, 0.08f, 406 + side);
			g.pop();
		}
		// голова: широкая с тёмным визором и большими глазами
		g.push();
		g.translate(0f, 1.18f, 0f);
		head(g, headYaw, headPitch);
		pb(g, 0f, 0.22f, 0f, 0.74f, 0.52f, 0.56f, body, 0.1f, 410);
		pb(g, 0f, 0.5f, 0f, 0.62f, 0.08f, 0.46f, bodyL, 0.08f, 411);
		pb(g, 0f, 0.2f, 0.27f, 0.62f, 0.3f, 0.06f, visor, 0.04f, 412);
		float bl = ((t * 0.7f) % 3.5f) > 3.35f ? 0.25f : 1f; // моргание
		for (int side = -1; side <= 1; side += 2) {
			float ex = side * 0.16f;
			pb(g, ex, 0.2f, 0.31f, 0.2f, 0.22f * bl, 0.04f, white, 0f, 0);
			pb(g, ex + side * 0.0f, 0.2f, 0.34f, 0.09f, 0.12f * bl, 0.03f, black, 0f, 0);
		}
		// лампа и антенна
		pb(g, 0f, 0.58f, 0f, 0.05f, 0.14f, 0.05f, metal, 0.05f, 413);
		pb(g, 0f, 0.7f, 0f, 0.1f, 0.1f, 0.1f, lamp, 0f, 0);
		g.pop();
		g.pop();
	}
}
