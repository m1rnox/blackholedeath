package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/** Эмоции: зажмите B, выберите танец движением мыши, отпустите B - ваш персонаж станцует (видно в режиме F5). */
final class Emotes {
	static final String[] NAMES = {
		"Take the L", "Boogie Down", "Laugh It Up", "Get Griddy", "Floss", "Orange Justice", "Dab", "Default Dance"
	};

	private static boolean wheel = false;
	private static float vx = 0f, vy = 0f;
	private static float lockYaw = 0f, lockPitch = 0f;
	private static int playing = -1;
	private static long startMs = 0;
	private static long startedTick = 0;
	private static boolean wasInvisible = false;
	private static boolean hid = false;

	private Emotes() { }

	static boolean enabled(int i) {
		return (Settings.emoteMask & (1 << i)) != 0;
	}

	static void reset() {
		wheel = false;
		stop(Minecraft.getInstance());
	}

	/** Индексы включённых эмоций. */
	private static int[] list() {
		int n = 0;
		for (int i = 0; i < NAMES.length; i++) {
			if (enabled(i)) {
				n++;
			}
		}
		int[] r = new int[n];
		n = 0;
		for (int i = 0; i < NAMES.length; i++) {
			if (enabled(i)) {
				r[n++] = i;
			}
		}
		return r;
	}

	private static int hovered() {
		int[] l = list();
		if (l.length == 0 || vx * vx + vy * vy < 0.12f * 0.12f) {
			return -1;
		}
		double ang = Math.atan2(vx, -vy); // 0 = вверх, по часовой
		if (ang < 0) {
			ang += Math.PI * 2;
		}
		int k = (int) Math.round(ang / (Math.PI * 2) * l.length) % l.length;
		return l[k];
	}

	static void tick(Minecraft mc, boolean keyDown, long now) {
		if (mc.player == null) {
			return;
		}
		if (keyDown && mc.screen == null) {
			if (!wheel) {
				wheel = true;
				vx = 0f;
				vy = 0f;
				lockYaw = mc.player.getYRot();
				lockPitch = mc.player.getXRot();
			} else {
				float dy = mc.player.getYRot() - lockYaw;
				float dp = mc.player.getXRot() - lockPitch;
				vx = clamp(vx + dy / 90f, 1f);
				vy = clamp(vy + dp / 90f, 1f);
				mc.player.setYRot(lockYaw);
				mc.player.setXRot(lockPitch);
			}
		} else if (wheel) {
			wheel = false;
			int h = hovered();
			if (h >= 0) {
				playing = h;
				startMs = now;
			} else if (vx * vx + vy * vy > 0.12f * 0.12f || list().length == 0) {
				stop(mc);
			}
		}
		if (playing >= 0) {
			// остановка: ходьба, прыжок, приседание
			boolean moved = Tracker.amp(now) > 0.25f || !mc.player.onGround() || mc.player.isShiftKeyDown();
			if (moved && now - startMs > 350) {
				stop(mc);
				return;
			}
			if (Settings.skin == Settings.Skin.NONE) {
				mc.player.setInvisible(true);
				hid = true;
			}
		}
	}

	private static float clamp(float v, float m) {
		return Math.max(-m, Math.min(m, v));
	}

	private static void stop(Minecraft mc) {
		playing = -1;
		if (hid && mc != null && mc.player != null) {
			if (Settings.skin == Settings.Skin.NONE) {
				mc.player.setInvisible(false);
			}
		}
		hid = false;
	}

	static boolean active() {
		return playing >= 0;
	}

	// ------------------------------------------------------------------ колесо на экране

	static void extract(GuiGraphicsExtractor g, Minecraft mc) {
		if (!wheel) {
			return;
		}
		int[] l = list();
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		int R = Math.min(g.guiHeight() / 3, 120);
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x70040A10);
		int hov = hovered();
		String title = hov >= 0 ? NAMES[hov] : (l.length == 0 ? "Нет эмоций (включите в настройках, клавиша I)" : "Выберите эмоцию");
		int tw = mc.font.width(title);
		g.text(mc.font, title, cx - tw / 2, cy - 4, hov >= 0 ? Neon.CYAN : Neon.DIM, true);
		for (int k = 0; k < l.length; k++) {
			double ang = k * Math.PI * 2 / l.length;
			int ex = cx + (int) Math.round(Math.sin(ang) * R), ey = cy - (int) Math.round(Math.cos(ang) * R);
			String s = NAMES[l[k]];
			int w = mc.font.width(s) + 18, h = 24;
			boolean on = l[k] == hov;
			Neon.panel(g, ex - w / 2, ey - h / 2, w, h, on ? Neon.CYAN : Neon.PURPLE);
			if (on) {
				g.fill(ex - w / 2 + 2, ey - h / 2 + 2, ex + w / 2 - 2, ey + h / 2 - 2, Neon.withAlpha(Neon.CYAN, 70));
			}
			g.text(mc.font, s, ex - mc.font.width(s) / 2, ey - 4, on ? 0xFFFFFFFF : Neon.TEXT, true);
		}
		// виртуальный курсор
		int px = cx + Math.round(vx * R * 0.55f), py = cy + Math.round(vy * R * 0.55f);
		g.fill(px - 3, py - 3, px + 3, py + 3, Neon.MAGENTA);
		g.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFFFFF);
	}

	// ------------------------------------------------------------------ танцор

	private static final int SKIN = 0xFFE8B98A, SHIRT = 0xFF2FB6E6, PANTS = 0xFF3B3F9E, SHOE = 0xFF2A2A30, HAIR = 0xFF4A2E1C;

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (playing < 0 || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		float a = Tracker.alpha(now);
		double px = Tracker.PLAYER.x(a), py = Tracker.PLAYER.y(a), pz = Tracker.PLAYER.z(a);
		double dx = cam.x - px, dy = cam.y - (py + 1.6), dz = cam.z - pz;
		if (dx * dx + dy * dy + dz * dz < 1.1 * 1.1) {
			return;
		}
		float t = (now - startMs) * 0.001f;
		float[] P = new float[16];
		pose(playing, t, P);
		// P: 0 bodyY, 1 spinY, 2 leanX, 3 leanZ, 4 headY, 5 headZ, 6 headX,
		//    7 aX, 8 aZ, 9 bX, 10 bZ (руки: левая a, правая b), 11 lX, 12 lZ, 13 rX, 14 rZ, 15 elbowL/R смешанно (не используется)
		float oldAmbient = g.ambient;
		g.ambient = 0.6f;
		float yaw = -(float) Math.toRadians(Tracker.bodyYaw);
		g.push();
		g.world(px, py + P[0], pz);
		g.rotY(yaw + P[1]);
		g.rotX(P[2]);
		g.rotZ(P[3]);
		SkinModels.cellFor(Settings.detail());
		humanoid(g, P);
		g.pop();
		g.ambient = oldAmbient;
	}

	private static void humanoid(Gfx g, float[] P) {
		// ноги
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.125f, 0.75f, 0f);
			g.rotX(side < 0 ? P[11] : P[13]);
			g.rotZ(side < 0 ? P[12] : P[14]);
			SkinModels.pb(g, 0f, -0.375f, 0f, 0.25f, 0.75f, 0.25f, PANTS, 0.08f, 300 + side);
			SkinModels.pb(g, 0f, -0.7f, 0.03f, 0.27f, 0.1f, 0.3f, SHOE, 0.05f, 310 + side);
			g.pop();
		}
		// туловище
		SkinModels.pb(g, 0f, 1.125f, 0f, 0.5f, 0.75f, 0.25f, SHIRT, 0.08f, 320);
		// руки
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.375f, 1.45f, 0f);
			g.rotX(side < 0 ? P[7] : P[9]);
			g.rotZ(side < 0 ? P[8] : P[10]);
			SkinModels.pb(g, 0f, -0.3f, 0f, 0.25f, 0.75f, 0.25f, SHIRT, 0.08f, 330 + side);
			SkinModels.pb(g, 0f, -0.62f, 0f, 0.25f, 0.18f, 0.25f, SKIN, 0.06f, 340 + side);
			g.pop();
		}
		// голова
		g.push();
		g.translate(0f, 1.5f, 0f);
		g.rotY(P[4]);
		g.rotZ(P[5]);
		g.rotX(P[6]);
		SkinModels.pb(g, 0f, 0.25f, 0f, 0.5f, 0.5f, 0.5f, SKIN, 0.06f, 350);
		SkinModels.pb(g, 0f, 0.46f, -0.02f, 0.52f, 0.1f, 0.52f, HAIR, 0.08f, 351);
		SkinModels.pb(g, -0.12f, 0.28f, 0.255f, 0.08f, 0.08f, 0.02f, 0xFF1A1A1A, 0f, 0);
		SkinModels.pb(g, 0.12f, 0.28f, 0.255f, 0.08f, 0.08f, 0.02f, 0xFF1A1A1A, 0f, 0);
		SkinModels.pb(g, 0f, 0.12f, 0.255f, 0.14f, 0.03f, 0.02f, 0xFF8A3B2B, 0f, 0);
		g.pop();
	}

	/** Углы в радианах. Рука висит вниз при углах 0; rotX вперёд-назад, rotZ в стороны (для правой руки знак -). */
	private static void pose(int id, float t, float[] P) {
		java.util.Arrays.fill(P, 0f);
		float w = t * 6.2832f;
		float s1 = Gfx.fsin(w * 1.0f), s2 = Gfx.fsin(w * 2.0f), c1 = Gfx.fcos(w * 1.0f);
		switch (id) {
			case 0 -> { // Take the L: пальцы буквой L на лбу, покачивание головой и корпусом
				P[7] = -2.6f; P[8] = 0.25f; // левая рука вверх к голове
				P[9] = -2.6f; P[10] = -0.25f;
				P[3] = Gfx.fsin(w * 1.0f) * 0.12f;
				P[5] = Gfx.fsin(w * 1.0f) * 0.25f;
				P[4] = Gfx.fsin(w * 0.5f) * 0.25f;
				P[0] = Math.abs(s2) * 0.04f;
				P[11] = s1 * 0.25f; P[13] = -s1 * 0.25f;
			}
			case 1 -> { // Boogie Down: покачивание бёдрами, руки вверх-вниз
				P[0] = Math.abs(s1) * 0.08f;
				P[3] = s1 * 0.14f;
				P[1] = s1 * 0.3f;
				P[7] = -1.2f + s2 * 0.9f; P[8] = 0.4f;
				P[9] = -1.2f - s2 * 0.9f; P[10] = -0.4f;
				P[11] = 0.15f + s1 * 0.2f; P[13] = -0.15f - s1 * 0.2f;
				P[4] = s1 * 0.25f;
			}
			case 2 -> { // Laugh It Up: руки на животе, откидывается назад, трясётся
				P[2] = -0.25f + Gfx.fsin(w * 3.0f) * 0.1f;
				P[6] = -0.5f;
				P[7] = -1.0f; P[8] = -0.35f;
				P[9] = -1.0f; P[10] = 0.35f;
				P[0] = Math.abs(Gfx.fsin(w * 3.0f)) * 0.05f;
				P[11] = -0.2f; P[13] = 0.2f;
			}
			case 3 -> { // Get Griddy: руки в стороны, быстрый шаг
				P[8] = 1.35f + s2 * 0.1f; P[10] = -1.35f - s2 * 0.1f;
				P[7] = s1 * 0.5f; P[9] = -s1 * 0.5f;
				P[11] = s2 * 0.5f; P[13] = -s2 * 0.5f;
				P[12] = 0.1f + s1 * 0.1f; P[14] = -0.1f - s1 * 0.1f;
				P[0] = Math.abs(s2) * 0.06f;
				P[1] = s1 * 0.4f;
			}
			case 4 -> { // Floss: бёдра влево-вправо, руки в противоположную сторону
				float sw = Gfx.fsin(w * 1.5f);
				P[3] = sw * 0.18f;
				P[8] = -sw * 0.9f + 0.1f; P[7] = -0.5f;
				P[10] = -sw * 0.9f - 0.1f; P[9] = -0.5f;
				P[1] = sw * 0.35f;
				P[12] = sw * 0.12f; P[14] = sw * 0.12f;
			}
			case 5 -> { // Orange Justice: руки машут, ноги крутятся
				P[7] = -1.3f + s1 * 0.9f; P[8] = 0.3f;
				P[9] = -1.3f - s1 * 0.9f; P[10] = -0.3f;
				P[11] = s2 * 0.5f; P[13] = -s2 * 0.5f;
				P[12] = s1 * 0.25f; P[14] = s1 * 0.25f;
				P[1] = s1 * 0.6f;
				P[0] = Math.abs(s2) * 0.05f;
			}
			case 6 -> { // Dab: голова в локоть, вторая рука вперёд-вверх
				float k = Gfx.smooth(Math.min(1f, w / 2f));
				P[7] = -2.9f * k; P[8] = 0.5f * k;
				P[9] = -1.1f * k; P[10] = -1.2f * k;
				P[6] = 0.35f * k;
				P[4] = -0.5f * k;
				P[2] = 0.15f * k;
				P[0] = 0f;
			}
			default -> { // Default Dance: руки качаются вверх-вниз, наклоны
				P[7] = -1.8f * Math.max(0f, s1) - 0.2f; P[8] = 0.3f;
				P[9] = -1.8f * Math.max(0f, -s1) - 0.2f; P[10] = -0.3f;
				P[3] = s1 * 0.15f;
				P[0] = Math.abs(Gfx.fsin(w * 1.0f)) * 0.1f;
				P[11] = c1 * 0.3f; P[13] = -c1 * 0.3f;
				P[1] = Gfx.fsin(w * 0.5f) * 0.5f;
			}
		}
	}
}
