package com.blackholedeath;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.zip.Inflater;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Кирки: объёмная 3D-модель клюшки-«Драйвера» (из Fortnite) вместо топора в руках.
 * Две руки держат шафт, клюшка наклонена вверх от левой стороны; при доставании она вылетает из-за спины,
 * удар: замах над головой, рубящий удар, возврат. Модель (pickaxe_driver.bin) считана из сгенерированной сетки с цветами вершин.
 */
final class Pickaxes {
	private Pickaxes() { }

	static final String DRIVER = "driver";
	static final String[] NAMES = {"Драйвер"};
	static final String[] IDS = {DRIVER};

	// ------------------------------------------------------------------ модель

	static final class Part {
		String name;
		float[] pos, nor;
		int[] col;
		byte[] mat;
		short[] idx;
		int tris;
		/** Те же треугольники, склеенные в пары-четырёхугольники (по 4 вершины): вдвое меньше вершин в буфере. */
		short[] qidx = new short[0], tidx = new short[0];
		int nq, nt;
	}

	private static Part[] parts;
	static float gripTop = 0.235f, shaftTop = 1.035f, neckTop = 1.135f;
	private static final String[] LOD_FILES = {"driver_min.bin", "driver_mid.bin", "driver_lo.bin", "driver.bin"};
	private static final Part[][] lodParts = new Part[4][];
	private static final boolean[] lodFailed = new boolean[4];
	/** Какой из уровней (0 лёгкий … 3 максимум) сейчас рисуется. */
	private static int lod = 1;
	/** Авто-режим: уровень, выбранный по замеру времени; запрет подъёма после просадки. */
	private static int autoLod = 1;
	private static float emaMs = 1f;
	private static int autoFrames;
	private static long autoBanUntil, autoLastChange;
	private static int autoBanLevel = 99;
	private static long autoBanDur = 45_000L;

	private static Part[] lodGet(int l) {
		if (lodParts[l] == null && !lodFailed[l]) {
			lodParts[l] = load(LOD_FILES[l]);
			lodFailed[l] = lodParts[l] == null;
		}
		return lodParts[l];
	}

	/** Выбирает модель по настройке «Детализация»: авто, лёгкая (7 тыс. треугольников), средняя (16 тыс.), высокая (37 тыс.), максимум (94 тыс.). */
	static synchronized boolean ensure() {
		int want = Settings.pickDetail == 0 ? autoLod : Settings.pickDetail - 1;
		for (int d = 0; d < 7; d++) {
			// сначала нужный уровень, затем более лёгкие, потом более тяжёлые
			int l = d <= want ? want - d : d;
			if (l < 0 || l > 3) {
				continue;
			}
			Part[] p = lodGet(l);
			if (p != null) {
				parts = p;
				lod = l;
				return true;
			}
		}
		return false;
	}

	/**
	 * Авто-качество: меряем, сколько мс за кадр занимает отрисовка кирки, и подбираем уровень.
	 * Больше порога — спускаемся на уровень ниже (и на время запрещаем возвращаться на тот, что не потянули);
	 * сильно меньше порога и давно ничего не менялось — осторожно пробуем уровень выше (не выше «Высокого»).
	 */
	private static void autoTune(float ms, long now) {
		if (Settings.pickDetail != 0) {
			autoFrames = 0;
			return;
		}
		if (++autoFrames < 90) {
			return;
		}
		emaMs += (ms - emaMs) * 0.06f;
		if (autoFrames < 150) {
			emaMs = ms;
			return;
		}
		float hi = 2.2f - 0.5f * autoLod;
		if (emaMs > hi && autoLod > 0 && now - autoLastChange > 700) {
			autoBanLevel = autoLod;
			autoBanDur = Math.min(900_000L, autoBanDur * 2);
			autoBanUntil = now + autoBanDur;
			autoLod--;
			autoLastChange = now;
			autoFrames = 100;
		} else if (emaMs < 0.45f * hi && autoLod < 2 && now - autoLastChange > 6000 && (autoLod + 1 < autoBanLevel || now > autoBanUntil)) {
			autoLod++;
			autoLastChange = now;
			autoFrames = 100;
		}
	}

	/** Склеивает подряд идущие треугольники с общим ребром в четырёхугольники с той же диагональю; остальные остаются треугольниками. */
	private static void pairUp(Part p) {
		short[] q = new short[p.tris * 2 + 4], t = new short[p.tris * 3 + 3];
		int nq = 0, nt = 0;
		for (int i = 0; i < p.tris; ) {
			boolean done = false;
			if (i + 1 < p.tris) {
				int a0 = p.idx[i * 3] & 0xFFFF, a1 = p.idx[i * 3 + 1] & 0xFFFF, a2 = p.idx[i * 3 + 2] & 0xFFFF;
				int b0 = p.idx[i * 3 + 3] & 0xFFFF, b1 = p.idx[i * 3 + 4] & 0xFFFF, b2 = p.idx[i * 3 + 5] & 0xFFFF;
				int[] A = {a0, a1, a2}, B = {b0, b1, b2};
				int u = -1;
				for (int k = 0; k < 3; k++) {
					if (A[k] != b0 && A[k] != b1 && A[k] != b2) {
						u = k;
					}
				}
				int w = -1;
				for (int k = 0; k < 3; k++) {
					if (B[k] != a0 && B[k] != a1 && B[k] != a2) {
						w = k;
					}
				}
				if (u >= 0 && w >= 0) {
					int pp = A[(u + 1) % 3], qq = A[(u + 2) % 3];
					int uu = A[u], ww = B[w];
					// порядок (pp, ww, qq, uu): диагональ pp-qq общая, обход как у треугольников
					q[nq * 4] = (short) pp;
					q[nq * 4 + 1] = (short) ww;
					q[nq * 4 + 2] = (short) qq;
					q[nq * 4 + 3] = (short) uu;
					nq++;
					i += 2;
					done = true;
				}
			}
			if (!done) {
				t[nt * 3] = p.idx[i * 3];
				t[nt * 3 + 1] = p.idx[i * 3 + 1];
				t[nt * 3 + 2] = p.idx[i * 3 + 2];
				nt++;
				i++;
			}
		}
		p.qidx = java.util.Arrays.copyOf(q, nq * 4);
		p.tidx = java.util.Arrays.copyOf(t, nt * 3);
		p.nq = nq;
		p.nt = nt;
	}

	private static Part[] load(String file) {
		try (InputStream in = Pickaxes.class.getResourceAsStream("/assets/blackholedeath/pickaxes/" + file)) {
			if (in == null) {
				return null;
			}
			byte[] z = in.readAllBytes();
			Inflater inf = new Inflater();
			inf.setInput(z);
			java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(z.length * 6);
			byte[] tmp = new byte[1 << 16];
			while (!inf.finished()) {
				int n = inf.inflate(tmp);
				if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
					break;
				}
				bo.write(tmp, 0, n);
			}
			inf.end();
			ByteBuffer b = ByteBuffer.wrap(bo.toByteArray());
			b.position(4);
			int n = b.getShort() & 0xFFFF;
			Part[] ps = new Part[n];
			for (int i = 0; i < n; i++) {
				Part p = new Part();
				byte[] nm = new byte[b.getShort() & 0xFFFF];
				b.get(nm);
				p.name = new String(nm, java.nio.charset.StandardCharsets.UTF_8);
				int nv = b.getInt(), nt = b.getInt();
				p.pos = new float[nv * 3];
				p.nor = new float[nv * 3];
				p.col = new int[nv];
				p.mat = new byte[nv];
				p.idx = new short[nt * 3];
				p.tris = nt;
				for (int k = 0; k < nv * 3; k++) {
					p.pos[k] = b.getShort() / 10000f;
				}
				for (int k = 0; k < nv * 3; k++) {
					p.nor[k] = b.get() / 127f;
				}
				for (int k = 0; k < nv; k++) {
					p.col[k] = b.getInt();
				}
				b.get(p.mat);
				for (int k = 0; k < nt * 3; k++) {
					p.idx[k] = b.getShort();
				}
				pairUp(p);
				ps[i] = p;
			}
			for (Part pt : ps) {
				if ("head".equals(pt.name) && pt.pos.length >= 3) {
					float[] bb = {1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f};
					for (int k = 0; k < pt.pos.length; k += 3) {
						for (int c = 0; c < 3; c++) {
							bb[c] = Math.min(bb[c], pt.pos[k + c]);
							bb[3 + c] = Math.max(bb[3 + c], pt.pos[k + c]);
						}
					}
					headBox = bb;
				}
			}
			gripTop = b.getFloat();
			shaftTop = b.getFloat();
			neckTop = b.getFloat();
			return ps;
		} catch (Throwable t) {
			return null;
		}
	}

	// ------------------------------------------------------------------ предметы

	private static Item[] tools;

	/** Номер инструмента: 0..6 топоры (дерево, камень, медь, железо, золото, алмаз, незерит), 7..13 кирки в том же порядке; иначе -1. */
	private static int axeIndex(ItemStack s) {
		if (s == null) {
			return -1;
		}
		if (tools == null) {
			tools = new Item[] {Items.WOODEN_AXE, Items.STONE_AXE, Items.COPPER_AXE, Items.IRON_AXE, Items.GOLDEN_AXE,
					Items.DIAMOND_AXE, Items.NETHERITE_AXE, Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.COPPER_PICKAXE,
					Items.IRON_PICKAXE, Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE};
		}
		for (int i = 0; i < tools.length; i++) {
			if (s.is(tools[i])) {
				return i;
			}
		}
		return -1;
	}

	private static int heldAxe(Minecraft mc) {
		int i = axeIndex(mc.player.getMainHandItem());
		return i >= 0 && !Settings.pickMap[i].isEmpty() ? i : -1;
	}

	/** Держит ли игрок сейчас инструмент, на который надета кирка (для анимации убийства). */
	static boolean holdingPick(Minecraft mc) {
		return Settings.pickOn && !Settings.vanilla && mc != null && mc.player != null && heldAxe(mc) >= 0;
	}

	/** Код кирки для клавиши подмены модели топора в инвентаре и руке (0 — нет). */
	static int code(String id) {
		return id != null && !id.isEmpty() ? 1 : 0;
	}

	// ------------------------------------------------------------------ позы
	// Поза: {Lx, Ly, Lz, Rx, Ry, Rz, roll}: где левая и правая рука (в кадре камеры: вправо, вверх, вперёд; блоки)
	// и поворот клюшки вокруг шафта (градусы). Шафт идёт по линии через обе руки.
	private static final int NP = 7;

	static final float[] IDLE = {-0.51f, -0.27f, 0.50f, 0.15f, 0.02f, 0.80f, 60f};

	/** Левая рука держит ближе к рукояти: на какой доле длины шафта от торца. */
	static final float SL = 0.06f;

	// ключ: {t, 7 значений позы, easing к следующему ключу}; easing: 0 плавно, 1 разгон, 2 торможение, 3 линейно, 4 с «пружиной»
	private static final float[][] DRAW = {
			{0.00f, -0.60f, -1.10f, -0.30f, 0.20f, -0.60f, -0.40f, 0f, 1},
			{0.17f, -0.55f, -0.40f, 0.00f, 0.30f, 0.20f, 0.10f, 40f, 0},
			{0.31f, -0.34f, -0.04f, 0.50f, -0.05f, 0.47f, 0.75f, 75f, 0},
			{0.45f, -0.37f, -0.11f, 0.50f, 0.12f, 0.28f, 0.80f, 70f, 2},
			{0.60f, -0.53f, -0.28f, 0.50f, 0.22f, 0.07f, 0.80f, 58f, 0},
			{0.80f, -0.51f, -0.27f, 0.50f, 0.15f, 0.02f, 0.80f, 60f, 0},
	};

	static final float DRAW_LEN = 0.80f;

	/**
	 * Осмотр: раз в 50 секунд персонаж, не меняя положение кирки, подносит её чуть ближе, прокручивает вокруг шафта (полный оборот)
	 * и перехватывает руками: правая скользит вниз по шафту и возвращается, левая слегка поднимается.
	 * R = L + d·s — правая рука остаётся на той же линии шафта, поэтому клюшка не «уезжает».
	 */
	private static final float[][] INSPECT = {
			{0.00f, -0.51f, -0.27f, 0.50f, 0.15f, 0.02f, 0.80f, 60f, 0},
			{0.40f, -0.515f, -0.280f, 0.485f, 0.092f, -0.013f, 0.761f, 40f, 1},
			{0.90f, -0.505f, -0.255f, 0.475f, 0.049f, -0.011f, 0.727f, 230f, 2},
			{1.40f, -0.512f, -0.270f, 0.495f, 0.161f, 0.026f, 0.801f, 420f, 0},
			{1.95f, -0.51f, -0.27f, 0.50f, 0.15f, 0.02f, 0.80f, 420f, 0},
	};
	static final float INSPECT_LEN = 1.95f;
	static final long INSPECT_EVERY_MS = 50_000L;

	private static final float[][] SWING = {
			{0.00f, 0, 0, 0, 0, 0, 0, 0, 0},   // стартовая поза подставляется из текущей
			{0.12f, -0.45f, -0.19f, 0.50f, 0.05f, 0.22f, 0.80f, 66f, 0},
			{0.22f, -0.34f, -0.04f, 0.50f, -0.05f, 0.47f, 0.75f, 78f, 1},
			{0.265f, -0.33f, -0.02f, 0.50f, -0.06f, 0.49f, 0.75f, 78f, 0},
			{0.31f, -0.31f, -0.11f, 0.50f, 0.21f, -0.27f, 0.85f, 40f, 2},
			{0.38f, -0.19f, -0.18f, 0.50f, 0.25f, -0.42f, 0.80f, 40f, 0},
			{0.52f, -0.50f, -0.25f, 0.50f, 0.15f, 0.00f, 0.80f, 55f, 2},
			{0.72f, -0.51f, -0.27f, 0.50f, 0.15f, 0.02f, 0.80f, 60f, 0},
	};

	static final float SWING_LEN = 0.72f, T_IMPACT = 0.31f, T_WHOOSH = 0.13f;

	private static float ease(int type, float u) {
		u = Math.max(0f, Math.min(1f, u));
		switch (type) {
			case 1:
				return (float) Math.pow(u, 2.3);
			case 2:
				return 1f - (float) Math.pow(1f - u, 2.3);
			case 3:
				return u;
			case 4: {
				float c1 = 1.7f, c3 = c1 + 1f, v = u - 1f;
				return 1f + c3 * v * v * v + c1 * v * v;
			}
			default:
				return u * u * (3f - 2f * u);
		}
	}

	static void sample(float[][] k, float t, float[] out) {
		int n = k.length;
		if (t <= k[0][0]) {
			System.arraycopy(k[0], 1, out, 0, NP);
			return;
		}
		for (int i = 0; i < n - 1; i++) {
			if (t < k[i + 1][0]) {
				float u = (t - k[i][0]) / (k[i + 1][0] - k[i][0]);
				float e = ease((int) k[i][NP + 1], u);
				for (int j = 0; j < NP; j++) {
					out[j] = k[i][1 + j] + (k[i + 1][1 + j] - k[i][1 + j]) * e;
				}
				return;
			}
		}
		System.arraycopy(k[n - 1], 1, out, 0, NP);
	}

	/** Поза для картинок-превью и проверки: имя анимации и время в секундах. */
	static float[] poseAt(String anim, float t) {
		float[] o = new float[NP];
		switch (anim) {
			case "draw" -> sample(DRAW, t, o);
			case "inspect" -> sample(INSPECT, t, o);
			case "swing" -> {
				float[][] k = SWING.clone();
				k[0] = new float[NP + 2];
				System.arraycopy(IDLE, 0, k[0], 1, NP);
				sample(k, t, o);
			}
			default -> System.arraycopy(IDLE, 0, o, 0, NP);
		}
		return o;
	}

	// ------------------------------------------------------------------ рисование

	static final float BASE_SCALE = 1.7f;

	/** Единичный вектор шафта (от торца к головке) по двум рукам. */
	private static float[] shaftDir(float[] p) {
		float dx = p[3] - p[0], dy = p[4] - p[1], dz = p[5] - p[2];
		float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (l < 1e-4f) {
			return new float[] {0f, 1f, 0f};
		}
		return new float[] {dx / l, dy / l, dz / l};
	}

	private static final float[] SH_L = {-1.00f, -1.10f, 0.20f}, SH_R = {0.85f, -1.10f, 0.20f};

	/** Рука: ящик как в ножах (кожа у кисти, рукав у плеча), растянут от плеча до кулака на шафте. */
	private static void arm(Gfx g, float[] hand, int side) {
		float[] sh = side == 0 ? SH_L : SH_R;
		float ux = hand[0] - sh[0], uy = hand[1] - sh[1], uz = 0.25f;
		float l = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (l < 0.05f) {
			return;
		}
		ux /= l;
		uy /= l;
		uz /= l;
		// длина видимого предплечья: не длиннее 0.62 м и не ближе z=0.30 к камере (иначе рука закрывает весь экран)
		float len = Math.min(l, 0.95f);
		if (uz > 0.01f) {
			len = Math.min(len, Math.max(0f, (hand[2] - 0.42f) / uz));
		}
		if (len < 0.12f || hand[1] / Math.max(0.05f, hand[2]) > 0.62f) {
			return;
		}
		g.push();
		g.translate(hand[0] + ux * 0.07f, hand[1] + uy * 0.07f, hand[2] + uz * 0.07f);
		g.m.rotateY((float) Math.atan2(ux, uz));
		g.m.rotateX((float) Math.acos(Math.max(-1f, Math.min(1f, uy))));
		float ap = 0.0563f;
		float k = 0.82f * (0.55f + Math.max(0f, hand[2] - 0.55f) * 0.25f) / 0.55f;
		g.scale(ap * k * 0.70f, ap * Math.min(1f, len / (ap * 14f)), ap * k * 0.70f);
		g.translate(0f, -Knives.armEnd(), 0f);
		Knives.arm(g, side);
		g.pop();
	}

	// Позы заданы в метрах для экрана 16:9 и FOV 70. Под реальный размер окна и FOV руки сдвигаются по экрану
	// пропорционально, чтобы кулаки всегда стояли у левого и правого края.
	private static float aspect = 16f / 9f, tanHalf = (float) Math.tan(Math.toRadians(35));
	private static long lastView = -100000L;
	private static final float REF_TANA = (float) (Math.tan(Math.toRadians(35)) * 16.0 / 9.0), REF_TAN = (float) Math.tan(Math.toRadians(35));

	private static void updateView(Minecraft mc, long now) {
		if (now - lastView < 500L) {
			return;
		}
		lastView = now;
		try {
			Object win = mc.getClass().getMethod("getWindow").invoke(mc);
			int w = ((Number) win.getClass().getMethod("getWidth").invoke(win)).intValue();
			int h = ((Number) win.getClass().getMethod("getHeight").invoke(win)).intValue();
			if (w > 0 && h > 0) {
				aspect = Math.max(1f, Math.min(3.5f, (float) w / h));
			}
		} catch (Throwable ignore) {
		}
		try {
			Object opts = mc.getClass().getField("options").get(mc);
			Object fo = opts.getClass().getMethod("fov").invoke(opts);
			Object v = fo.getClass().getMethod("get").invoke(fo);
			double f = ((Number) v).doubleValue();
			if (f >= 30 && f <= 130) {
				tanHalf = (float) Math.tan(Math.toRadians(f / 2));
			}
		} catch (Throwable ignore) {
		}
	}

	private static float[] scaled(float[] p) {
		float[] o = p.clone();
		float fx = aspect * tanHalf / REF_TANA, fy = tanHalf / REF_TAN;
		o[0] *= fx;
		o[3] *= fx;
		o[1] *= fy;
		o[4] *= fy;
		return o;
	}

	/** Рисует клюшку и руки по позе в кадре камеры (вправо, вверх, вперёд). Размер: множитель к BASE_SCALE. */
	static void drawPose(Gfx g, float[] p, boolean hands, float size) {
		if (!ensure()) {
			return;
		}
		Gfx.skyBright = Settings.pickBright;
		float sc = BASE_SCALE * size;
		p = hands ? scaled(p) : p;
		float[] d = shaftDir(p);
		float back = SL * shaftTop * sc;
		float bx = p[0] - d[0] * back, by = p[1] - d[1] * back, bz = p[2] - d[2] * back;
		if (hands && Settings.pickHands) {
			arm(g, new float[] {p[0], p[1], p[2]}, 0);
			arm(g, new float[] {p[3], p[4], p[5]}, 1);
		}
		g.push();
		g.translate(bx, by, bz);
		g.m.rotateY((float) Math.atan2(d[0], d[2]));
		g.m.rotateX((float) Math.acos(Math.max(-1f, Math.min(1f, d[1]))));
		g.m.rotateY((float) Math.toRadians(p[6]));
		g.scale(sc, sc, sc);
		for (Part pt : parts) {
			// в майнкрафтовских руках-ящиках настоящая тонкая трубка терялась бы: древко и рукоять делаем плотнее
			float th = "grip".equals(pt.name) ? 1.45f : "shaft".equals(pt.name) ? 1.25f : 1f;
			if (th != 1f) {
				g.push();
				g.scale(th, 1f, th);
			}
			if (Settings.pickReflect) {
				g.meshShadedSky(pt.pos, pt.nor, pt.col, pt.mat, pt.qidx, pt.nq, pt.tidx, pt.nt);
			} else {
				g.meshShaded(pt.pos, pt.nor, pt.col, pt.mat, pt.idx, pt.tris, 0.58f, 0.5f);
			}
			if (th != 1f) {
				g.pop();
			}
		}
		g.pop();
	}

	/** Границы головки в системе клюшки (метры при масштабе 1): minX, minY, minZ, maxX, maxY, maxZ. */
	private static float[] headBox = {-0.03f, 0.98f, -0.10f, 0.15f, 1.13f, 0.04f};

	/** Дальний (плечевой) конец видимой части руки или null, если рука не рисуется. Те же правила, что в arm(). */
	private static float[] armTail(float[] hand, int side) {
		float[] sh = side == 0 ? SH_L : SH_R;
		float ux = hand[0] - sh[0], uy = hand[1] - sh[1], uz = 0.25f;
		float l = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (l < 0.05f) {
			return null;
		}
		ux /= l;
		uy /= l;
		uz /= l;
		float len = Math.min(l, 0.95f);
		if (uz > 0.01f) {
			len = Math.min(len, Math.max(0f, (hand[2] - 0.42f) / uz));
		}
		if (len < 0.12f || hand[1] / Math.max(0.05f, hand[2]) > 0.62f) {
			return null;
		}
		return new float[] {hand[0] - ux * len, hand[1] - uy * len, hand[2] - uz * len};
	}

	/**
	 * Точки клюшки и рук (вправо, вверх, вперёд от камеры, в блоках) для проверки стен: торец, шафт по всей длине,
	 * все восемь углов головки, кулаки и концы рук. Считаются тем же поворотом, каким рисуется модель.
	 */
	private static float[][] clearPts(float[] p, float size) {
		float sc = BASE_SCALE * size;
		p = scaled(p);
		float[] d = shaftDir(p);
		float back = SL * shaftTop * sc;
		float bx = p[0] - d[0] * back, by = p[1] - d[1] * back, bz = p[2] - d[2] * back;
		double ay = Math.atan2(d[0], d[2]), ax = Math.acos(Math.max(-1f, Math.min(1f, d[1]))), rl = Math.toRadians(p[6]);
		float cy = (float) Math.cos(ay), sy = (float) Math.sin(ay), cx = (float) Math.cos(ax), sx = (float) Math.sin(ax);
		float cr = (float) Math.cos(rl), sr = (float) Math.sin(rl);
		float[] hb = headBox;
		float[] ys = {0f, 0.22f, 0.48f, 0.74f, 0.98f};
		float[][] loc = new float[ys.length + 8][];
		for (int i = 0; i < ys.length; i++) {
			loc[i] = new float[] {0f, ys[i], 0f};
		}
		int n = ys.length;
		for (int i = 0; i < 8; i++) {
			loc[n++] = new float[] {(i & 1) == 0 ? hb[0] : hb[3], (i & 2) == 0 ? hb[1] : hb[4], (i & 4) == 0 ? hb[2] : hb[5]};
		}
		boolean arms = Settings.pickHands;
		float[] hl = {p[0], p[1], p[2]}, hr = {p[3], p[4], p[5]};
		float[] tl = arms ? armTail(hl, 0) : null, tr = arms ? armTail(hr, 1) : null;
		float[][] o = new float[loc.length + 2 + (tl != null ? 2 : 0) + (tr != null ? 2 : 0)][];
		int k = 0;
		for (float[] q : loc) {
			float x = q[0] * sc, y = q[1] * sc, z = q[2] * sc;
			float x1 = cr * x + sr * z, z1 = -sr * x + cr * z;
			float y2 = cx * y - sx * z1, z2 = sx * y + cx * z1;
			float x3 = cy * x1 + sy * z2, z3 = -sy * x1 + cy * z2;
			o[k++] = new float[] {bx + x3, by + y2, bz + z3};
		}
		o[k++] = hl;
		o[k++] = hr;
		if (tl != null) {
			o[k++] = tl;
			o[k++] = new float[] {(tl[0] + hl[0]) * 0.5f, (tl[1] + hl[1]) * 0.5f, (tl[2] + hl[2]) * 0.5f};
		}
		if (tr != null) {
			o[k++] = tr;
			o[k++] = new float[] {(tr[0] + hr[0]) * 0.5f, (tr[1] + hr[1]) * 0.5f, (tr[2] + hr[2]) * 0.5f};
		}
		return o;
	}

	// ------------------------------------------------------------------ состояние и событие

	private static int cur = -1;
	private static long drawT0 = -1, swingT0 = -1, useT0 = -1000000L, inspectT0 = -1, inspectDue = -1, lastBusy;
	private static final float[] live = IDLE.clone();
	private static final float[] tmp = new float[NP];
	private static final float[][] swingKeys = new float[SWING.length][];
	private static boolean sndDraw, sndWhoosh, sndHit;
	private static long lastSwingStart = -100000L;
	private static float swingSpd = 1f;
	private static float lastSwing;
	private static float sink = 1f;
	private static boolean active;

	static boolean shown() {
		return active;
	}

	private static void playSound(Minecraft mc, net.minecraft.sounds.SoundEvent ev, float vol, float pitch) {
		if (!Settings.pickSounds || mc.level == null || mc.player == null) {
			return;
		}
		Vec3 p = mc.player.getEyePosition();
		Sounds.play(mc.level, ev, p.x, p.y, p.z, vol, pitch);
	}

	/** Удар по мобу (из AttackEntityCallback). */
	static void onAttackEntity(Minecraft mc, Entity e) {
		if (!active || mc == null) {
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		if (now - lastHitSound < 60) {
			return;
		}
		lastHitSound = now;
		playSound(mc, Sounds.PICK_HIT, 1.0f, 0.97f + (float) Math.random() * 0.06f);
	}

	private static long lastHitSound;

	// ------------------------------------------------------------------ звуки добычи Fortnite
	// Каждый сломанный блок играет следующую из 8 записей Fortnite ровно так, как они звучат в оригинале (без изменения громкости,
	// тона и обработки). После восьмой — снова с первой. Если после последнего блока прошло больше 8 секунд, счёт начинается с первой.
	// Следующая запись не начинается, пока не закончилась предыдущая: если блок сломан, пока она играет, он встаёт в очередь
	// (не больше одного) и звучит сразу после неё.

	private static final long NONE = Long.MIN_VALUE;
	private static long mineKey = NONE, mineSeen, mineCheck, mineBusyUntil, lastBreak = -100000L, mineRingAt = NONE, attackDownSince = NONE;
	/** Зажатая дольше этого кнопка атаки = ломаем блок, а не постукиваем. */
	private static final long HOLD_MINE_MS = 250L;
	/** Сколько сломанных блоков ждут своей записи (пока играет предыдущая). Не больше одного: запись не отстаёт от вас больше чем на одну. */
	private static int minePending;
	/** Через сколько миллисекунд без сломанных блоков лестница начинается заново. */
	private static final long VEIN_RESET_MS = 8000L;
	/** Номер следующей записи (0..7). */
	private static int veinIdx;
	private static final int MINE_QUEUE_MAX = 1;
	private static Object minePos;
	/** Длина записей в мс (все восемь одинаковой длины). */
	private static final float MINE_CLIP_MS = 800f;
	private static java.lang.reflect.Method mHitPos, mAsLong, mGetState, mIsAir;
	private static boolean mineReflFailed;

	private static void mineReset() {
		mineKey = NONE;
		mineRingAt = NONE;
		minePos = null;
	}

	private static Object targetBlockPos(Minecraft mc) {
		try {
			Object hr = Minecraft.class.getField("hitResult").get(mc);
			if (hr == null) {
				return null;
			}
			Object type = hr.getClass().getMethod("getType").invoke(hr);
			if (!"BLOCK".equals(((Enum<?>) type).name())) {
				return null;
			}
			if (mHitPos == null) {
				mHitPos = hr.getClass().getMethod("getBlockPos");
			}
			return mHitPos.invoke(hr);
		} catch (Throwable t) {
			mineReflFailed = true;
			return null;
		}
	}

	private static boolean blockGone(Minecraft mc, Object pos) {
		try {
			if (mGetState == null) {
				mGetState = mc.level.getClass().getMethod("getBlockState", Class.forName("net.minecraft.core.BlockPos"));
			}
			Object st = mGetState.invoke(mc.level, pos);
			if (st == null) {
				return false;
			}
			if (mIsAir == null) {
				mIsAir = st.getClass().getMethod("isAir");
			}
			return (Boolean) mIsAir.invoke(st);
		} catch (Throwable t) {
			mineReflFailed = true;
			return false;
		}
	}

	/** Играет запись номер idx (0..7, как в оригинале: одна за другой); следующая сможет начаться только после её конца. */
	private static void playMine(Minecraft mc, int idx, long now) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		Vec3 p = mc.player.getEyePosition();
		Sounds.play(mc.level, Sounds.FN_MINE[Math.max(0, Math.min(7, idx))], p.x, p.y, p.z, 1.0f, 1.0f);
		mineBusyUntil = now + (long) MINE_CLIP_MS + 15L;
	}

	/** Блок сломан: следующая по счёту запись. Если предыдущая ещё играет — блок встаёт в очередь и звучит сразу, как та закончится. */
	private static void onBlockBroken(Minecraft mc, long now, boolean onRing) {
		if (!onRing) {
			return;
		}
		if (now - lastBreak > VEIN_RESET_MS) {
			veinIdx = 0;
			minePending = 0;
		}
		lastBreak = now;
		if (now >= mineBusyUntil) {
			playMine(mc, veinIdx, now);
			veinIdx = (veinIdx + 1) % 8;
		} else if (minePending < MINE_QUEUE_MAX) {
			minePending++;
		}
	}

	/** Если запись закончилась, а блоки за это время ломались — сразу запускает следующую. */
	private static void drainMineQueue(Minecraft mc, long now) {
		if (minePending > 0 && now >= mineBusyUntil) {
			minePending--;
			playMine(mc, veinIdx, now);
			veinIdx = (veinIdx + 1) % 8;
		}
	}

	/** Нужно ли целиться в круг, чтобы сломанный блок дал нарастающий звук. */
	private static boolean ringRequired() {
		return Settings.pickMineRing && Settings.pickRing && HarvestRing.working();
	}

	/** Прицел был на круге этого блока в последние ~0.7 с перед поломкой (или круг не нужен). */
	private static boolean ringOk(long now) {
		return !ringRequired() || (mineRingAt != NONE && now - mineRingAt <= 700L);
	}

	/** Кнопка зажата достаточно давно, чтобы считать это ломанием блока, а не постукиванием. */
	private static boolean holdMining(long now) {
		return attackDownSince != NONE && now - attackDownSince >= HOLD_MINE_MS;
	}

	/** Вызывать каждый кадр, пока в руке кира. */
	private static void mineSounds(Minecraft mc, long now) {
		if (KnifeAssist.attackHeld()) {
			if (attackDownSince == NONE) {
				attackDownSince = now;
			}
		} else {
			attackDownSince = NONE;
		}
		if (!Settings.pickMineSnd || mineReflFailed) {
			minePending = 0;
			mineReset();
			return;
		}
		drainMineQueue(mc, now);
		Object pos = KnifeAssist.attackHeld() ? targetBlockPos(mc) : null;
		if (pos != null) {
			long key;
			try {
				if (mAsLong == null) {
					mAsLong = pos.getClass().getMethod("asLong");
				}
				key = ((Number) mAsLong.invoke(pos)).longValue();
			} catch (Throwable t) {
				mineReflFailed = true;
				return;
			}
			if (key != mineKey) {
				// прицел ушёл на другой блок: если прежний уже исчез — это поломка (прицел мог перескочить на блок за ним раньше проверки)
				if (mineKey != NONE && minePos != null && blockGone(mc, minePos)) {
					onBlockBroken(mc, now, ringOk(now));
				}
				// ломаем другой блок; если прицел ещё на только что сломанном (воздух) — не считаем
				mineKey = key;
				mineRingAt = NONE;
				minePos = blockGone(mc, pos) ? null : pos;
			}
			mineSeen = now;
			if (HarvestRing.onRingBlock == key && now - HarvestRing.onRingAt <= 150L) {
				mineRingAt = now;
			}
		}
		// блок, который ломали, исчез: засчитываем поломку
		if (mineKey != NONE && minePos != null && now - mineCheck >= 40L) {
			mineCheck = now;
			if (blockGone(mc, minePos)) {
				onBlockBroken(mc, now, ringOk(now));
				mineReset();
				return;
			}
		}
		if (mineKey != NONE && now - mineSeen > 1500L) {
			mineReset();
		}
	}

	private static float useBump(long now) {
		float u = (now - useT0) / 320f;
		return u < 0f || u >= 1f ? 0f : (float) Math.sin(Math.PI * u);
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (!Settings.pickOn || Settings.vanilla || mc.player == null || !Tracker.PLAYER.init) {
			active = false;
			cur = -1;
			attackDownSince = NONE;
			minePending = 0;
			return;
		}
		int idx = heldAxe(mc);
		if (idx < 0 || !ensure()) {
			active = false;
			cur = -1;
			attackDownSince = NONE;
			minePending = 0;
			return;
		}
		active = true;
		float a = Tracker.alpha(now);
		float sw = Knives.attackAnim(mc, a);
		KnifeAssist.pollKeys(mc, now);
		mineSounds(mc, now);
		if (idx != cur) {
			cur = idx;
			mineReset();
			inspectT0 = -1;
			inspectDue = now + INSPECT_EVERY_MS;
			lastBusy = now;
			drawT0 = now;
			swingT0 = -1;
			sndDraw = false;
			lastSwing = 0f;
			System.arraycopy(IDLE, 0, live, 0, NP);
		}
		// взмах: начало нового взмаха — либо прогресс упал к нулю и снова пошёл, либо сбросился «скачком»
		// (при непрерывной ломке блоков следующий взмах начинается сразу, без паузы)
		boolean newSwing = sw > 0.001f && (lastSwing <= 0.001f || sw < lastSwing - 0.25f);
		if (newSwing) {
			if (KnifeAssist.isUseSwing(now)) {
				useT0 = now;
			} else if (swingT0 < 0 || (now - swingT0) > 110L) {
				float spd = Settings.pickSwingSpeed;
				// спам: чтобы каждый взмах успевал «дойти» до удара (и дать звук), ускоряем при частых кликах
				float gap = (now - lastSwingStart) / 1000f;
				if (gap < 0.9f && gap > 0.05f) {
					spd = Math.min(4f, Math.max(spd, T_IMPACT / (0.8f * gap)));
				}
				swingSpd = spd;
				lastSwingStart = now;
				swingT0 = now;
				drawT0 = -1;
				inspectT0 = -1;
				// после осмотра угол поворота может быть «накручен»: берём ту же позицию по кратчайшему пути
				live[6] = 60f + (float) (((live[6] - 60f) % 360f + 540f) % 360f - 180f);
				swingKeys[0] = new float[NP + 2];
				System.arraycopy(live, 0, swingKeys[0], 1, NP);
				for (int i = 1; i < SWING.length; i++) {
					swingKeys[i] = SWING[i];
				}
				sndWhoosh = false;
				sndHit = false;
			}
		}
		lastSwing = sw;
		// занята ли кирка: взмах, доставание, ломка блока
		if (sw > 0.001f || swingT0 >= 0 || drawT0 >= 0 || KnifeAssist.attackHeld()) {
			lastBusy = now;
		}
		if (Settings.pickInspect && inspectT0 < 0 && inspectDue > 0 && now >= inspectDue && now - lastBusy > 500L && sink > 0.9f) {
			inspectT0 = now;
			inspectDue = now + INSPECT_EVERY_MS;
		}

		updateView(mc, now);
		SkyEnv.update(mc, now);
		SkyEnv.tick(now);
		float[] pose = tmp;
		if (swingT0 >= 0) {
			float t = (now - swingT0) / 1000f * swingSpd;
			if (t >= SWING_LEN) {
				swingT0 = -1;
			} else {
				sample(swingKeys, t, pose);
				if (!sndWhoosh && t >= T_WHOOSH) {
					sndWhoosh = true;
					// по воздуху — тот же звук, что при доставании; по блоку/мобу — звук удара (ниже)
					double[] hit0 = new double[3];
					int tk = KnifeAssist.target(mc, hit0);
					boolean near = false;
					if (tk == 1 || tk == 2) {
						double dx = hit0[0] - cam.x, dy = hit0[1] - cam.y, dz = hit0[2] - cam.z;
						near = dx * dx + dy * dy + dz * dz < (tk == 1 ? 5.3 * 5.3 : 4.6 * 4.6);
					}
					if (!near) {
						playSound(mc, Sounds.PICK_DRAW, 0.9f, 0.97f + (float) Math.random() * 0.06f);
					}
				}
				if (!sndHit && t >= T_IMPACT) {
					sndHit = true;
					double[] hit = new double[3];
					if (KnifeAssist.target(mc, hit) == 1) {
						double dx = hit[0] - cam.x, dy = hit[1] - cam.y, dz = hit[2] - cam.z;
						if (dx * dx + dy * dy + dz * dz < 5.3 * 5.3) {
							HarvestRing.pulse(now);
						}
						// при ломании блока (кнопка зажата) удар не звучит — только при постукивании
						if (dx * dx + dy * dy + dz * dz < 5.3 * 5.3 && now - lastHitSound >= 60 && Settings.pickHitSnd && !holdMining(now)) {
							lastHitSound = now;
							playSound(mc, Sounds.PICK_HIT, 1.0f, 0.95f + (float) Math.random() * 0.1f);
						}
					}
				}
			}
		}
		if (swingT0 < 0) {
			if (drawT0 >= 0 && (now - drawT0) / 1000f * Settings.pickSpeed < DRAW_LEN) {
				float t = (now - drawT0) / 1000f * Settings.pickSpeed;
				sample(DRAW, t, pose);
				if (!sndDraw && t >= 0.04f) {
					sndDraw = true;
					playSound(mc, Sounds.PICK_DRAW, 0.9f, 1f);
				}
			} else if (inspectT0 >= 0 && (now - inspectT0) / 1000f < INSPECT_LEN) {
				drawT0 = -1;
				sample(INSPECT, (now - inspectT0) / 1000f, pose);
			} else {
				drawT0 = -1;
				inspectT0 = -1;
				System.arraycopy(IDLE, 0, pose, 0, NP);
				// лёгкое покачивание при дыхании
				double ph = now / 1000.0;
				float bob = (float) (0.006 * Math.sin(ph * 1.7));
				pose[1] += bob;
				pose[4] += bob;
			}
		}
		System.arraycopy(pose, 0, live, 0, NP);
		float ub = useBump(now);
		if (ub > 0f) {
			for (int i = 0; i < 6; i += 3) {
				pose[i + 1] -= 0.05f * ub;
				pose[i + 2] += 0.07f * ub;
			}
		}

		Tracker.Snap p = Tracker.PLAYER;
		boolean first = KnifeAssist.firstPerson(mc, cam);
		float size = Settings.pickSize;
		Gfx.skyBright = Settings.pickBright;
		long t0n = System.nanoTime();
		float oldAmbient = g.ambient;
		g.ambient = 1f;
		g.push();
		if (first) {
			float yaw = Knives.lerpAngleDeg(p.pyaw, p.cyaw, a), pitch = p.ppitch + (p.cpitch - p.ppitch) * a;
			float[] va = Knives.viewAnglesOf(mc, a);
			if (va != null) {
				yaw = va[0];
				pitch = va[1];
			}
			g.world(cam.x, cam.y, cam.z);
			g.rotY(-(float) Math.toRadians(yaw));
			g.rotX((float) Math.toRadians(pitch));
			Knives.setBasis(g, yaw, pitch);
			float sinkT = KnifeAssist.clearScale(mc, cam, yaw, pitch, clearPts(pose, size), 0.12f, 0.07);
			sink += (sinkT - sink) * (sinkT < sink ? 0.75f : 0.25f);
			g.scale(sink, sink, sink);
			g.scale(-1f, 1f, 1f);
			drawPose(g, pose, true, size);
		} else {
			double px = p.x(a), py = p.y(a), pz = p.z(a);
			g.world(px, py, pz);
			g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
			Knives.setBasis(g, Tracker.bodyYaw, 0f);
			boolean sneak = mc.player.isShiftKeyDown();
			g.translate(0f, (sneak ? 1.27f : 1.62f) - 0.28f, 0f);
			g.scale(0.55f, 0.55f, 0.55f);
			g.scale(-1f, 1f, 1f);
			drawPose(g, pose, false, size);
		}
		g.pop();
		g.ambient = oldAmbient;
		autoTune((System.nanoTime() - t0n) / 1_000_000f, now);
	}
}
