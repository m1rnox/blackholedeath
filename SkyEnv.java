package com.blackholedeath;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Окружение для отражений на кирке: небо с градиентом, горизонтом, облаками, солнце или луна, земля, погода и свет вокруг игрока.
 * Всё читается из игрового мира (время суток, дождь, измерение, освещённость), поэтому металл отражает то, что вокруг,
 * и при повороте головы блики и отражения движутся по клюшке. Любое чтение из мира защищено: при ошибке остаётся дневное небо.
 */
final class SkyEnv {
	private SkyEnv() { }

	/** Направление на солнце (ночью — на луну) в мировых осях и сила света. */
	static float sx = 0.55f, sy = 0.80f, sz = 0.22f;
	static float sunI = 1f;
	static final float[] sunC = {1.00f, 0.94f, 0.82f};
	static final float[] zen = {0.20f, 0.42f, 0.92f};
	static final float[] hor = {0.70f, 0.82f, 0.98f};
	static final float[] gnd = {0.075f, 0.090f, 0.045f};
	/** Доля неба, видимого игроку (0 — пещера, 1 — открытое небо), и яркость блочного света (факелы, лава). */
	static float skyVis = 1f, blockVis = 0f;
	static float rain = 0f;
	static float cloud = 0.55f;
	/** Измерение игрока: 0 обычный мир, 1 Незер, 2 Энд (обновляется вместе с погодой). */
	static int dimId = 0;
	private static float cloudX, cloudZ;
	private static boolean nightLight;

	private static boolean test;
	private static long last = -100000L;
	private static long lastTick;

	/** Фиксирует окружение для проверочной картинки: время суток (0..24000), дождь, небо, блочный свет, измерение. */
	static void setTest(float dayTime, float rainK, float sky, float block, int dim) {
		test = true;
		compute(dayTime, rainK, dim);
		skyVis = sky;
		blockVis = block;
	}

	// ------------------------------------------------------------------ чтение мира

	private static Method mDay, mRain, mThunder, mBright, mDim, mContaining;
	private static Object layerSky, layerBlock;
	private static boolean probed;
	private static boolean lightOk = true;

	private static void probe(Object lvl) {
		probed = true;
		Class<?> c = lvl.getClass();
		try {
			mDay = c.getMethod("getDayTime");
			if (mDay.getReturnType() != long.class) {
				mDay = null;
			}
		} catch (Throwable ignore) {
		}
		if (mDay == null) {
			for (Method m : c.getMethods()) {
				if (m.getParameterCount() == 0 && m.getReturnType() == long.class && !Modifier.isStatic(m.getModifiers())
						&& m.getName().toLowerCase().matches(".*(daytime|clocktime|timeofday).*")) {
					mDay = m;
					break;
				}
			}
		}
		// если время суток найти не удалось — считаем, что день (раньше брали игровое время, из-за чего кирка могла «жить» в ночи)
		try {
			mRain = c.getMethod("getRainLevel", float.class);
		} catch (Throwable ignore) {
		}
		try {
			mThunder = c.getMethod("getThunderLevel", float.class);
		} catch (Throwable ignore) {
		}
		try {
			mDim = c.getMethod("dimension");
		} catch (Throwable ignore) {
		}
		try {
			@SuppressWarnings({"unchecked", "rawtypes"})
			Class<? extends Enum> ll = (Class<? extends Enum>) Class.forName("net.minecraft.world.level.LightLayer");
			layerSky = Enum.valueOf(ll, "SKY");
			layerBlock = Enum.valueOf(ll, "BLOCK");
			Class<?> bp = Class.forName("net.minecraft.core.BlockPos");
			mContaining = bp.getMethod("containing", double.class, double.class, double.class);
			for (Method m : c.getMethods()) {
				if (m.getName().equals("getBrightness") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == ll) {
					mBright = m;
					break;
				}
			}
			if (mBright == null) {
				lightOk = false;
			}
		} catch (Throwable t) {
			lightOk = false;
		}
	}

	/** Раз в ~120 мс перечитывает время суток, погоду, измерение и освещённость у игрока. */
	static void update(Minecraft mc, long now) {
		if (test || mc == null || mc.level == null || mc.player == null || now - last < 120L) {
			return;
		}
		last = now;
		Object lvl = mc.level;
		try {
			if (!probed) {
				probe(lvl);
			}
			float dayTime = 6000f;
			if (mDay != null) {
				dayTime = (float) (((Number) mDay.invoke(lvl)).longValue() % 24000L);
			}
			float rn = 0f;
			if (mRain != null) {
				rn = ((Number) mRain.invoke(lvl, 1f)).floatValue();
			}
			if (mThunder != null) {
				rn = Math.min(1f, rn + 0.35f * ((Number) mThunder.invoke(lvl, 1f)).floatValue());
			}
			int dim = 0;
			if (mDim != null) {
				String ds = String.valueOf(mDim.invoke(lvl)).toLowerCase();
				dim = ds.contains("nether") ? 1 : ds.contains("end") ? 2 : 0;
			}
			dimId = dim;
			compute(dayTime, rn, dim);
			float sv = 1f, bv = 0f;
			if (lightOk && mBright != null) {
				try {
					Vec3 e = mc.player.getEyePosition();
					Object pos = mContaining.invoke(null, e.x, e.y, e.z);
					int sl = ((Number) mBright.invoke(lvl, layerSky, pos)).intValue();
					int bl = ((Number) mBright.invoke(lvl, layerBlock, pos)).intValue();
					sv = Math.max(0f, Math.min(1f, sl / 15f));
					bv = Math.max(0f, Math.min(1f, bl / 15f));
					if (dim != 0) {
						sv = 1f;
					}
				} catch (Throwable t) {
					lightOk = false;
				}
			}
			float k = lastTick == 0L ? 1f : 0.22f;
			lastTick = now;
			skyVis += (sv - skyVis) * k;
			blockVis += (bv - blockVis) * k;
		} catch (Throwable t) {
			// остаётся предыдущее состояние
		}
	}

	private static float sm(float a, float b, float x) {
		float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
		return t * t * (3f - 2f * t);
	}

	private static void mix(float[] o, float[] a, float[] b, float t) {
		for (int i = 0; i < 3; i++) {
			o[i] = a[i] + (b[i] - a[i]) * t;
		}
	}

	private static final float[] DAY_Z = {0.20f, 0.42f, 0.92f}, DAY_H = {0.70f, 0.82f, 0.98f};
	private static final float[] NIGHT_Z = {0.008f, 0.012f, 0.040f}, NIGHT_H = {0.030f, 0.042f, 0.095f};
	private static final float[] SET_Z = {0.30f, 0.30f, 0.58f}, SET_H = {1.00f, 0.50f, 0.22f};
	private static final float[] RAIN_C = {0.46f, 0.49f, 0.54f};
	private static final float[] GND_DAY = {0.075f, 0.090f, 0.045f}, GND_NIGHT = {0.012f, 0.014f, 0.016f};

	private static void compute(float dayTime, float rn, int dim) {
		rain = rn;
		if (dim == 1) {                     // Незер: красный дым, свет от лавы
			set(zen, 0.30f, 0.05f, 0.02f);
			set(hor, 0.80f, 0.22f, 0.07f);
			set(gnd, 0.30f, 0.07f, 0.03f);
			sunI = 0f;
			cloud = 0f;
			sx = 0f;
			sy = 1f;
			sz = 0f;
			return;
		}
		if (dim == 2) {                     // Энд: тёмно-фиолетовая пустота
			set(zen, 0.03f, 0.015f, 0.08f);
			set(hor, 0.20f, 0.12f, 0.30f);
			set(gnd, 0.03f, 0.02f, 0.06f);
			sunI = 0f;
			cloud = 0f;
			sx = 0f;
			sy = 1f;
			sz = 0f;
			return;
		}
		double a = 2.0 * Math.PI * (dayTime - 6000.0) / 24000.0;
		float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
		float d = sm(-0.10f, 0.30f, ca);                        // день 1, ночь 0
		float sset = Math.max(0f, 1f - Math.abs(ca) / 0.30f);   // закат и рассвет
		float tx = -sa, ty = ca, tz = 0.15f;
		boolean moon = ca < -0.02f;
		if (moon) {
			tx = -tx;
			ty = -ty;
		}
		float l = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
		sx = tx / l;
		sy = ty / l;
		sz = tz / l;
		float cl = 1f - 0.9f * rn;
		if (moon) {
			sunI = 0.40f * (1f - d) * cl;
			set(sunC, 0.60f, 0.70f, 1.00f);
		} else {
			sunI = d * cl * (0.55f + 0.45f * sm(0f, 0.35f, ca));
			set(sunC, 1.00f, 0.94f - 0.34f * sset, 0.82f - 0.52f * sset);
		}
		mix(zen, NIGHT_Z, DAY_Z, d);
		mix(hor, NIGHT_H, DAY_H, d);
		float[] t3 = new float[3];
		mix(t3, zen, SET_Z, sset * 0.55f);
		System.arraycopy(t3, 0, zen, 0, 3);
		mix(t3, hor, SET_H, sset * 0.85f);
		System.arraycopy(t3, 0, hor, 0, 3);
		float[] rc = {RAIN_C[0] * (0.12f + 0.88f * d), RAIN_C[1] * (0.12f + 0.88f * d), RAIN_C[2] * (0.12f + 0.88f * d)};
		mix(t3, zen, rc, rn * 0.85f);
		System.arraycopy(t3, 0, zen, 0, 3);
		mix(t3, hor, rc, rn * 0.85f);
		System.arraycopy(t3, 0, hor, 0, 3);
		mix(gnd, GND_NIGHT, GND_DAY, d);
		cloud = 0.45f + 0.5f * rn;
		nightLight = d < 0.4f;
	}

	private static void set(float[] o, float r, float g, float b) {
		o[0] = r;
		o[1] = g;
		o[2] = b;
	}

	// ------------------------------------------------------------------ шум для облаков

	private static float hash(int x, int y) {
		int h = x * 374761393 + y * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
	}

	private static float noise(float x, float y) {
		int xi = (int) x, yi = (int) y;
		if (x < xi) {
			xi--;
		}
		if (y < yi) {
			yi--;
		}
		float fx = x - xi, fy = y - yi;
		fx = fx * fx * (3f - 2f * fx);
		fy = fy * fy * (3f - 2f * fy);
		float a = hash(xi, yi), b = hash(xi + 1, yi), c = hash(xi, yi + 1), d = hash(xi + 1, yi + 1);
		return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
	}

	/** Дрейф облаков по времени (вызывается раз в кадр с часами в мс). */
	static void tick(long now) {
		cloudX = now * 0.000012f;
		cloudZ = now * 0.000004f;
	}

	// ------------------------------------------------------------------ окружение

	/**
	 * Яркость окружения по направлению (мировые оси: y вверх), rough 0..1: 0 — зеркало, 1 — полностью размытое.
	 * Возвращает линейный HDR-цвет в o[0..2].
	 */
	static void env(float x, float y, float z, float rough, float[] o) {
		float sv = skyVis * skyVis;
		float r, g, b;
		float up = y;
		if (up >= 0f) {
			float t = (float) Math.sqrt(up);
			r = hor[0] + (zen[0] - hor[0]) * t;
			g = hor[1] + (zen[1] - hor[1]) * t;
			b = hor[2] + (zen[2] - hor[2]) * t;
			if (cloud > 0.02f && up > 0.02f && rough < 0.9f) {
				float inv = 1f / (up + 0.22f);
				float u = x * inv * 1.7f + cloudX, v = z * inv * 1.7f + cloudZ;
				float n = noise(u, v) * 0.62f + noise(u * 2.3f + 7.3f, v * 2.3f + 1.7f) * 0.38f;
				float c = sm(0.52f - 0.28f * cloud, 0.78f - 0.20f * cloud, n) * sm(0.02f, 0.28f, up) * (1f - rough);
				float lum = 0.55f + 0.45f * (hor[0] + hor[1] + hor[2]) * 0.4f;
				float cr = Math.min(1.2f, hor[0] * 0.55f + 0.55f * lum), cg = Math.min(1.2f, hor[1] * 0.55f + 0.55f * lum), cb = Math.min(1.2f, hor[2] * 0.55f + 0.55f * lum);
				r += (cr - r) * c * 0.85f;
				g += (cg - g) * c * 0.85f;
				b += (cb - b) * c * 0.85f;
			}
			// светлая полоса у горизонта
			float hz = 1f / (1f + up * up * 140f);
			r += hor[0] * 0.30f * hz;
			g += hor[1] * 0.30f * hz;
			b += hor[2] * 0.30f * hz;
			// далёкая линия леса и холмов на горизонте
			if (up < 0.13f && rough < 0.8f && cloud > 0.01f) {
				float h = 0.018f + 0.080f * noise(x * 2.4f + 11f, z * 2.4f + 5f) + 0.012f * noise(x * 7f + 2f, z * 7f + 8f);
				float f = sm(h, h - 0.030f, up) * (1f - rough) * 0.8f;
				float tr = gnd[0] * 0.75f + hor[0] * 0.18f, tg = gnd[1] * 0.85f + hor[1] * 0.20f, tb = gnd[2] * 0.75f + hor[2] * 0.22f;
				r += (tr - r) * f;
				g += (tg - g) * f;
				b += (tb - b) * f;
			}
		} else {
			float t = sm(0f, 0.10f, -up);
			r = hor[0] * 0.40f + (gnd[0] - hor[0] * 0.40f) * t;
			g = hor[1] * 0.40f + (gnd[1] - hor[1] * 0.40f) * t;
			b = hor[2] * 0.40f + (gnd[2] - hor[2] * 0.40f) * t;
		}
		// светило: широкое сияние (резкий блик даёт отдельный расчёт в освещении)
		if (sunI > 0.001f) {
			float sd = Math.max(0f, x * sx + y * sy + z * sz);
			float s2 = sd * sd, s4 = s2 * s2, s8 = s4 * s4, s16 = s8 * s8;
			float glow = (s16 * s16 * 2.2f + s16 * 0.45f + s8 * 0.10f) * sunI * (1f - rough * 0.6f);
			r += sunC[0] * glow;
			g += sunC[1] * glow;
			b += sunC[2] * glow;
		}
		// размытие для шероховатых поверхностей: сглаживаем к среднему цвету полусферы
		if (rough > 0.02f) {
			float hemi = 0.5f + 0.5f * Math.max(-1f, Math.min(1f, y * 1.4f));
			float ar = gnd[0] + ((hor[0] + zen[0]) * 0.5f - gnd[0]) * hemi;
			float ag = gnd[1] + ((hor[1] + zen[1]) * 0.5f - gnd[1]) * hemi;
			float ab = gnd[2] + ((hor[2] + zen[2]) * 0.5f - gnd[2]) * hemi;
			float k = rough * rough * 0.92f;
			r += (ar - r) * k;
			g += (ag - g) * k;
			b += (ab - b) * k;
		}
		float in = 0.03f + 0.38f * blockVis * blockVis;
		// даже в пещере и ночью кирка не чёрная: небо не опускается ниже трети, плюс мягкий «студийный» свет
		float k = 0.34f + 0.66f * sv;
		float st = studio(x, y, z, rough);
		o[0] = r * k + in * 1.00f * (blockVis > 0.05f ? 1f : 0.25f) + st * 0.96f;
		o[1] = g * k + in * 0.72f * (blockVis > 0.05f ? 1f : 0.25f) + st * 1.00f;
		o[2] = b * k + in * 0.42f * (blockVis > 0.05f ? 1f : 0.25f) + st * 1.06f;
	}

	/**
	 * Мягкий «студийный» свет, всегда одинаковый по миру: большой софтбокс сверху, светлая полоса сбоку и тёмный пол.
	 * Благодаря ему металл всегда показывает градиент (светлое/тёмное), а не плоский серый цвет.
	 */
	private static float studio(float x, float y, float z, float rough) {
		float top = sm(0.35f, 0.95f, y);
		float side = sm(0.55f, 0.95f, x * 0.8f + z * 0.55f) * (1f - sm(0.2f, 0.7f, Math.abs(y)));
		float rim = sm(0.5f, 0.95f, -x * 0.7f - z * 0.4f) * (1f - sm(0.1f, 0.6f, Math.abs(y)));
		float floor = sm(0f, -0.6f, y);
		float base = 0.07f + 0.05f * (1f - floor);
		float v = base + 0.34f * top + 0.18f * side + 0.12f * rim;
		return v * (1f - 0.55f * rough);
	}

	/** Освещённость поверхности с нормалью (nx,ny,nz): рассеянный свет неба/земли и света от солнца, линейный цвет. */
	static void diffuse(float nx, float ny, float nz, float[] o) {
		float hemi = 0.5f + 0.5f * ny;
		float sv = 0.34f + 0.66f * skyVis;
		float ar = (gnd[0] * 1.2f + ((hor[0] + zen[0]) * 0.5f - gnd[0] * 1.2f) * hemi) * sv;
		float ag = (gnd[1] * 1.2f + ((hor[1] + zen[1]) * 0.5f - gnd[1] * 1.2f) * hemi) * sv;
		float ab = (gnd[2] * 1.2f + ((hor[2] + zen[2]) * 0.5f - gnd[2] * 1.2f) * hemi) * sv;
		float nl = nx * sx + ny * sy + nz * sz;
		float wrap = Math.max(0f, (nl + 0.25f) / 1.25f);
		float s = wrap * wrap * 2.6f * sunI * skyVis * skyVis;
		float bl = blockVis * blockVis;
		o[0] = ar + sunC[0] * s + 0.65f * bl + 0.10f + 0.10f * hemi;
		o[1] = ag + sunC[1] * s + 0.45f * bl + 0.10f + 0.10f * hemi;
		o[2] = ab + sunC[2] * s + 0.24f * bl + 0.11f + 0.11f * hemi;
	}

	static boolean night() {
		return nightLight;
	}
}
