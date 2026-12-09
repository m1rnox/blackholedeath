package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * "Скины" Шрека, Йоды и Миньона: настоящие 3D-модели, нарисованные поверх игрока.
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

		float oldAmbient = g.ambient;
		g.ambient = 0.5f;
		g.push();
		g.world(px, py + bob, pz);
		g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
		float hr = -(float) Math.toRadians(headRel);
		float hp = (float) Math.toRadians(pitch);
		switch (Settings.skin) {
			case SHREK -> shrek(g, swing, hr, hp);
			case YODA -> yoda(g, swing, hr, hp, t);
			case MINION -> minion(g, swing, hr, hp, t);
			default -> { }
		}
		g.pop();
		g.ambient = oldAmbient;
	}

	// ------------------------------------------------------------------ помощники

	private static void ell(Gfx g, float x, float y, float z, float rx, float ry, float rz, int c, int st, int sl) {
		g.push();
		g.translate(x, y, z);
		g.sphere(rx, ry, rz, c, st, sl, true);
		g.pop();
	}

	private static void cyl(Gfx g, float x, float y, float z, float r0, float r1, float h, int c, boolean caps) {
		g.push();
		g.translate(x, y, z);
		g.cylinder(r0, r1, h, 20, c, true, caps);
		g.pop();
	}

	private static int rgb(int r, int gg, int b) {
		return Gfx.argb(255, r, gg, b);
	}

	// ------------------------------------------------------------------ Шрек

	private static void shrek(Gfx g, float swing, float headYaw, float headPitch) {
		int skin = rgb(143, 172, 64), skinDark = rgb(112, 140, 50), shirt = rgb(232, 222, 190);
		int vest = rgb(101, 64, 36), pants = rgb(128, 96, 58), shoe = rgb(66, 42, 26);
		int white = rgb(245, 245, 245), black = rgb(18, 18, 18), earIn = rgb(205, 150, 105);

		// ноги и ботинки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.2f, 0.88f, 0f);
			g.rotX(side * swing);
			cyl(g, 0f, -0.88f, 0f, 0.17f, 0.2f, 0.88f, pants, true);
			ell(g, 0f, -0.86f, 0.08f, 0.19f, 0.1f, 0.29f, shoe, 10, 16);
			g.pop();
		}
		// туловище: жилет, рубашка спереди, ремень
		ell(g, 0f, 1.32f, 0f, 0.48f, 0.52f, 0.36f, vest, 18, 28);
		ell(g, 0f, 1.28f, 0.1f, 0.37f, 0.45f, 0.29f, shirt, 16, 24);
		g.push();
		g.translate(0f, 0.98f, 0f);
		g.scale(1f, 1f, 0.78f);
		g.torus(0.42f, 0.05f, 36, 8, rgb(58, 38, 24), true);
		g.pop();
		// руки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.56f, 1.66f, 0f);
			g.rotX(-side * swing);
			g.rotZ(side * 0.1f);
			ell(g, 0f, 0f, 0f, 0.17f, 0.17f, 0.17f, shirt, 10, 16);
			cyl(g, 0f, -0.78f, 0f, 0.14f, 0.17f, 0.78f, shirt, true);
			ell(g, 0f, -0.84f, 0f, 0.16f, 0.17f, 0.16f, skin, 10, 16);
			g.pop();
		}
		// шея и голова
		cyl(g, 0f, 1.72f, 0f, 0.16f, 0.18f, 0.2f, skinDark, true);
		g.push();
		g.translate(0f, 2.02f, 0f);
		g.rotY(headYaw);
		g.rotX(headPitch);
		ell(g, 0f, 0f, 0f, 0.33f, 0.35f, 0.32f, skin, 18, 28);
		ell(g, 0f, -0.12f, 0.05f, 0.3f, 0.2f, 0.28f, skin, 12, 20);
		for (int side = -1; side <= 1; side += 2) {
			// уши-трубы
			g.push();
			g.translate(side * 0.3f, 0.1f, -0.02f);
			g.rotZ(-side * 1.25f);
			g.cylinder(0.11f, 0.05f, 0.36f, 16, skin, true, false);
			g.translate(0f, 0.02f, 0.0f);
			g.cylinder(0.082f, 0.03f, 0.34f, 16, earIn, true, true);
			g.pop();
			// глаза
			g.push();
			g.translate(side * 0.125f, 0.07f, 0.285f);
			g.sphere(0.075f, 0.08f, 0.045f, white, 10, 14, true);
			g.translate(0f, 0f, 0.028f);
			g.sphere(0.036f, 0.042f, 0.02f, black, 8, 12, true);
			g.pop();
			// брови
			g.push();
			g.translate(side * 0.125f, 0.185f, 0.29f);
			g.rotZ(side * -0.28f);
			g.box(0.13f, 0.03f, 0.035f, skinDark, true);
			g.pop();
			// уголки улыбки
			g.push();
			g.translate(side * 0.1f, -0.145f, 0.3f);
			g.rotZ(side * 0.5f);
			g.box(0.07f, 0.018f, 0.02f, black, false);
			g.pop();
		}
		ell(g, 0f, -0.02f, 0.325f, 0.07f, 0.065f, 0.075f, rgb(156, 186, 74), 10, 14);
		g.push();
		g.translate(0f, -0.165f, 0.295f);
		g.box(0.2f, 0.018f, 0.02f, black, false);
		g.pop();
		g.pop();
	}

	// ------------------------------------------------------------------ Йода

	private static void yoda(Gfx g, float swing, float headYaw, float headPitch, float t) {
		int skin = rgb(133, 156, 98), skinDark = rgb(100, 122, 72), robe = rgb(176, 146, 104);
		int robeDark = rgb(122, 94, 62), black = rgb(28, 22, 16), white = rgb(250, 250, 250), hair = rgb(235, 235, 225);

		// мантия
		cyl(g, 0f, 0.04f, 0f, 0.27f, 0.14f, 0.62f, robe, true);
		g.push();
		g.translate(0f, 0.06f, 0f);
		g.torus(0.27f, 0.02f, 32, 6, robeDark, true);
		g.pop();
		g.push();
		g.translate(0f, 0.38f, 0f);
		g.torus(0.17f, 0.028f, 28, 6, robeDark, true);
		g.pop();
		ell(g, 0f, 0.66f, 0f, 0.18f, 0.1f, 0.13f, robe, 10, 16);
		// ступни
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.1f, 0.04f, 0f);
			g.rotX(side * swing * 0.6f);
			ell(g, 0f, 0f, 0.14f, 0.06f, 0.035f, 0.1f, skin, 8, 12);
			g.pop();
		}
		// руки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.16f, 0.64f, 0.02f);
			g.rotX(-side * swing * 0.8f - 0.25f);
			g.rotZ(side * 0.3f);
			cyl(g, 0f, -0.3f, 0f, 0.05f, 0.065f, 0.3f, robe, true);
			ell(g, 0f, -0.31f, 0f, 0.045f, 0.05f, 0.04f, skin, 8, 12);
			g.pop();
		}
		// голова
		g.push();
		g.translate(0f, 0.9f, 0f);
		g.rotY(headYaw);
		g.rotX(headPitch);
		ell(g, 0f, 0f, 0f, 0.2f, 0.19f, 0.19f, skin, 16, 24);
		ell(g, 0f, 0.1f, 0.02f, 0.17f, 0.1f, 0.16f, skin, 10, 16);
		for (int side = -1; side <= 1; side += 2) {
			// длинные уши
			g.push();
			g.translate(side * 0.19f, 0.04f, -0.02f);
			g.rotZ(-side * 1.75f + (float) Math.sin(t * 1.4f) * 0.03f);
			g.cylinder(0.08f, 0.012f, 0.44f, 14, skin, true, false);
			g.translate(0f, 0.02f, 0.02f);
			g.cylinder(0.05f, 0.01f, 0.38f, 12, skinDark, true, false);
			g.pop();
			// большие глаза
			g.push();
			g.translate(side * 0.085f, 0.02f, 0.165f);
			g.sphere(0.058f, 0.062f, 0.03f, black, 10, 14, true);
			g.translate(side * 0.012f, 0.015f, 0.02f);
			g.sphere(0.014f, 0.014f, 0.008f, white, 6, 8, false);
			g.pop();
			// брови-гребни
			g.push();
			g.translate(side * 0.09f, 0.1f, 0.15f);
			g.rotZ(side * -0.35f);
			g.box(0.1f, 0.022f, 0.04f, skinDark, true);
			g.pop();
		}
		g.push();
		g.translate(0f, -0.04f, 0.185f);
		g.sphere(0.022f, 0.02f, 0.02f, skinDark, 6, 8, true);
		g.pop();
		g.push();
		g.translate(0f, -0.1f, 0.165f);
		g.box(0.09f, 0.012f, 0.02f, skinDark, false);
		g.pop();
		// морщины на лбу
		for (int i = 0; i < 2; i++) {
			g.push();
			g.translate(0f, 0.12f + i * 0.03f, 0.165f);
			g.box(0.13f - i * 0.03f, 0.008f, 0.012f, skinDark, false);
			g.pop();
		}
		// редкие волосы
		for (int i = -1; i <= 1; i++) {
			g.tube(Gfx.p(i * 0.04f, 0.18f, 0f), Gfx.p(i * 0.07f, 0.3f, -0.03f), 0.005f, 0.002f, 4, hair, false);
		}
		g.pop();
	}

	// ------------------------------------------------------------------ Миньон

	private static void minion(Gfx g, float swing, float headYaw, float headPitch, float t) {
		int yellow = rgb(250, 208, 40), blue = rgb(52, 92, 168), blueDark = rgb(36, 66, 130);
		int black = rgb(20, 20, 22), gray = rgb(150, 152, 158), white = rgb(250, 250, 250), brown = rgb(108, 68, 38);

		// ноги и ботинки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.1f, 0.2f, 0f);
			g.rotX(side * swing);
			cyl(g, 0f, -0.18f, 0f, 0.07f, 0.075f, 0.18f, blue, true);
			ell(g, 0f, -0.19f, 0.045f, 0.09f, 0.05f, 0.14f, black, 8, 12);
			g.pop();
		}
		// капсула тела и комбинезон
		cyl(g, 0f, 0.28f, 0f, 0.27f, 0.27f, 0.62f, yellow, false);
		ell(g, 0f, 0.9f, 0f, 0.27f, 0.27f, 0.27f, yellow, 16, 26);
		cyl(g, 0f, 0.2f, 0f, 0.268f, 0.278f, 0.38f, blue, false);
		ell(g, 0f, 0.2f, 0f, 0.268f, 0.2f, 0.268f, blue, 12, 22);
		g.push();
		g.translate(0f, 0.58f, 0f);
		g.torus(0.276f, 0.02f, 32, 6, blueDark, true);
		g.pop();
		// лямки и карман
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.14f, 0.74f, 0.24f);
			g.rotX(-0.18f);
			g.box(0.06f, 0.34f, 0.025f, blue, true);
			g.pop();
		}
		g.push();
		g.translate(0f, 0.42f, 0.272f);
		g.box(0.15f, 0.13f, 0.02f, blueDark, true);
		g.pop();
		// руки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.27f, 0.62f, 0f);
			g.rotX(-side * swing);
			g.rotZ(side * 0.4f);
			cyl(g, 0f, -0.28f, 0f, 0.035f, 0.042f, 0.28f, yellow, true);
			ell(g, 0f, -0.3f, 0f, 0.065f, 0.065f, 0.06f, black, 8, 12);
			g.pop();
		}
		// голова (поворачивается): очки, волосы, рот
		g.push();
		g.translate(0f, 0.93f, 0f);
		g.rotY(headYaw);
		g.rotX(headPitch);
		g.torus(0.275f, 0.024f, 40, 8, black, true);
		g.push();
		g.translate(0f, 0f, 0.235f);
		g.rotX(Gfx.PI / 2f);
		g.cylinder(0.15f, 0.15f, 0.07f, 28, gray, true, true);
		g.translate(0f, 0.062f, 0f);
		g.sphere(0.118f, 0.02f, 0.118f, white, 12, 20, true);
		g.translate(0f, 0.012f, 0f);
		g.sphere(0.058f, 0.014f, 0.058f, brown, 10, 16, true);
		g.translate(0f, 0.01f, 0f);
		g.sphere(0.028f, 0.01f, 0.028f, black, 8, 12, true);
		g.pop();
		for (int i = -2; i <= 2; i++) {
			g.tube(Gfx.p(i * 0.03f, 0.26f, 0f), Gfx.p(i * 0.07f, 0.4f + (i % 2) * 0.02f, -0.02f * i), 0.007f, 0.003f, 4, black, false);
		}
		g.push();
		g.translate(0f, -0.2f, 0.262f);
		g.box(0.1f, 0.016f, 0.015f, black, false);
		g.pop();
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.055f, -0.19f, 0.258f);
			g.rotZ(side * 0.5f);
			g.box(0.04f, 0.014f, 0.015f, black, false);
			g.pop();
		}
		g.pop();
	}
}
