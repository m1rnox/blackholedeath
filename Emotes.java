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
		if (Settings.vanilla) {
			keyDown = false;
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
			} else {
				// курсор остался в центре (клавишу B просто нажали и отпустили): остановить эмоцию
				stop(mc);
			}
		}
		if (playing >= 0) {
			// остановка только приседанием (двигаться и прыгать во время танца можно)
			if (mc.player.isShiftKeyDown() && now - startMs > 350) {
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
		if (hov >= 0) {
			String title = NAMES[hov];
			g.text(mc.font, title, cx - mc.font.width(title) / 2, cy - 4, Neon.CYAN, true);
		} else {
			// центр колеса: «остановить эмоцию»
			String s = l.length == 0 ? "Нет эмоций (клавиша I)" : "Остановить эмоцию";
			int w = mc.font.width(s) + 18, h = 26;
			int red = 0xFFFF4060;
			Neon.panel(g, cx - w / 2, cy - h / 2, w, h, red);
			g.fill(cx - w / 2 + 2, cy - h / 2 + 2, cx + w / 2 - 2, cy + h / 2 - 2, Neon.withAlpha(red, playing >= 0 ? 90 : 40));
			g.text(mc.font, s, cx - mc.font.width(s) / 2, cy - 4, 0xFFFFFFFF, true);
		}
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

	/**
	 * Текущая поза (радианы): 0 высота тела, 1 поворот, 2 наклон вперёд, 3 наклон вбок, 4/5/6 голова (поворот, наклон вбок, вверх-вниз),
	 * 7 и 8: левая рука (вперёд-назад, в сторону), 9 и 10: правая, 11 и 12: левая нога, 13 и 14: правая,
	 * 15 и 16: сгиб локтя левой и правой руки.
	 */
	static final float[] P = new float[17];
	/** Игрок сейчас идёт: ноги работают как при ходьбе, а не танцуют. */
	static boolean walking = false;

	private static final int SKIN = 0xFFE8B98A, SHIRT = 0xFF2FB6E6, PANTS = 0xFF3B3F9E, SHOE = 0xFF2A2A30, HAIR = 0xFF4A2E1C;

	/** Считает позу на момент now. Вызывать перед рисованием, только если active(). */
	static void prepare(long now) {
		pose(playing, (now - startMs) * 0.001f, P);
		walking = Tracker.amp(now) > 0.25f;
		if (walking) {
			P[0] *= 0.5f;
		}
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		// со своим скином (Шрек и т.д.) танцует он, см. SkinModels; здесь только обычный человечек
		if (playing < 0 || Settings.skin != Settings.Skin.NONE || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		float a = Tracker.alpha(now);
		double px = Tracker.PLAYER.x(a), py = Tracker.PLAYER.y(a), pz = Tracker.PLAYER.z(a);
		double dx = cam.x - px, dy = cam.y - (py + 1.6), dz = cam.z - pz;
		if (dx * dx + dy * dy + dz * dz < 1.1 * 1.1) {
			return;
		}
		prepare(now);
		float swing = (float) Math.sin(Tracker.phase(now)) * Tracker.amp(now) * 0.8f;
		float oldAmbient = g.ambient;
		g.ambient = 0.6f;
		g.push();
		g.world(px, py + P[0], pz);
		g.rotY(-(float) Math.toRadians(Tracker.bodyYaw) + P[1]);
		bodyLean(g);
		SkinModels.cellFor(Settings.detail());
		SkinModels.soft = false;   // обычный игрок остаётся «майнкрафтовским», кубическим
		humanoid(g, swing);
		SkinModels.soft = true;
		g.pop();
		g.ambient = oldAmbient;
	}

	/** Наклон корпуса вокруг бёдер. */
	static void bodyLean(Gfx g) {
		g.translate(0f, 0.9f, 0f);
		g.rotX(P[2]);
		g.rotZ(P[3]);
		g.translate(0f, -0.9f, 0f);
	}

	private static void humanoid(Gfx g, float swing) {
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.125f, 0.75f, 0f);
			SkinModels.leg(g, side, swing);
			SkinModels.pb(g, 0f, -0.375f, 0f, 0.25f, 0.75f, 0.25f, PANTS, 0.08f, 300 + side);
			SkinModels.pb(g, 0f, -0.7f, 0.03f, 0.27f, 0.1f, 0.3f, SHOE, 0.05f, 310 + side);
			g.pop();
		}
		SkinModels.pb(g, 0f, 1.125f, 0f, 0.5f, 0.75f, 0.25f, SHIRT, 0.08f, 320);
		for (int side = -1; side <= 1; side += 2) {
			g.push();
			g.translate(side * 0.375f, 1.45f, 0f);
			SkinModels.shoulder(g, side, swing, 0f);
			SkinModels.pb(g, 0f, -0.15f, 0f, 0.25f, 0.3f, 0.25f, SHIRT, 0.08f, 330 + side);
			g.translate(0f, -0.3f, 0f);
			SkinModels.elbow(g, side);
			SkinModels.pb(g, 0f, -0.1f, 0f, 0.25f, 0.2f, 0.25f, SHIRT, 0.08f, 332 + side);
			SkinModels.pb(g, 0f, -0.27f, 0f, 0.25f, 0.14f, 0.25f, SKIN, 0.06f, 340 + side);
			g.pop();
		}
		g.push();
		g.translate(0f, 1.5f, 0f);
		SkinModels.head(g, 0f, 0f);
		SkinModels.pb(g, 0f, 0.25f, 0f, 0.5f, 0.5f, 0.5f, SKIN, 0.06f, 350);
		SkinModels.pb(g, 0f, 0.46f, -0.02f, 0.52f, 0.1f, 0.52f, HAIR, 0.08f, 351);
		SkinModels.pb(g, -0.12f, 0.28f, 0.255f, 0.08f, 0.08f, 0.02f, 0xFF1A1A1A, 0f, 0);
		SkinModels.pb(g, 0.12f, 0.28f, 0.255f, 0.08f, 0.08f, 0.02f, 0xFF1A1A1A, 0f, 0);
		SkinModels.pb(g, 0f, 0.12f, 0.255f, 0.14f, 0.03f, 0.02f, 0xFF8A3B2B, 0f, 0);
		g.pop();
	}

	private static float cl(float v) {
		return v < 0f ? 0f : v > 1f ? 1f : v;
	}

	private static float sm(float v) {
		v = cl(v);
		return v * v * (3f - 2f * v);
	}

	private static void arm(float[] P, int side, float rx, float out, float bend) {
		int o = side < 0 ? 7 : 9;
		P[o] = rx;
		P[o + 1] = out;
		P[side < 0 ? 15 : 16] = bend;
	}

	private static void leg(float[] P, int side, float rx, float out) {
		int o = side < 0 ? 11 : 13;
		P[o] = rx;
		P[o + 1] = out;
	}

	/**
	 * Позы по мотивам настоящих эмоций Fortnite. Рука: rx вперёд (минус) или назад (плюс), out в сторону от тела,
	 * bend сгиб в локте. Ноги: rx шаг, out в сторону. Время t в секундах.
	 */
	private static void pose(int id, float t, float[] P) {
		java.util.Arrays.fill(P, 0f);
		final float TAU = 6.2832f;
		for (int side = -1; side <= 1; side += 2) {
			arm(P, side, 0.05f, 0.12f, 0.15f);
		}
		switch (id) {
			case 0 -> { // Take the L: рука буквой L у лба, вторая на поясе, раскачка и пружинка
				float w = t * TAU * 0.8f;
				float s = Gfx.fsin(w), m = sm(0.5f + 0.5f * Gfx.fsin(w * 0.5f) * 3f); // смена рук раз в ~2.5 с
				// правая рука к лбу, левая на пояс (затем наоборот)
				arm(P, 1, lerp(-2.4f, 0.25f, m), lerp(0.35f, 0.85f, m), lerp(2.3f, 1.9f, m));
				arm(P, -1, lerp(0.25f, -2.4f, m), lerp(0.85f, 0.35f, m), lerp(1.9f, 2.3f, m));
				P[3] = s * 0.12f;
				P[5] = -s * 0.2f;
				P[4] = s * 0.18f;
				P[0] = -Math.abs(Gfx.fsin(w)) * 0.07f - 0.03f;
				leg(P, -1, 0f, 0.14f + 0.12f * Math.max(0f, s));
				leg(P, 1, 0f, 0.14f + 0.12f * Math.max(0f, -s));
				P[1] = s * 0.15f;
			}
			case 1 -> { // Boogie Down: диско-пампинг руками, бёдра и колени в ритм
				float w = t * TAU * 1.8f;
				float s = Gfx.fsin(w);
				arm(P, -1, -1.35f - 0.95f * s, 0.35f, 1.2f - 0.5f * s);
				arm(P, 1, -1.35f + 0.95f * s, 0.35f, 1.2f + 0.5f * s);
				P[0] = -0.05f - Math.abs(Gfx.fsin(w)) * 0.1f;
				P[3] = s * 0.1f;
				P[1] = s * 0.32f;
				P[4] = -s * 0.25f;
				P[6] = -0.1f;
				leg(P, -1, -0.15f - 0.25f * Math.max(0f, s), 0.2f);
				leg(P, 1, -0.15f + 0.25f * Math.min(0f, s), 0.2f);
			}
			case 2 -> { // Laugh It Up: согнулся, держится за живот, трясётся от смеха, голова назад
				float w = t * TAU * 4.2f;
				float s = Gfx.fsin(w);
				float sw = Gfx.fsin(t * TAU * 0.5f);
				arm(P, -1, -1.0f, 0.1f, 1.7f);
				arm(P, 1, -1.0f, 0.1f, 1.7f);
				P[2] = 0.32f + s * 0.07f;
				P[6] = -0.55f + s * 0.1f;
				P[0] = -0.1f - Math.abs(s) * 0.04f;
				P[3] = sw * 0.12f;
				leg(P, -1, -0.3f, 0.12f);
				leg(P, 1, -0.3f + Math.max(0f, Gfx.fsin(t * TAU * 1.0f)) * 0.5f, 0.12f);
			}
			case 3 -> { // Get Griddy: руки машут в стороны попеременно, быстрая работа ногами
				float w = t * TAU * 2.0f;
				float s = Gfx.fsin(w), c = Gfx.fcos(w);
				arm(P, -1, -0.15f + 0.65f * s, 0.95f + 0.3f * c, 0.45f);
				arm(P, 1, -0.15f - 0.65f * s, 0.95f - 0.3f * c, 0.45f);
				P[0] = -0.1f - Math.abs(s) * 0.05f;
				P[1] = s * 0.35f;
				P[3] = c * 0.07f;
				leg(P, -1, -0.45f * Math.max(0f, s) - 0.1f, 0.2f + 0.35f * Math.max(0f, c));
				leg(P, 1, -0.45f * Math.max(0f, -s) - 0.1f, 0.2f + 0.35f * Math.max(0f, -c));
			}
			case 4 -> { // Floss: бёдра влево-вправо, прямые руки качаются в противоположную сторону
				float w = t * TAU * 2.6f;
				float s = Gfx.fsin(w);
				arm(P, -1, 0.55f * s, 0.35f + 0.85f * s, 0.1f);
				arm(P, 1, -0.55f * s, 0.35f - 0.85f * s, 0.1f);
				P[3] = -s * 0.18f;
				P[1] = s * 0.3f;
				P[0] = -0.1f;
				P[4] = -s * 0.2f;
				leg(P, -1, -0.1f, -s * 0.18f + 0.05f);
				leg(P, 1, -0.1f, s * 0.18f + 0.05f);
			}
			case 5 -> { // Orange Justice: руки-локти ходят вперёд-назад, ноги крутятся "в твисте"
				float w = t * TAU * 2.0f;
				float s = Gfx.fsin(w), c = Gfx.fcos(w);
				arm(P, -1, -0.9f + 0.8f * s, 0.35f, 1.5f);
				arm(P, 1, -0.9f - 0.8f * s, 0.35f, 1.5f);
				P[1] = s * 0.55f;
				P[0] = -0.08f - Math.abs(c) * 0.06f;
				P[3] = c * 0.06f;
				leg(P, -1, -0.15f, 0.2f + 0.3f * Math.max(0f, c));
				leg(P, 1, -0.15f, 0.2f + 0.3f * Math.max(0f, -c));
			}
			case 6 -> { // Dab: голова в локоть, вторая рука вытянута по диагонали вверх
				float tau = t % 3.0f;
				float k = sm(tau / 0.18f) * (1f - sm((tau - 2.5f) / 0.45f));
				arm(P, 1, lerp(0.05f, -1.45f, k), lerp(0.12f, -0.35f, k), lerp(0.15f, 2.55f, k));
				arm(P, -1, lerp(0.05f, -0.25f, k), lerp(0.12f, 2.35f, k), lerp(0.15f, 0.05f, k));
				P[4] = -0.55f * k;
				P[6] = 0.45f * k;
				P[5] = 0.25f * k;
				P[2] = 0.18f * k;
				P[3] = 0.08f * k;
				P[0] = -0.04f * k;
				leg(P, -1, 0f, 0.1f);
				leg(P, 1, 0f, 0.1f);
			}
			default -> { // Default Dance: руки по очереди вверх, бёдра качаются, в конце круг
				float w = t * TAU * 1.0f;
				float s = Gfx.fsin(w * 2f);
				float up = Math.max(0f, s), up2 = Math.max(0f, -s);
				arm(P, -1, -0.3f - 2.3f * up, 0.4f, 0.5f + 1.3f * up);
				arm(P, 1, -0.3f - 2.3f * up2, 0.4f, 0.5f + 1.3f * up2);
				P[3] = s * 0.14f;
				P[0] = -0.06f - Math.abs(s) * 0.08f;
				float tau = t % 4.0f;
				P[1] = TAU * sm((tau - 3.1f) / 0.9f) + Gfx.fsin(w) * 0.2f;
				leg(P, -1, -0.1f - 0.3f * up, 0.15f + 0.2f * up2);
				leg(P, 1, -0.1f - 0.3f * up2, 0.15f + 0.2f * up);
			}
		}
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
