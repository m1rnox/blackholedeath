package com.blackholedeath;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Вкладка «Дождь»: гроза целиком на стороне клиента (сервер и погода в мире не меняются).
 * Когда дождь включён, за ~7 секунд: темнеет, собираются тучи, идут капли, играет шум дождя. Время от времени бьют большие молнии:
 * вспышка освещает мир, тучи подсвечиваются, а гром вырезан из записи, и моменты вспышек взяты из самой записи (всплески громкости).
 * Небо закрывает купол, поверх него несколько слоёв туч разной высоты и размера (огромные, плотные, с рельефом снизу), потом молнии и капли.
 * Всё рисуется лентами треугольников: тучи и купол строками сетки, молнии лентами вдоль разряда, поэтому вершин в 4–6 раз меньше, чем
 * при рисовании по одному треугольнику. Сетка туч считается ~15 раз в секунду и хранится в мире, крыши под каплями кэшируются, а
 * авто-оптимизация сама снижает число капель и слоёв, если FPS проседает.
 */
final class RainFx {
	private RainFx() { }

	// ------------------------------------------------------------------ данные звука (найдены по записи грома)

	/** Для каждого из 9 раскатов: пары (секунда от начала записи, сила 0..1) — удары, на которые приходятся вспышки. */
	private static final float[][] PULSES = {
		{0.08f, 0.82f, 0.31f, 1.00f, 0.55f, 0.61f, 0.86f, 0.64f, 1.14f, 0.67f},
		{0.06f, 0.97f, 0.41f, 0.69f, 0.75f, 0.56f, 0.92f, 1.00f, 1.11f, 0.56f},
		{0.03f, 1.00f, 0.22f, 1.00f, 0.80f, 0.62f, 1.06f, 0.56f},
		{0.03f, 1.00f, 0.13f, 0.91f, 0.34f, 0.88f, 0.52f, 1.00f, 0.70f, 0.66f},
		{0.03f, 1.00f, 0.16f, 1.00f, 0.49f, 0.80f, 0.95f, 0.51f},
		{0.03f, 1.00f, 0.09f, 0.82f, 0.47f, 1.00f, 0.76f, 0.65f, 1.28f, 0.91f},
		{0.08f, 1.00f, 1.01f, 0.51f, 1.28f, 0.65f},
		{0.03f, 1.00f, 0.42f, 0.80f, 0.65f, 1.00f, 0.82f, 0.75f, 1.14f, 0.70f},
		{0.04f, 0.54f, 0.21f, 0.82f, 0.78f, 0.73f, 0.94f, 0.84f, 1.10f, 1.00f},
	};
	/** Длина клипов дождя (с): 1,5 с в начале и в конце — плавные края, следующий клип стартует на 1,5 с раньше конца. */
	private static final float[] RAIN_LEN = {6.0f, 6.0f, 6.0f, 5.8f};
	private static final float FADE = 1.5f;

	/** Звук запускается сразу, а игра начинает его проигрывать с небольшим запозданием: вспышку чуть сдвигаем. */
	private static final long LATENCY_MS = 70L;
	private static final float CLOUD_H = 46f;

	private static final float[] DARK = {0.30f, 0.42f, 0.54f};
	private static final float[] FLASH = {0.60f, 0.85f, 1.00f};
	private static final float[] CL_THR = {1f, 0.50f, 0.34f, 0.26f};
	private static final float[] DROP_K = {0f, 0.42f, 0.72f, 1.00f};
	private static final int[] FREQ_LO = {26, 13, 6};
	private static final int[] FREQ_HI = {52, 30, 14};

	// ------------------------------------------------------------------ окружение (игра или проверка)

	/** Всё, что нужно от игры: положение, небо над головой и воспроизведение звука. В проверках подменяется. */
	interface Env {
		boolean active();

		double eyeX();

		double eyeY();

		double eyeZ();

		/** Куда смотрит игрок в плоскости XZ (радианы, atan2(z, x)). */
		float lookYaw();

		/** Открыто ли небо в этой точке мира. */
		boolean open(double x, double y, double z);

		boolean openPlayer();

		/** Дневной свет 0..1. */
		float day();

		/** Высота первого свободного блока над крышей в колонке (как у настоящего дождя: по карте высот). Для проверок считается через open(). */
		default int roof(int bx, int bz) {
			int y = 320;
			while (y > -64 && open(bx + 0.5, y - 1, bz + 0.5)) {
				y--;
			}
			return y;
		}

		/** Настоящая вспышка света в мире (как у ванильной молнии), на ticks тиков. В проверках ничего не делает. */
		default void skyFlash(int ticks) {
		}

		/** Дальность прорисовки в блоках. */
		default int renderBlocks() {
			return 192;
		}

		/** kind: 0 гром, 1 дальний гром, 2 дождь. */
		void play(int kind, int idx, float vol, float pitch);
	}

	private static final class McEnv implements Env {
		private Minecraft mc;
		private Vec3 eye;

		@Override
		public boolean active() {
			mc = Minecraft.getInstance();
			if (mc == null || mc.level == null || mc.player == null) {
				return false;
			}
			SkyEnv.update(mc, System.nanoTime() / 1_000_000L);
			eye = mc.player.getEyePosition();
			return SkyEnv.dimId == 0;
		}

		@Override
		public double eyeX() {
			return eye.x;
		}

		@Override
		public double eyeY() {
			return eye.y;
		}

		@Override
		public double eyeZ() {
			return eye.z;
		}

		@Override
		public float lookYaw() {
			Vec3 l = mc.player.getLookAngle();
			return (float) Math.atan2(l.z, l.x);
		}

		@Override
		public boolean open(double x, double y, double z) {
			return mc.level.canSeeSky(BlockPos.containing(x, y, z));
		}

		@Override
		public boolean openPlayer() {
			return mc.level.canSeeSky(mc.player.blockPosition());
		}

		@Override
		public float day() {
			return Math.max(0f, Math.min(1f, SkyEnv.sunI * 1.15f));
		}

		@Override
		public int roof(int bx, int bz) {
			return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
		}

		@Override
		public void skyFlash(int ticks) {
			try {
				mc.level.setSkyFlashTime(ticks);
			} catch (Throwable ignored) {
				// без настоящей вспышки
			}
		}

		@Override
		public int renderBlocks() {
			try {
				return Math.max(32, mc.options.getEffectiveRenderDistance() * 16);
			} catch (Throwable t) {
				return 192;
			}
		}

		@Override
		public void play(int kind, int idx, float vol, float pitch) {
			net.minecraft.sounds.SoundEvent e = kind == 0 ? Sounds.STORM_THUNDER[idx] : kind == 1 ? Sounds.STORM_FAR[idx] : Sounds.STORM_RAIN[idx];
			Sounds.playWeather(mc.level, e, eye.x, eye.y, eye.z, Math.min(1f, vol), pitch);
		}
	}

	static Env env = new McEnv();

	// ------------------------------------------------------------------ состояние

	/** Сила грозы 0..1 (плавно растёт за ~7 с после включения и спадает за ~5 с). */
	static float k;
	/** Насколько игрок под открытым небом (под крышей и в пещерах меньше темноты и вспышек, глуше дождь). */
	static float expo = 1f;
	/** Яркость вспышки на экране 0..1. */
	static float flash;
	static float cloudY;
	private static boolean cloudInit;
	private static long lastMs = Long.MIN_VALUE;
	private static long exposureAt;
	private static boolean exposureRaw = true;
	private static long nextStrikeAt = -1L;
	private static long nextRainAt;
	private static int lastRain = -1;
	private static int lastThunder = -1;
	private static final List<Strike> strikes = new ArrayList<>();
	private static final Random RNG = new Random();

	private static final class Strike {
		long t0;
		long soundAt;
		boolean played;
		int kind;
		int idx;
		float pitch;
		float[] pulses;
		float life;
		double x, z;
		float dist;
		float topY, botY;
		int seed;
		boolean bolt;
		float cur;
		int pulseIdx = -1;
		float[][] main, mid, lo;
		float[][][] br, brMid;
		float[] brK, brW;
		/** Тип ветки: 0 ветка, 1 отросток, 2 ползущая по тучам. */
		byte[] brT;
		float[][] ends;

		float intensity(long now) {
			float t = (now - t0) * 0.001f;
			if (t < 0f) {
				return 0f;
			}
			float v = 0f;
			for (int i = 0; i + 1 < pulses.length; i += 2) {
				float dt = t - pulses[i];
				if (dt < 0f) {
					continue;
				}
				float a = pulses[i + 1];
				float att = Math.min(1f, dt / 0.012f);
				float tau = (i == 0 ? 0.11f : 0.07f) * (0.6f + 0.4f * a);
				v = Math.max(v, a * att * (float) Math.exp(-dt / tau));
			}
			float d0 = t - pulses[0];
			if (d0 > 0f) {
				v = Math.max(v, 0.16f * (float) Math.exp(-d0 / 0.45f));
			}
			return Math.max(0f, Math.min(1f, v));
		}

		int currentPulse(long now) {
			float t = (now - t0) * 0.001f;
			int n = -1;
			for (int i = 0; i + 1 < pulses.length; i += 2) {
				if (t >= pulses[i]) {
					n = i / 2;
				}
			}
			return n;
		}
	}

	static void reset() {
		k = 0f;
		flash = 0f;
		expo = 1f;
		strikes.clear();
		nextStrikeAt = -1L;
		nextRainAt = 0L;
		cloudInit = false;
		lastMs = Long.MIN_VALUE;
		lastRenderNs = 0L;
		for (Deck d : DECKS) {
			d.reset();
		}
		java.util.Arrays.fill(rcT, 0L);
		domeR = -1f;
	}

	/** Короткий пример звука при смене громкости в настройках (kind 0 гром, 2 дождь); без мира — тишина. */
	static void preview(int kind) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.level == null || mc.player == null || !env.active()) {
				return;
			}
			env.play(kind, kind == 0 ? 3 : 0, Math.max(0.05f, Math.min(1f, kind == 0 ? Settings.thunderVol : Settings.rainVol)), 1f);
		} catch (Throwable ignored) {
			// без звука
		}
	}

	/** Раз в 50 мс из игрового тика: обновляет состояние даже если кадр не рисовался. */
	static void tick(Minecraft mc) {
		frame(System.nanoTime() / 1_000_000L);
	}

	/** Продвигает состояние до момента now (мс). Повторные вызовы в ту же миллисекунду ничего не делают. */
	static void frame(long now) {
		if (lastMs != Long.MIN_VALUE && now <= lastMs) {
			return;
		}
		float dt = lastMs == Long.MIN_VALUE ? 0.016f : Math.max(0f, Math.min(0.1f, (now - lastMs) / 1000f));
		lastMs = now;
		if (k <= 0f && (!Settings.rainOn || Settings.vanilla)) {
			// дождь выключен и уже сошёл на нет: ничего не считаем и игру не опрашиваем
			flash = 0f;
			return;
		}
		boolean act = env.active();
		boolean want = act && Settings.rainOn && !Settings.vanilla;
		if (want) {
			k = Math.min(1f, k + dt / 7f);
		} else {
			k = Math.max(0f, k - dt / (act ? 5f : 1.2f));
		}
		if (k <= 0f) {
			if (!strikes.isEmpty()) {
				strikes.clear();
			}
			nextStrikeAt = -1L;
			nextRainAt = 0L;
			flash = 0f;
			cloudInit = false;
			return;
		}
		if (!act) {
			flash = 0f;
			return;
		}
		double ey = env.eyeY();
		float want0 = (float) ey + CLOUD_H;
		if (!cloudInit || Math.abs(want0 - cloudY) > 60f) {
			cloudY = want0;
			cloudInit = true;
		} else {
			cloudY += (want0 - cloudY) * Math.min(1f, dt * 0.6f);
		}
		if (now - exposureAt > 200L) {
			exposureAt = now;
			exposureRaw = env.openPlayer();
		}
		expo += ((exposureRaw ? 1f : 0f) - expo) * Math.min(1f, dt * 2.5f);

		// молнии
		if (want && Settings.rainBolts && k > 0.55f) {
			if (nextStrikeAt < 0L) {
				nextStrikeAt = now + 3500L + RNG.nextInt(4500);
			}
			if (now >= nextStrikeAt) {
				spawn(now);
				int f = Math.max(0, Math.min(2, Settings.rainBoltFreq));
				long ms = (long) ((FREQ_LO[f] + RNG.nextFloat() * (FREQ_HI[f] - FREQ_LO[f])) * 1000f);
				if (RNG.nextFloat() < 0.22f) {
					ms = 1200L + RNG.nextInt(2800);
				}
				nextStrikeAt = now + ms;
			}
		} else if (!want) {
			nextStrikeAt = -1L;
		}
		float f = 0f;
		for (int i = strikes.size() - 1; i >= 0; i--) {
			Strike s = strikes.get(i);
			if (!s.played && now >= s.soundAt) {
				s.played = true;
				float v = Settings.thunderVol * (0.40f + 0.60f * expo) * (s.kind == 1 ? 0.9f : 1f);
				env.play(s.kind, s.idx, v, s.pitch);
			}
			if (s.played && now > s.t0 + (long) (s.life * 1000f)) {
				strikes.remove(i);
				continue;
			}
			s.cur = s.intensity(now);
			float prox = Math.max(0.4f, Math.min(1f, 1.3f - s.dist / 260f));
			f = Math.max(f, s.cur * prox);
		}
		flash = Math.max(0f, Math.min(1f, f * FLASH[Math.max(0, Math.min(2, Settings.rainFlash))] * (0.28f + 0.72f * expo)));
		if (flash > 0.32f && Settings.rainBolts) {
			// настоящая вспышка света в мире, как у ванильной молнии (уважает настройку «скрыть вспышки молний»)
			env.skyFlash(2);
		}

		// шум дождя: клипы с плавными краями идут внахлёст
		if (want && now >= nextRainAt) {
			int c;
			do {
				c = RNG.nextInt(RAIN_LEN.length);
			} while (c == lastRain);
			lastRain = c;
			float v = Settings.rainVol * (0.32f + 0.68f * Math.min(1f, k * 1.5f)) * (0.30f + 0.70f * expo);
			env.play(2, c, v, 0.97f + 0.06f * RNG.nextFloat());
			nextRainAt = now + (long) ((RAIN_LEN[c] - FADE) * 1000f);
		}
	}

	private static void spawn(long now) {
		Strike s = new Strike();
		double ex = env.eyeX(), ey = env.eyeY(), ez = env.eyeZ();
		float yaw = RNG.nextFloat() < 0.6f ? env.lookYaw() + (RNG.nextFloat() - 0.5f) * 2.2f : RNG.nextFloat() * Gfx.TAU;
		boolean delay = Settings.rainThunderDelay;
		boolean far = delay && RNG.nextFloat() < 0.5f;
		s.dist = far ? 200f + RNG.nextFloat() * 130f : 62f + RNG.nextFloat() * 88f;
		s.x = ex + Math.cos(yaw) * s.dist;
		s.z = ez + Math.sin(yaw) * s.dist;
		s.topY = cloudY + 14f;
		s.botY = (float) ey - 80f;
		s.seed = RNG.nextInt();
		s.bolt = RNG.nextFloat() < 0.75f;
		int near;
		do {
			near = RNG.nextInt(PULSES.length);
		} while (near == lastThunder);
		lastThunder = near;
		s.pitch = 0.96f + 0.08f * RNG.nextFloat();
		float[] pl = PULSES[near];
		s.pulses = new float[pl.length];
		for (int i = 0; i < pl.length; i += 2) {
			s.pulses[i] = pl[i] / s.pitch;
			s.pulses[i + 1] = pl[i + 1];
		}
		s.life = s.pulses[s.pulses.length - 2] + 1.5f;
		s.t0 = now + LATENCY_MS;
		long delayMs = delay ? (long) (s.dist / 115f * 1000f) : 0L;
		s.soundAt = delayMs == 0L ? now : s.t0 + delayMs;
		s.kind = far ? 1 : 0;
		s.idx = far ? RNG.nextInt(4) : near;
		strikes.add(s);
		while (strikes.size() > 3) {
			strikes.remove(0);
		}
	}

	// ------------------------------------------------------------------ экран: темнота и вспышки

	/** Затемнение при дожде и белая вспышка молнии. Рисуется под панелью предметов, поверх мира. */
	static void extract(GuiGraphicsExtractor g, int w, int h) {
		frame(System.nanoTime() / 1_000_000L);
		if (k <= 0.003f) {
			return;
		}
		float day = env.day();
		float dk = DARK[Math.max(0, Math.min(2, Settings.rainDark))] * Gfx.smooth(k) * (0.38f + 0.62f * day) * (0.18f + 0.82f * expo);
		dk *= 1f - 0.60f * Math.min(1f, flash * 1.5f);
		int a = Math.round(Math.max(0f, Math.min(0.9f, dk)) * 255f);
		if (a > 0) {
			g.fill(0, 0, w, h, (a << 24) | 0x0B1020);
			// тёмные края, как у виньетки
			int layers = 7;
			int ins = Math.round(Math.min(w, h) * 0.24f);
			float ea = 1f - (float) Math.pow(1f - Math.min(0.5f, dk * 0.55f), 1.0 / layers);
			int ec = (Math.max(1, Math.round(ea * 255f)) << 24) | 0x05080F;
			for (int i = 0; i < layers; i++) {
				int d = Math.max(1, Math.round(ins * (layers - i) / (float) layers));
				g.fill(0, 0, w, d, ec);
				g.fill(0, h - d, w, h, ec);
				g.fill(0, d, d, h - d, ec);
				g.fill(w - d, d, w, h - d, ec);
			}
		}
		int fa = Math.round(Math.max(0f, Math.min(0.34f, flash * 0.28f)) * 255f);
		if (fa > 0) {
			g.fill(0, 0, w, h, (fa << 24) | 0xDCE6FF);
		}
	}

	// ------------------------------------------------------------------ авто-оптимизация

	/** Доля эффектов 0.40..1: падает, если дождь съедает слишком много времени кадра или FPS низкий, и медленно возвращается. */
	static float perf = 1f;
	private static float ownMs, frameMs;
	private static long lastRenderNs;

	private static void tunePerf(float fm, float own) {
		if (!Settings.rainOpt) {
			perf = 1f;
			return;
		}
		float dt = Math.min(0.25f, fm / 1000f);
		frameMs += (Math.min(fm, 250f) - frameMs) * 0.06f;
		ownMs += (own - ownMs) * 0.06f;
		if (k < 0.5f) {
			return;
		}
		boolean heavy = ownMs > 2.4f || (frameMs > 28f && ownMs > 0.8f);
		boolean light = ownMs < 1.3f && frameMs < 22f;
		if (heavy) {
			perf = Math.max(0.40f, perf - dt * 0.30f);
		} else if (light) {
			perf = Math.min(1f, perf + dt * 0.10f);
		}
	}

	/** Строка для вкладки «Дождь»: что делает авто-оптимизация сейчас. */
	static String optLine() {
		if (!Settings.rainOpt) {
			return "Авто-оптимизация выключена: все эффекты всегда на полную.";
		}
		if (k <= 0.01f) {
			return "Авто-оптимизация: при просадке FPS сама уберёт часть капель и слоёв туч.";
		}
		int p = Math.round(perf * 100f);
		return p >= 98 ? "Авто-оптимизация: нагрузка нормальная, эффекты на 100 %." : "Авто-оптимизация: эффекты уменьшены до " + p + " % ради FPS.";
	}

	// ------------------------------------------------------------------ мир: тучи, молнии, капли

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		Vec3 look = mc.player.getLookAngle();
		boolean cull = mc.player.getEyePosition().distanceToSqr(cam) < 1.0;
		render(g, now, cam.x, cam.y, cam.z, (float) look.x, (float) look.y, (float) look.z, cull);
	}

	static void render(Gfx g, long now, double camX, double camY, double camZ, float lookX, float lookZ, boolean cull) {
		render(g, now, camX, camY, camZ, lookX, 0f, lookZ, cull);
	}

	static void render(Gfx g, long now, double camX, double camY, double camZ, float lookX, float lookY, float lookZ, boolean cull) {
		frame(now);
		if (k <= 0.003f || Settings.vanilla) {
			return;
		}
		long t0 = System.nanoTime();
		float fm = lastRenderNs == 0L ? 16f : (t0 - lastRenderNs) / 1_000_000f;
		lastRenderNs = t0;
		float ll = (float) Math.sqrt(lookX * lookX + lookY * lookY + lookZ * lookZ);
		if (ll > 1e-4f) {
			lookX /= ll;
			lookY /= ll;
			lookZ /= ll;
		} else {
			lookX = 1f;
			lookY = 0f;
			lookZ = 0f;
		}
		g.push();
		g.world(camX, camY, camZ);
		// смотрим круто вниз: неба в кадре нет, тучи и купол не рисуем
		boolean skyVisible = !cull || lookY > -0.90f;
		if (Settings.rainClouds > 0 && skyVisible) {
			clouds(g, now, camX, camY, camZ, lookX, lookY, lookZ, cull);
		}
		if (Settings.rainBolts && !strikes.isEmpty()) {
			bolts(g, now, camX, camY, camZ, lookX, lookY, lookZ, cull);
		}
		if (Settings.rainDrops > 0) {
			drops(g, now, camX, camY, camZ, lookX, lookY, lookZ, cull);
		}
		g.pop();
		tunePerf(fm, (System.nanoTime() - t0) / 1_000_000f);
	}

	// ------------------------------------------------------------------ ленты треугольников

	/**
	 * Пара рядов вершин (A_i, B_i) для i от i0 до i1 одной лентой: перед и после по дублирующей вершине (стык с соседней лентой даёт
	 * вырожденные треугольники без площади). Чётное число вершин. Если игра отсекает обратные грани, лента рисуется ещё раз в обратную сторону.
	 */
	private static void strip(Gfx g, float[][] pa, int[] ca, int oa, float[][] pb, int[] cb, int ob, int i0, int i1) {
		pairRun(g, pa, ca, oa, pb, cb, ob, i0, i1, 1);
		if (!Gfx.noCull) {
			pairRun(g, pa, ca, oa, pb, cb, ob, i1, i0, -1);
		}
	}

	private static void pairRun(Gfx g, float[][] pa, int[] ca, int oa, float[][] pb, int[] cb, int ob, int from, int to, int step) {
		g.vert(pa[oa + from], ca[oa + from]);
		for (int i = from;; i += step) {
			g.vert(pa[oa + i], ca[oa + i]);
			g.vert(pb[ob + i], cb[ob + i]);
			if (i == to) {
				break;
			}
		}
		g.vert(pb[ob + to], cb[ob + to]);
	}

	/** Сетка cols×rows из точек pos/col строками-лентами; пропускает прозрачные клетки и клетки вне поля зрения. */
	private static void grid(Gfx g, float[][] pos, int[] col, int cols, int rows, float cell, float lx, float ly, float lz, boolean cull) {
		for (int j = 0; j < rows - 1; j++) {
			int ra = j * cols, rb = ra + cols;
			int run = -1;
			for (int i = 0; i < cols; i++) {
				boolean act = false;
				if (i < cols - 1) {
					int a = ra + i, c = rb + i + 1;
					if ((col[a] >>> 24) + (col[a + 1] >>> 24) + (col[rb + i] >>> 24) + (col[c] >>> 24) > 5) {
						act = true;
						if (cull) {
							float cx = (pos[a][0] + pos[c][0]) * 0.5f, cy = (pos[a][1] + pos[c][1]) * 0.5f, cz = (pos[a][2] + pos[c][2]) * 0.5f;
							float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
							act = cx * lx + cy * ly + cz * lz >= 0.05f * len - cell * 1.3f;
						}
					}
				}
				if (act) {
					if (run < 0) {
						run = i;
					}
				} else if (run >= 0) {
					strip(g, pos, col, ra, pos, col, rb, run, i);
					run = -1;
				}
			}
		}
	}

	// ------------------------------------------------------------------ тучи

	private static float vn(float x, float z, int seed) {
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		float fx = x - ix, fz = z - iz;
		fx = fx * fx * (3f - 2f * fx);
		fz = fz * fz * (3f - 2f * fz);
		float a = ExplosionFx.rh(ix * 7919 + iz * 104729, seed), b = ExplosionFx.rh((ix + 1) * 7919 + iz * 104729, seed);
		float c = ExplosionFx.rh(ix * 7919 + (iz + 1) * 104729, seed), d = ExplosionFx.rh((ix + 1) * 7919 + (iz + 1) * 104729, seed);
		return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
	}

	private static float clamp01(float v) {
		return v < 0f ? 0f : v > 1f ? 1f : v;
	}

	/**
	 * Слой туч: сетка узлов, привязанная к миру (шум «едет» по ветру, сетка стоит), у каждого узла непрозрачность, высота (нижний край
	 * свисает комьями, у дальнего кольца вершины поднимаются башнями) и цвет с освещением по наклону. Узлы пересчитываются ~15 раз в
	 * секунду или при сдвиге сетки, а в кадре остаётся только вычесть положение камеры и подмешать вспышку.
	 */
	private static final class Deck {
		final float cs, skipInner, yOff, len, hang, bump, maxA, bright, wind, thrOff, lam3, lam4;
		final int rad, n, seed;
		final float[] nwx, nwz, ny, na, cr, cg, cb;
		final float[][] pos;
		final int[] col;
		int ax = Integer.MIN_VALUE, az;
		long builtAt = Long.MIN_VALUE;

		Deck(float cs, int rad, float skipInner, float yOff, float len, float hang, float bump, float maxA, float bright, int seed, float wind,
				float thrOff) {
			this.cs = cs;
			this.rad = rad;
			this.skipInner = skipInner;
			this.yOff = yOff;
			this.len = len;
			this.hang = hang;
			this.bump = bump;
			this.maxA = maxA;
			this.bright = bright;
			this.seed = seed;
			this.wind = wind;
			this.thrOff = thrOff;
			this.lam3 = Math.max(len * 0.18f, cs * 1.7f);
			this.lam4 = Math.max(len * 0.08f, cs * 1.2f);
			this.n = 2 * rad + 1;
			int nn = n * n;
			nwx = new float[nn];
			nwz = new float[nn];
			ny = new float[nn];
			na = new float[nn];
			cr = new float[nn];
			cg = new float[nn];
			cb = new float[nn];
			pos = new float[nn][3];
			col = new int[nn];
		}

		void reset() {
			ax = Integer.MIN_VALUE;
			builtAt = Long.MIN_VALUE;
		}

		void build(double camX, double camZ, long now, float baseY, float thr, float sc, float day, float lxs, float lzs) {
			int nax = (int) Math.floor(camX / cs) - rad, naz = (int) Math.floor(camZ / cs) - rad;
			if (nax == ax && naz == az && builtAt != Long.MIN_VALUE && now - builtAt < 66L && now >= builtAt) {
				return;
			}
			ax = nax;
			az = naz;
			builtAt = now;
			double ts = now * 0.001;
			float wX = (float) (ts * 2.6 * wind + seed * 311.0), wZ = (float) (ts * 0.9 * wind + seed * 97.0);
			float worldR = rad * cs;
			float L = len;
			float soft = 0.20f + 0.0045f * cs;
			float lfK = 1.8f * Math.min(1f, 20f / cs);
			for (int j = 0; j < n; j++) {
				for (int i = 0; i < n; i++) {
					int id = j * n + i;
					float wx0 = (float) ((nax + i) * (double) cs), wz0 = (float) ((naz + j) * (double) cs);
					nwx[id] = wx0;
					nwz[id] = wz0;
					float sx = wx0 - wX, sz = wz0 - wZ;
					float wpx = sx + 0.20f * L * (vn(sx / (L * 0.8f) + 11f, sz / (L * 0.8f) - 7f, seed * 13 + 9) - 0.5f);
					float wpz = sz + 0.20f * L * (vn(sx / (L * 0.8f) - 5f, sz / (L * 0.8f) + 3f, seed * 13 + 10) - 0.5f);
					float dn = 0.50f * vn(wpx / L, wpz / L, seed * 11 + 1) + 0.28f * vn(wpx / (L * 0.42f) + 7.3f, wpz / (L * 0.42f) - 3.1f, seed * 11 + 2)
							+ 0.15f * vn(wpx / lam3 - 2.2f, wpz / lam3 + 5.7f, seed * 11 + 3) + 0.07f * vn(wpx / lam4 + 1.3f, wpz / lam4 - 9.1f, seed * 11 + 5);
					dn = clamp01(0.5f + (dn - 0.5f) * 2.6f);
					float dx = (float) (wx0 - camX), dz = (float) (wz0 - camZ);
					float dist = (float) Math.sqrt(dx * dx + dz * dz);
					float edge = 1f - Gfx.smooth((dist - 0.52f * worldR) / (0.48f * worldR));
					if (skipInner > 0f) {
						edge *= Gfx.smooth((dist - 0.30f * skipInner) / (0.70f * skipInner));
					}
					float a = Gfx.smooth((dn - thr) / soft) * edge;
					float thick = Math.max(0f, dn - thr);
					na[id] = a;
					cr[id] = thick;
					ny[id] = baseY + yOff - thick * hang + (vn(sx / (cs * 1.8f), sz / (cs * 1.8f), seed * 11 + 4) - 0.5f) * bump;
				}
			}
			float dayK = 0.35f + 0.65f * day;
			for (int j = 0; j < n; j++) {
				int jl = Math.max(0, j - 1), jr = Math.min(n - 1, j + 1);
				for (int i = 0; i < n; i++) {
					int id = j * n + i;
					int il = Math.max(0, i - 1), ir = Math.min(n - 1, i + 1);
					float hx = (ny[j * n + ir] - ny[j * n + il]) / ((ir - il) * cs);
					float hz = (ny[jr * n + i] - ny[jl * n + i]) / ((jr - jl) * cs);
					float lf = Math.max(-1f, Math.min(1f, (hx * lxs + hz * lzs) * lfK));
					float u = clamp01(cr[id] / 0.40f);
					u = u * u * (3f - 2f * u);
					float m = bright * sc * (1f + 0.32f * lf * dayK);
					cg[id] = (192f + (42f - 192f) * u) * m;
					cb[id] = (208f + (56f - 208f) * u) * m;
					cr[id] = (184f + (38f - 184f) * u) * m;
				}
			}
		}

		/** Позиции относительно камеры и цвета с учётом вспышки; вызывается каждый кадр. */
		void finish(double camX, double camY, double camZ, float kk, float flashAll, float boost) {
			boolean fl = flashAll > 0.004f || boost > 0.004f;
			float am = kk * maxA;
			int ns = strikes.size();
			for (int id = 0; id < n * n; id++) {
				float[] p = pos[id];
				p[0] = (float) (nwx[id] - camX);
				p[1] = (float) (ny[id] - camY);
				p[2] = (float) (nwz[id] - camZ);
				float al = na[id] * am;
				if (al <= 0.004f) {
					col[id] = 0;
					continue;
				}
				float r = cr[id], gg = cg[id], b = cb[id];
				if (fl) {
					float gl = flashAll;
					for (int s = 0; s < ns; s++) {
						Strike st = strikes.get(s);
						float hx = (float) (nwx[id] - st.x), hz = (float) (nwz[id] - st.z);
						float d2 = hx * hx + hz * hz;
						if (d2 < 90000f) {
							gl += st.cur * 0.95f * (float) Math.exp(-d2 * (1f / (2f * 75f * 75f)));
						}
					}
					gl = Math.min(1f, gl * boost);
					r += (226f - r) * gl;
					gg += (234f - gg) * gl;
					b += (255f - b) * gl;
				}
				int ia = Math.round(255f * (al > 1f ? 1f : al));
				col[id] = (ia << 24) | (Math.min(255, Math.round(r)) << 16) | (Math.min(255, Math.round(gg)) << 8) | Math.min(255, Math.round(b));
			}
		}
	}

	/** Дальнее кольцо, верхний слой, средний, основной «потолок», ближний слой с комьями (от дальнего к ближнему). */
	private static final Deck[] DECKS = {
		new Deck(56f, 10, 260f, -8f, 300f, -70f, 6f, 0.95f, 1.18f, 3, 0.5f, -0.12f),
		new Deck(44f, 7, 0f, 40f, 190f, 10f, 4f, 0.90f, 1.30f, 2, 1.8f, 0.00f),
		new Deck(26f, 9, 0f, 16f, 130f, 16f, 4f, 0.92f, 1.08f, 4, 1.3f, 0.00f),
		new Deck(14f, 11, 0f, 0f, 85f, 24f, 3f, 0.96f, 1.00f, 1, 1.0f, -0.08f),
		new Deck(6.5f, 10, 0f, -5f, 46f, 11f, 2.5f, 0.72f, 0.92f, 5, 0.9f, 0.02f),
	};

	// ---- купол неба: сплошная серая крыша от горизонта до зенита, чтобы голубое небо не просвечивало

	private static final float[] D_ELE = {-14f, -5f, 1f, 6f, 13f, 22f, 34f, 48f, 64f, 80f, 90f};
	private static final float[] D_ALPHA = {0f, 0.55f, 0.92f, 0.97f, 0.98f, 1f, 1f, 1f, 1f, 1f, 1f};
	private static final int D_SEG = 24;
	private static final int D_COLS = D_SEG + 1;
	private static final float[][] DOME_POS = new float[D_ELE.length * D_COLS][3];
	private static final float[] DOME_AZ = new float[D_COLS];
	private static final int[] DOME_COL = new int[D_ELE.length * D_COLS];
	private static float domeR = -1f;
	private static final float[] SA = new float[8], SW = new float[8];

	private static void domeGeometry(float r) {
		domeR = r;
		for (int e = 0; e < D_ELE.length; e++) {
			float el = (float) Math.toRadians(D_ELE[e]);
			float ce = (float) Math.cos(el), se = (float) Math.sin(el);
			for (int s = 0; s < D_COLS; s++) {
				float az = Gfx.TAU * s / D_SEG;
				DOME_AZ[s] = az;
				float[] p = DOME_POS[e * D_COLS + s];
				p[0] = (float) Math.cos(az) * ce * r;
				p[1] = se * r;
				p[2] = (float) Math.sin(az) * ce * r;
			}
		}
	}

	private static void dome(Gfx g, double camX, double camZ, float kk, float sc, float domeA, float lx, float ly, float lz, boolean cull) {
		float r = Math.max(110f, Math.min(400f, env.renderBlocks() * 1.7f));
		if (Math.abs(r - domeR) > 0.5f) {
			domeGeometry(r);
		}
		int ns = Math.min(strikes.size(), SA.length);
		float[] sa = SA, sw = SW;
		for (int s = 0; s < ns; s++) {
			Strike st = strikes.get(s);
			sa[s] = (float) Math.atan2(st.z - camZ, st.x - camX);
			sw[s] = st.cur * Math.max(0.5f, Math.min(1f, 1.2f - st.dist / 300f));
		}
		float flashAll = flash * 0.35f;
		for (int e = 0; e < D_ELE.length; e++) {
			float ele = D_ELE[e];
			float up = Gfx.smooth(clamp01(ele / 26f));
			float top = Gfx.smooth(clamp01((ele - 22f) / 60f));
			// от светлого горизонта к тёмному зениту
			float cr = 182f + (126f - 182f) * up, cg = 190f + (134f - 190f) * up, cb = 204f + (150f - 204f) * up;
			cr += (80f - cr) * top;
			cg += (88f - cg) * top;
			cb += (104f - cb) * top;
			float hz = 0.30f * (1f - Gfx.smooth(clamp01(ele / 22f)));
			cr += (SkyEnv.hor[0] * 255f - cr) * hz;
			cg += (SkyEnv.hor[1] * 255f - cg) * hz;
			cb += (SkyEnv.hor[2] * 255f - cb) * hz;
			cr *= sc;
			cg *= sc;
			cb *= sc;
			float elW = (float) Math.exp(-(ele - 24f) * (ele - 24f) / (2f * 32f * 32f));
			int ia = Math.round(255f * clamp01(D_ALPHA[e] * kk * domeA));
			for (int s = 0; s < D_COLS; s++) {
				float gl = flashAll;
				for (int q = 0; q < ns; q++) {
					float d = DOME_AZ[s] - sa[q];
					d = (float) Math.atan2(Math.sin(d), Math.cos(d));
					gl += sw[q] * 0.9f * (0.30f + 0.70f * elW) * (float) Math.exp(-d * d / (2f * 0.55f * 0.55f));
				}
				gl = Math.min(1f, gl);
				float rr = cr + (226f - cr) * gl, gg = cg + (234f - cg) * gl, bb = cb + (255f - cb) * gl;
				DOME_COL[e * D_COLS + s] = (ia << 24) | (Math.min(255, Math.round(rr)) << 16) | (Math.min(255, Math.round(gg)) << 8) | Math.min(255, Math.round(bb));
			}
		}
		grid(g, DOME_POS, DOME_COL, D_COLS, D_ELE.length, r * 0.30f, lx, ly, lz, cull);
	}

	private static void clouds(Gfx g, long now, double camX, double camY, double camZ, float lx, float ly, float lz, boolean cull) {
		int lv = Math.max(1, Math.min(3, Settings.rainClouds));
		float kk = Gfx.smooth(clamp01((k - 0.10f) / 0.9f));
		if (kk <= 0.01f) {
			return;
		}
		float thr0 = CL_THR[lv] + (1f - kk) * 0.38f;
		float day = env.day();
		float sc = 0.22f + 0.78f * day;
		float sl = (float) Math.sqrt(SkyEnv.sx * SkyEnv.sx + SkyEnv.sz * SkyEnv.sz);
		float lxs = sl > 1e-3f ? SkyEnv.sx / sl : 0.7f, lzs = sl > 1e-3f ? SkyEnv.sz / sl : 0.3f;
		float flashAll = flash * 0.50f;
		float boost = 1f;
		float p = Settings.rainOpt ? perf : 1f;
		int q = Math.max(0, Math.min(2, Settings.quality));
		// какие слои рисуем: уровень «Тучи» и авто-оптимизация
		boolean far = lv >= 2 && p >= 0.50f;
		boolean top = lv >= 3 ? p >= 0.60f : lv >= 2 && p >= 0.80f && q >= 1;
		boolean mid = lv >= 2;
		boolean near = lv >= 3 ? p >= 0.55f : lv >= 2 && p >= 0.70f && q >= 1;
		dome(g, camX, camZ, kk, sc, lv >= 3 ? 0.99f : lv == 2 ? 0.94f : 0.80f, lx, ly, lz, cull);
		float baseY = cloudY;
		for (int i = 0; i < DECKS.length; i++) {
			boolean on = i == 0 ? far : i == 1 ? top : i == 2 ? mid : i == 3 || near;
			if (!on) {
				continue;
			}
			Deck d = DECKS[i];
			d.build(camX, camZ, now, baseY, thr0 + d.thrOff, sc, day, lxs, lzs);
			d.finish(camX, camY, camZ, kk, flashAll, boost);
			grid(g, d.pos, d.col, d.n, d.n, d.cs, lx, ly, lz, cull);
		}
	}

	// ------------------------------------------------------------------ молнии: большой рваный разряд из туч с ветками, отростками и ползущими по тучам разрядами

	private static final float[][] WL = new float[600][3], WR = new float[600][3];
	private static final float[] HW = new float[600], AL = new float[600];
	private static final int[] CE = new int[600], CC = new int[600];

	private static void buildBolt(Strike s, int pulse, int quality) {
		float hgt = s.topY - s.botY;
		if (s.main == null) {
			float ang = ExplosionFx.rh(s.seed, 900) * Gfx.TAU;
			float off = 8f + 16f * ExplosionFx.rh(s.seed, 901);
			float[] a = {(float) Math.cos(ang) * off, hgt, (float) Math.sin(ang) * off};
			float[] b = {0f, 0f, 0f};
			float[][] raw = LightningFx.jagged(a, b, quality >= 1 ? 7 : 6, hgt * 0.12f, s.seed * 31 + 7);
			s.main = LightningFx.smooth(raw, 2);
			s.mid = LightningFx.lowpass(raw, 2);
			s.lo = LightningFx.lowpass(raw, quality >= 1 ? 6 : 4);
		}
		int nb = quality >= 1 ? 11 : 6;
		int nt = quality >= 1 ? 7 : 3;
		int nc = quality >= 1 ? 5 : 3;
		int tot = nb + nt + nc;
		s.br = new float[tot][][];
		s.brMid = new float[tot][][];
		s.brK = new float[tot];
		s.brW = new float[tot];
		s.brT = new byte[tot];
		s.ends = new float[nc][];
		int m = s.main.length;
		int bs = s.seed * 131 + pulse * 977 + 11;
		for (int i = 0; i < nb; i++) {
			int idx = (int) (m * (0.10f + 0.72f * ExplosionFx.rh(bs, i * 5)));
			float[] st = s.main[Math.min(m - 2, idx)];
			float ang = ExplosionFx.rh(bs, i * 5 + 1) * Gfx.TAU;
			float len = 22f + 46f * ExplosionFx.rh(bs, i * 5 + 2);
			float hx = (float) Math.cos(ang), hz = (float) Math.sin(ang);
			float[] e = {st[0] + hx * len * 0.95f, Math.max(2f, st[1] - len * (0.30f + 0.65f * ExplosionFx.rh(bs, i * 5 + 3))), st[2] + hz * len * 0.95f};
			float[][] raw = LightningFx.jagged(st, e, 5, len * 0.15f, bs + i * 17);
			s.br[i] = LightningFx.smooth(raw, 2);
			s.brMid[i] = LightningFx.lowpass(raw, 2);
			s.brK[i] = 0.78f - 0.25f * ExplosionFx.rh(bs, i * 5 + 4);
			s.brW[i] = 0.50f;
			s.brT[i] = 0;
		}
		// отростки от веток
		for (int t = 0; t < nt; t++) {
			int pi = t % nb;
			float[][] pb = s.br[pi];
			int pidx = Math.min(pb.length - 2, 10 + (int) (ExplosionFx.rh(bs, 200 + t) * (pb.length - 20)));
			float[] st = pb[pidx];
			float ang = ExplosionFx.rh(bs, 210 + t) * Gfx.TAU;
			float len = 10f + 20f * ExplosionFx.rh(bs, 220 + t);
			float[] e = {st[0] + (float) Math.cos(ang) * len, Math.max(2f, st[1] - len * (0.2f + 0.5f * ExplosionFx.rh(bs, 230 + t))), st[2] + (float) Math.sin(ang) * len};
			float[][] raw = LightningFx.jagged(st, e, 3, len * 0.18f, bs + 300 + t);
			int k2 = nb + t;
			s.br[k2] = LightningFx.smooth(raw, 2);
			s.brMid[k2] = LightningFx.lowpass(raw, 1);
			s.brK[k2] = 0.60f;
			s.brW[k2] = 0.28f;
			s.brT[k2] = 1;
		}
		// разряды, ползущие внутри туч вдоль «потолка»
		for (int i = 0; i < nc; i++) {
			int idx = (int) (m * 0.07f * ExplosionFx.rh(bs, 400 + i));
			float[] st = s.main[idx];
			float ang = ExplosionFx.rh(bs, 410 + i) * Gfx.TAU;
			float len = 40f + 70f * ExplosionFx.rh(bs, 420 + i);
			float[] e = {st[0] + (float) Math.cos(ang) * len, st[1] + 6f * ExplosionFx.rh(bs, 430 + i) - 2f, st[2] + (float) Math.sin(ang) * len};
			int k2 = nb + nt + i;
			float[][] raw = LightningFx.jagged(st, e, 6, len * 0.07f, bs + 700 + i);
			s.br[k2] = LightningFx.smooth(raw, 2);
			s.brMid[k2] = LightningFx.lowpass(raw, 2);
			s.brK[k2] = 0.66f;
			s.brW[k2] = 0.40f;
			s.brT[k2] = 2;
			s.ends[i] = e;
		}
		s.pulseIdx = pulse;
	}

	/** Лента вдоль пути: широкий прозрачный край, яркая середина; три ленты (две пары рядов) вместо четырёх треугольников на звено. */
	private static void ribbon(Gfx g, float[][] pts, float widthK, float alphaK, float inten, float scale, boolean taper, boolean isMain, float[] cl,
			float[] lw, int rgb) {
		int n = Math.min(pts.length, WL.length);
		if (n < 2) {
			return;
		}
		float vis = (float) Math.pow(inten, 0.65);
		for (int i = 0; i < n; i++) {
			float t = i / (float) (n - 1);
			float tp = taper ? 0.5f + 0.5f * t : 1f;
			HW[i] = lw[0] * scale * widthK * tp * (0.55f + 0.45f * inten);
			float tip = isMain ? Math.min(1f, t / 0.22f) : Math.min(1f, (1f - t) / 0.35f);
			tip = tip * tip * (3f - 2f * tip);
			AL[i] = lw[1] * alphaK * vis * tip;
		}
		int r = rgb >> 16 & 255, gg = rgb >> 8 & 255, b = rgb & 255;
		int edge = Gfx.argb(0, r, gg, b);
		int i0 = -1, i1 = -1;
		for (int i = 0; i < n; i++) {
			float[] p0 = pts[Math.max(0, i - 1)], p1 = pts[Math.min(n - 1, i + 1)], c = pts[i];
			float dx = p1[0] - p0[0], dy = p1[1] - p0[1], dz = p1[2] - p0[2];
			float tx = cl[0] - c[0], ty = cl[1] - c[1], tz = cl[2] - c[2];
			float sx = dy * tz - dz * ty, sy = dz * tx - dx * tz, sz = dx * ty - dy * tx;
			float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
			if (sl < 1e-6f) {
				sx = 0f;
				sy = 1f;
				sz = 0f;
				sl = 1f;
			}
			float k2 = HW[i] / sl;
			WL[i][0] = c[0] + sx * k2;
			WL[i][1] = c[1] + sy * k2;
			WL[i][2] = c[2] + sz * k2;
			WR[i][0] = c[0] - sx * k2;
			WR[i][1] = c[1] - sy * k2;
			WR[i][2] = c[2] - sz * k2;
			CE[i] = edge;
			CC[i] = Gfx.argb(Math.max(0, Math.min(255, Math.round(AL[i]))), r, gg, b);
			if ((CC[i] >>> 24) > 0) {
				if (i0 < 0) {
					i0 = i;
				}
				i1 = i;
			}
		}
		if (i0 < 0 || i1 <= i0) {
			return;
		}
		i0 = Math.max(0, i0 - 1);
		i1 = Math.min(n - 1, i1 + 1);
		strip(g, WL, CE, 0, pts, CC, 0, i0, i1);
		strip(g, pts, CC, 0, WR, CE, 0, i0, i1);
	}

	private static final float[] L_HALO = {2.2f, 66f}, L_GLOW = {1.15f, 215f}, L_CORE = {0.36f, 255f};

	private static void bolts(Gfx g, long now, double camX, double camY, double camZ, float lookX, float lookY, float lookZ, boolean cull) {
		int q = Math.max(0, Math.min(2, Settings.quality));
		if (Settings.rainOpt && perf < 0.60f) {
			q = 0;
		}
		for (int si = 0; si < strikes.size(); si++) {
			Strike s = strikes.get(si);
			float inten = s.cur;
			if (inten <= 0.02f) {
				continue;
			}
			float dx = (float) (s.x - camX), dz = (float) (s.z - camZ);
			if (cull && dx * lookX + dz * lookZ < -0.25f * s.dist) {
				continue;
			}
			float scale = Math.max(4.5f, Math.min(14f, s.dist / 13f));
			g.push();
			g.world(s.x, s.botY, s.z);
			float[] cl = g.camLocal();
			float hgt = s.topY - s.botY;
			if (s.bolt) {
				int pulse = Math.max(0, s.currentPulse(now));
				if (s.pulseIdx != pulse) {
					buildBolt(s, pulse, q);
				}
			}
			// большие мягкие пятна света в тучах: сначала они, поверх них сам разряд
			float[] top = Gfx.p(0f, hgt, 0f);
			glow(g, top, 190f, cl, Gfx.argb(Math.round(78f * inten), 176, 192, 255), Gfx.argb(0, 120, 135, 255), 28);
			glow(g, top, 80f, cl, Gfx.argb(Math.round(70f * inten), 205, 218, 255), Gfx.argb(0, 150, 170, 255), 24);
			if (s.bolt) {
				float[] mid = Gfx.p(0f, hgt * 0.55f, 0f);
				glow(g, mid, 70f, cl, Gfx.argb(Math.round(34f * inten), 160, 180, 255), Gfx.argb(0, 120, 135, 255), 22);
				for (int i = 0; i < s.ends.length; i++) {
					glow(g, s.ends[i], 55f, cl, Gfx.argb(Math.round(44f * inten), 180, 196, 255), Gfx.argb(0, 130, 150, 255), 18);
				}
				ribbon(g, s.lo, 1f, 1f, inten, scale, true, true, cl, L_HALO, 0x6E7EFF);
				ribbon(g, s.mid, 1f, 1f, inten, scale, true, true, cl, L_GLOW, 0xA8C8FF);
				for (int i = 0; i < s.br.length; i++) {
					ribbon(g, s.brMid[i], 1f, s.brK[i], inten, scale * s.brW[i], s.brT[i] != 2, false, cl, L_GLOW, 0xA8C8FF);
				}
				ribbon(g, s.main, 1f, 1f, inten, scale, true, true, cl, L_CORE, 0xFFFFFF);
				for (int i = 0; i < s.br.length; i++) {
					ribbon(g, s.br[i], 1f, s.brK[i], inten, scale * s.brW[i], s.brT[i] != 2, false, cl, L_CORE, 0xFFFFFF);
				}
			}
			g.pop();
		}
	}

	private static final float[] GC = new float[3], GA0 = new float[3], GA1 = new float[3], GB0 = new float[3], GB1 = new float[3];

	/** Мягкий круглый ореол, повёрнутый к камере (центр cIn, край cOut); из одиночных треугольников, без дыр. */
	private static void glow(Gfx g, float[] pos, float r, float[] cam, int cIn, int cOut, int n) {
		float vx = cam[0] - pos[0], vy = cam[1] - pos[1], vz = cam[2] - pos[2];
		float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (vl < 1e-4f) {
			return;
		}
		vx /= vl;
		vy /= vl;
		vz /= vl;
		float rx = vz, rz = -vx;
		float rl = (float) Math.sqrt(rx * rx + rz * rz);
		if (rl < 1e-4f) {
			rx = 1f;
			rz = 0f;
			rl = 1f;
		}
		rx /= rl;
		rz /= rl;
		float ux = vy * rz, uy = vz * rx - vx * rz, uz = -vy * rx;
		int cMid = Gfx.lerpColor(cIn, cOut, 0.55f);
		GC[0] = pos[0];
		GC[1] = pos[1];
		GC[2] = pos[2];
		float[] a0 = GA0, a1 = GA1, b0 = GB0, b1 = GB1;
		for (int i = 0; i < n; i++) {
			float ang0 = Gfx.TAU * i / n, ang1 = Gfx.TAU * (i + 1) / n;
			float ca = (float) Math.cos(ang0), sa = (float) Math.sin(ang0), cb = (float) Math.cos(ang1), sb = (float) Math.sin(ang1);
			float rm = r * 0.5f;
			a0[0] = pos[0] + rx * ca * rm + ux * sa * rm;
			a0[1] = pos[1] + uy * sa * rm;
			a0[2] = pos[2] + rz * ca * rm + uz * sa * rm;
			a1[0] = pos[0] + rx * cb * rm + ux * sb * rm;
			a1[1] = pos[1] + uy * sb * rm;
			a1[2] = pos[2] + rz * cb * rm + uz * sb * rm;
			b0[0] = pos[0] + rx * ca * r + ux * sa * r;
			b0[1] = pos[1] + uy * sa * r;
			b0[2] = pos[2] + rz * ca * r + uz * sa * r;
			b1[0] = pos[0] + rx * cb * r + ux * sb * r;
			b1[1] = pos[1] + uy * sb * r;
			b1[2] = pos[2] + rz * cb * r + uz * sb * r;
			g.tri(GC, a0, a1, cIn, cMid, cMid);
			g.tri(a0, b0, b1, cMid, cOut, cOut);
			g.tri(a0, b1, a1, cMid, cOut, cMid);
		}
	}

	// ------------------------------------------------------------------ капли

	/** Кэш «крыш»: для колонки блоков высота первого свободного блока (карта высот), обновляется раз в ~1,5 с вместо проверки неба у каждой капли каждый кадр. */
	private static final int RC = 16384;
	private static final int[] rcX = new int[RC], rcZ = new int[RC], rcY = new int[RC];
	private static final long[] rcT = new long[RC];
	private static long roofNow;

	private static int roofAt(int bx, int bz) {
		int h = bx * 0x2C1B3C6D + bz * 0x297A2D39;
		h ^= h >>> 15;
		h *= 0x85EBCA6B;
		h ^= h >>> 13;
		h *= 0xC2B2AE35;
		h ^= h >>> 16;
		int ix = h >>> 18;
		if (rcT[ix] != 0L && rcX[ix] == bx && rcZ[ix] == bz && roofNow - rcT[ix] < 1400L + (h & 511)) {
			return rcY[ix];
		}
		int y = env.roof(bx, bz);
		rcX[ix] = bx;
		rcZ[ix] = bz;
		rcY[ix] = y;
		rcT[ix] = roofNow == 0L ? 1L : roofNow;
		return y;
	}

	private static final float[] DH = new float[3], DT = new float[3], DPL = new float[3], DPR = new float[3];

	private static void drops(Gfx g, long now, double camX, double camY, double camZ, float lx, float ly, float lz, boolean cull) {
		int lv = Math.max(1, Math.min(3, Settings.rainDrops));
		int q = Math.max(0, Math.min(2, Settings.quality));
		float p = Settings.rainOpt ? perf : 1f;
		float dens = DROP_K[lv] * (q == 0 ? 0.55f : q == 1 ? 0.85f : 1f) * Math.min(1f, k * 1.4f) * p;
		roofNow = now;
		float lit = Math.min(1f, flash * 1.4f);
		boolean hcull = cull && Math.abs(ly) < 0.7f;
		float hl = (float) Math.sqrt(lx * lx + lz * lz);
		float hx = hl > 1e-3f ? lx / hl : 1f, hz = hl > 1e-3f ? lz / hl : 0f;
		// ближняя зона: частые тонкие капли; дальняя: реже, длиннее и толще (глубина «стены» дождя)
		dropZone(g, now, camX, camY, camZ, hx, hz, hcull, 1.1f, 0f, 9f, dens, 1f, 1f, 1f, lit);
		if (p >= 0.50f) {
			dropZone(g, now, camX, camY, camZ, hx, hz, hcull, 2.4f, 9f, 25f, dens * 1.15f, 1.7f, 2.2f, 1.25f, lit);
		}
	}

	private static void dropZone(Gfx g, long now, double camX, double camY, double camZ, float hx, float hz, boolean hcull, float cell, float rIn, float rOut,
			float dens, float lenK, float wK, float alK, float lit) {
		float t = (float) ((now % 600000L) * 0.001);
		int cxi = (int) Math.floor(camX / cell), czi = (int) Math.floor(camZ / cell);
		int rr = (int) Math.ceil(rOut / cell) + 1;
		float rOut2 = rOut * rOut, rIn2 = rIn * rIn;
		float coarse = (rOut + cell * 1.5f) * (rOut + cell * 1.5f);
		float top = (float) camY + 16f, bottom = (float) camY - 26f, span = top - bottom;
		float len0 = 2.1f * lenK;
		float dirX = 0.17f, dirY = -1f, dirZ = 0.07f;
		float dl = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
		dirX /= dl;
		dirY /= dl;
		dirZ /= dl;
		float alphaBase = 150f * Math.min(1f, k * 2f) * alK;
		int cr = Math.round(188f + 60f * lit), cg = Math.round(204f + 44f * lit), cb = Math.round(236f + 19f * lit);
		float pr0 = dens * 0.8f;
		for (int iz = -rr; iz <= rr; iz++) {
			for (int ix = -rr; ix <= rr; ix++) {
				int wx = cxi + ix, wz = czi + iz;
				float cxr = (float) ((wx + 0.5f) * cell - camX), czr = (float) ((wz + 0.5f) * cell - camZ);
				float cd2 = cxr * cxr + czr * czr;
				if (cd2 > coarse) {
					continue;
				}
				if (hcull && cxr * hx + czr * hz < 0.087f * (float) Math.sqrt(cd2) - cell * 2f - 3f) {
					continue;
				}
				int h = wx * 0x2C1B3C6D + wz * 0x297A2D39;
				h ^= h >>> 15;
				h *= 0x85EBCA6B;
				h ^= h >>> 13;
				h *= 0xC2B2AE35;
				h ^= h >>> 16;
				if ((h & 0xFF) * (1f / 256f) > pr0) {
					continue;
				}
				float x = (wx + ((h >>> 8 & 0xFF) + 0.5f) * (1f / 256f)) * cell, z = (wz + ((h >>> 16 & 0xFF) + 0.5f) * (1f / 256f)) * cell;
				float rx = (float) (x - camX), rz = (float) (z - camZ);
				float d2 = rx * rx + rz * rz;
				if (d2 > rOut2 || d2 < rIn2 || d2 < 1f) {
					continue;
				}
				int h2 = h * 0x9E3779B1;
				h2 ^= h2 >>> 16;
				float sp = 21f + 6f * ((h2 & 0xFF) * (1f / 256f));
				float ph = (h >>> 24 & 0xFF) * (1f / 256f) + t * sp / span;
				ph -= (float) Math.floor(ph);
				float y = top - ph * span;
				if (y <= roofAt((int) Math.floor(x), (int) Math.floor(z))) {
					continue;
				}
				float len = len0 * (0.8f + 0.5f * ((h2 >>> 8 & 0xFF) * (1f / 256f)));
				float fade = 1f - d2 / rOut2;
				int al = Math.round(alphaBase * fade * (0.55f + 0.45f * ((h2 >>> 16 & 0xFF) * (1f / 256f))));
				if (al < 4) {
					continue;
				}
				DH[0] = rx;
				DH[1] = (float) (y - camY);
				DH[2] = rz;
				DT[0] = DH[0] - dirX * len;
				DT[1] = DH[1] - dirY * len;
				DT[2] = DH[2] - dirZ * len;
				float tx = -DH[0], ty = -DH[1], tz = -DH[2];
				float sx = dirY * tz - dirZ * ty, sy = dirZ * tx - dirX * tz, sz = dirX * ty - dirY * tx;
				float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
				if (sl < 1e-5f) {
					continue;
				}
				float w = 0.030f * wK / sl;
				DPL[0] = DH[0] + sx * w;
				DPL[1] = DH[1] + sy * w;
				DPL[2] = DH[2] + sz * w;
				DPR[0] = DH[0] - sx * w;
				DPR[1] = DH[1] - sy * w;
				DPR[2] = DH[2] - sz * w;
				g.tri(DT, DPL, DPR, Gfx.argb(0, cr, cg, cb), Gfx.argb(al, cr, cg, cb), Gfx.argb(al, cr, cg, cb));
			}
		}
	}
}
