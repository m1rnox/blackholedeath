package com.blackholedeath;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Мини-библиотека 3D-рисования поверх одного VertexConsumer (debugFilledBox).
 * Есть стек матриц, примитивы (сфера, цилиндр, бокс, тор, трубка) и простое освещение по нормалям.
 */
final class Gfx {
	static final float PI = (float) Math.PI;
	static final float TAU = PI * 2f;
	private static final float LX, LY, LZ;

	static {
		float x = 0.35f, y = 0.85f, z = 0.40f;
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		LX = x / l;
		LY = y / l;
		LZ = z / l;
	}

	// ---- оптимизация: таблицы синусов, кольцо готовых векторов, уровень детализации
	private static final int TBL = 4096;
	private static final float[] SIN_TBL = new float[TBL];
	private static final float[][] CS_COS = new float[257][];
	private static final float[][] CS_SIN = new float[257][];
	private static final float[][] RING = new float[16384][3];
	private static int ringIdx = 0;

	static {
		for (int i = 0; i < TBL; i++) {
			SIN_TBL[i] = (float) Math.sin(i * Math.PI * 2.0 / TBL);
		}
	}

	/** Быстрый синус (таблица, для шума и анимации). */
	static float fsin(float x) {
		return SIN_TBL[((int) (x * (TBL / TAU) + 65536f * TBL)) & (TBL - 1)];
	}

	static float fcos(float x) {
		return fsin(x + PI * 0.5f);
	}

	/** Таблица cos/sin для n делений окружности (n+1 значений). */
	static float[][] cs(int n) {
		n = Math.min(256, Math.max(3, n));
		if (CS_COS[n] == null) {
			float[] c = new float[n + 1], sn = new float[n + 1];
			for (int i = 0; i <= n; i++) {
				c[i] = (float) Math.cos(TAU * i / n);
				sn[i] = (float) Math.sin(TAU * i / n);
			}
			CS_COS[n] = c;
			CS_SIN[n] = sn;
		}
		return new float[][] {CS_COS[n], CS_SIN[n]};
	}

	/** Масштаб детализации по выбранному качеству графики. */
	static int q(int n) {
		return Math.max(4, Math.round(n * Settings.detail()));
	}

	final VertexConsumer vc;
	final Matrix4f base;
	final double cx, cy, cz;
	final long now;
	Matrix4f m = new Matrix4f();
	/** Яркость теней: 0.42 = заметные тени, 1 = без освещения. */
	float ambient = 0.42f;

	private final Matrix4f[] pool = new Matrix4f[96];
	private int sp = 0;
	private final Vector3f t = new Vector3f();
	private final Vector3f n = new Vector3f();

	Gfx(VertexConsumer vc, Matrix4f base, double cx, double cy, double cz, long now) {
		this.vc = vc;
		this.base = base;
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.now = now;
	}

	// ------------------------------------------------------------ матрицы

	void push() {
		Matrix4f e = pool[sp];
		if (e == null) {
			e = new Matrix4f();
			pool[sp] = e;
		}
		e.set(m);
		sp++;
	}

	void pop() {
		sp--;
		m.set(pool[sp]);
	}

	/** Начало координат в мировой точке (относительно камеры). */
	void world(double x, double y, double z) {
		m.identity().translate((float) (x - cx), (float) (y - cy), (float) (z - cz));
	}

	void translate(float x, float y, float z) {
		m.translate(x, y, z);
	}

	void rotX(float a) {
		m.rotateX(a);
	}

	void rotY(float a) {
		m.rotateY(a);
	}

	void rotZ(float a) {
		m.rotateZ(a);
	}

	void scale(float x, float y, float z) {
		m.scale(x, y, z);
	}

	/** Положение камеры в текущих локальных координатах. */
	float[] camLocal() {
		Matrix4f inv = new Matrix4f(m).invert();
		Vector3f c = inv.transformPosition(new Vector3f(0f, 0f, 0f));
		return new float[] {c.x, c.y, c.z};
	}

	// ------------------------------------------------------------ цвет

	static int argb(int a, int r, int g, int b) {
		a = Math.max(0, Math.min(255, a));
		r = Math.max(0, Math.min(255, r));
		g = Math.max(0, Math.min(255, g));
		b = Math.max(0, Math.min(255, b));
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	static int rgbA(int[] rgb, int a) {
		return argb(a, rgb[0], rgb[1], rgb[2]);
	}

	static int mul(int c, float s) {
		int a = c >>> 24;
		int r = Math.min(255, Math.max(0, Math.round(((c >> 16) & 255) * s)));
		int g = Math.min(255, Math.max(0, Math.round(((c >> 8) & 255) * s)));
		int b = Math.min(255, Math.max(0, Math.round((c & 255) * s)));
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	static int withAlpha(int c, int a) {
		return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF);
	}

	static int lerpColor(int c0, int c1, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int a = Math.round(lerp((c0 >>> 24), (c1 >>> 24), t));
		int r = Math.round(lerp((c0 >> 16) & 255, (c1 >> 16) & 255, t));
		int g = Math.round(lerp((c0 >> 8) & 255, (c1 >> 8) & 255, t));
		int b = Math.round(lerp(c0 & 255, c1 & 255, t));
		return argb(a, r, g, b);
	}

	static int hsv(float h, float s, float v, int a) {
		int[] rgb = hsvToRgb(h, s, v);
		return argb(a, rgb[0], rgb[1], rgb[2]);
	}

	static int[] hsvToRgb(float h, float s, float v) {
		float hh = (h - (float) Math.floor(h)) * 6f;
		int i = (int) Math.floor(hh);
		float ff = hh - i;
		float p = v * (1f - s);
		float q = v * (1f - s * ff);
		float t = v * (1f - s * (1f - ff));
		float r, g, b;
		switch (i % 6) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return new int[] {Math.round(r * 255f), Math.round(g * 255f), Math.round(b * 255f)};
	}

	/** Цвет с учетом освещения нормалью (nx, ny, nz) в локальных координатах: мягкий свет, небо сверху и земля снизу. */
	int shade(int color, float nx, float ny, float nz) {
		return shadeSoft(color, nx, ny, nz, 0f, 0f, 0f, 0f, 0f);
	}

	/**
	 * Мягкое «реалистичное» освещение: цветной полусферический ambient (небо сверху, земля снизу),
	 * мягкий диффуз без резкой границы тени, блик и светлая кайма по краю. Позиция px,py,pz нужна для блика и каймы.
	 * spec: сила блика (0 - матовый), rim: сила каймы.
	 */
	int shadeSoft(int color, float nx, float ny, float nz, float px, float py, float pz, float spec, float rim) {
		if (ambient >= 0.999f) {
			return color;
		}
		n.set(nx, ny, nz);
		m.transformDirection(n);
		float len = n.length();
		if (len < 1.0e-6f) {
			return color;
		}
		float x = n.x / len, y = n.y / len, z = n.z / len;
		float vx = 0f, vy = 0f, vz = 1f;
		if (spec > 0f || rim > 0f) {
			t.set(px, py, pz);
			m.transformPosition(t);
			float vl = t.length();
			if (vl > 1.0e-4f) {
				vx = -t.x / vl;
				vy = -t.y / vl;
				vz = -t.z / vl;
			}
		}
		float nl = x * LX + y * LY + z * LZ;
		float wrap = clamp01((nl + 0.35f) / 1.35f);
		wrap = wrap * wrap * (3f - 2f * wrap);
		float hemi = y * 0.5f + 0.5f;
		float a = ambient;
		float ar = a * (0.80f + 0.12f * hemi), ag = a * (0.76f + 0.20f * hemi), ab = a * (0.70f + 0.32f * hemi);
		float d = (1f - a) * 1.12f * wrap;
		float lr = ar + d, lg = ag + d * 0.97f, lb = ab + d * 0.92f;
		float add = 0f;
		if (spec > 0f && nl > 0f) {
			float hx = LX + vx, hy = LY + vy, hz = LZ + vz;
			float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
			if (hl > 1.0e-4f) {
				float sd = (x * hx + y * hy + z * hz) / hl;
				if (sd > 0f) {
					float s2 = sd * sd, s4 = s2 * s2, s8 = s4 * s4, s16 = s8 * s8;
					add += spec * s16 * s8 * s4;
				}
			}
		}
		float radd = 0f, gadd = 0f, badd = 0f;
		if (rim > 0f) {
			float f = 1f - Math.max(0f, x * vx + y * vy + z * vz);
			float rr = rim * f * f * f * (0.35f + 0.65f * hemi);
			radd = rr * 0.78f;
			gadd = rr * 0.88f;
			badd = rr;
		}
		int al = color >>> 24;
		int r = Math.min(255, Math.round(((color >> 16) & 255) * lr + 255f * (add + radd)));
		int g2 = Math.min(255, Math.round(((color >> 8) & 255) * lg + 255f * (add + gadd)));
		int b = Math.min(255, Math.round((color & 255) * lb + 255f * (add + badd)));
		return (al << 24) | (r << 16) | (g2 << 8) | b;
	}

	static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	static float clamp01(float v) {
		return v < 0f ? 0f : Math.min(v, 1f);
	}

	static float smooth(float t) {
		t = clamp01(t);
		return t * t * (3f - 2f * t);
	}

	// ------------------------------------------------------------ вершины

	private boolean mir;
	private float mrx, mry, mrz;

	/** Включает отражение всего рисуемого относительно плоскости, проходящей через камеру (нормаль плоскости r). Для левой руки. */
	void mirror(float rx, float ry, float rz) {
		float l = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
		if (l < 1e-6f) {
			mir = false;
			return;
		}
		mrx = rx / l;
		mry = ry / l;
		mrz = rz / l;
		mir = true;
	}

	void unmirror() {
		mir = false;
	}

	private void put(float x, float y, float z, int c) {
		if (mir) {
			float d = 2f * (x * mrx + y * mry + z * mrz);
			x -= d * mrx;
			y -= d * mry;
			z -= d * mrz;
		}
		vc.addVertex(base, x, y, z).setColor(c);
	}

	private void vx(float x, float y, float z, int c) {
		t.set(x, y, z);
		m.transformPosition(t);
		put(t.x, t.y, t.z, c);
	}

	private float[] mp = new float[0];
	private int[] mcol = new int[0];
	private boolean[] mfront = new boolean[0];
	private static final float KLX = -0.35f, KLY = 0.8f, KLZ = 0.5f;

	/**
	 * Сетка из треугольников с освещением по нормалям вершин (нормали поворачиваются вместе с костями).
	 * Обращённые от камеры грани не рисуются.
	 */
	// ---- реалистичное освещение ножей: диффузный свет, блики и отражения студийного окружения

	private float vrx = -1f, vry = 0f, vrz = 0f, vux = 0f, vuy = 1f, vuz = 0f, vfx = 0f, vfy = 0f, vfz = 1f;

	/** Оси вида (вправо, вверх, вперёд) в мировых координатах: свет и отражения привязаны к камере, а не к миру. */
	void viewBasis(float rx, float ry, float rz, float ux, float uy, float uz, float fx, float fy, float fz) {
		vrx = rx;
		vry = ry;
		vrz = rz;
		vux = ux;
		vuy = uy;
		vuz = uz;
		vfx = fx;
		vfy = fy;
		vfz = fz;
	}

	private static float sm(float a, float b, float x) {
		float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
		return t * t * (3f - 2f * t);
	}

	private static float pow8(float x) {
		x *= x;
		x *= x;
		return x * x;
	}

	/** Студийное окружение: небо светлее земли, большая софтбокс-лампа сверху справа и длинная полоса слева. */
	private static float env(float rr, float ru, float rf) {
		float up = sm(-0.6f, 0.9f, ru);
		float e = 0.10f + 0.32f * up;
		float back = Math.max(0f, -rf);
		e += 0.52f * back * (0.55f + 0.45f * up);                                    // широкая стена-отражатель за камерой
		float d1 = Math.max(0f, rr * 0.50f + ru * 0.62f + rf * -0.60f);               // софтбокс сверху справа
		float d2 = Math.max(0f, rr * -0.78f + ru * 0.12f + rf * -0.61f);              // полоса слева
		float d3 = Math.max(0f, rr * 0.10f + ru * 0.97f + rf * 0.22f);                // потолок
		float d4 = Math.max(0f, rf * 0.95f + ru * 0.2f);                              // контровой сзади
		float p1 = pow8(pow8(d1)), p2 = pow8(pow8(d2));
		e += 1.25f * p1 + 0.95f * p2 + 0.45f * pow8(d3) * pow8(d3) + 0.4f * pow8(d4);
		return e;
	}

	void meshShaded(float[] pos, float[] nor, int[] col, short[] idx, int tris, float amb, float dif) {
		meshShaded(pos, nor, col, null, idx, tris, amb, dif);
	}

	/** mat: по байту на вершину (старшие 4 бита — металличность 0..15, младшие — глянец 0..15); null — оценка по цвету. */
	void meshShaded(float[] pos, float[] nor, int[] col, byte[] mat, short[] idx, int tris, float amb, float dif) {
		int nv = pos.length / 3;
		if (mp.length < nv * 3) {
			mp = new float[nv * 3];
			mcol = new int[nv];
			mfront = new boolean[nv];
		}
		float m00 = m.m00(), m01 = m.m01(), m02 = m.m02(), m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
		float m20 = m.m20(), m21 = m.m21(), m22 = m.m22(), m30 = m.m30(), m31 = m.m31(), m32 = m.m32();
		// источники света в осях вида (вправо, вверх, вперёд): ключевой, заполняющий, контровой
		final float k1r = 0.40f, k1u = 0.74f, k1f = -0.54f;
		final float k2r = -0.62f, k2u = 0.18f, k2f = -0.76f;
		final float k3r = -0.25f, k3u = 0.45f, k3f = 0.86f;
		for (int v = 0; v < nv; v++) {
			float x = pos[v * 3], y = pos[v * 3 + 1], z = pos[v * 3 + 2];
			float px = m00 * x + m10 * y + m20 * z + m30;
			float py = m01 * x + m11 * y + m21 * z + m31;
			float pz = m02 * x + m12 * y + m22 * z + m32;
			mp[v * 3] = px;
			mp[v * 3 + 1] = py;
			mp[v * 3 + 2] = pz;
			float ox = nor[v * 3], oy = nor[v * 3 + 1], oz = nor[v * 3 + 2];
			float nx = m00 * ox + m10 * oy + m20 * oz;
			float ny = m01 * ox + m11 * oy + m21 * oz;
			float nz = m02 * ox + m12 * oy + m22 * oz;
			float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
			int c = col[v];
			if (nl < 1e-6f || pl < 1e-6f) {
				mfront[v] = true;
				mcol[v] = c;
				continue;
			}
			nx /= nl;
			ny /= nl;
			nz /= nl;
			float vx = -px / pl, vy = -py / pl, vz = -pz / pl;           // на камеру
			float ndv = nx * vx + ny * vy + nz * vz;
			mfront[v] = -ndv < 0.35f;
			float adv = Math.abs(ndv);
			// всё в осях вида
			float nR = nx * vrx + ny * vry + nz * vrz, nU = nx * vux + ny * vuy + nz * vuz, nF = nx * vfx + ny * vfy + nz * vfz;
			float vR = vx * vrx + vy * vry + vz * vrz, vU = vx * vux + vy * vuy + vz * vuz, vF = vx * vfx + vy * vfy + vz * vfz;
			float sgn = ndv < 0f ? -1f : 1f;
			nR *= sgn;
			nU *= sgn;
			nF *= sgn;
			// цвет основы
			float r = ((c >> 16) & 255) / 255f, gr = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
			float mx = Math.max(r, Math.max(gr, b)), mn = Math.min(r, Math.min(gr, b));
			float lum = 0.299f * r + 0.587f * gr + 0.114f * b;
			float sat = mx > 1e-4f ? (mx - mn) / mx : 0f;
			// металл: серые светлые области (сталь); покраска и дерево блестят слабее
			float metal = (1f - sm(0.10f, 0.38f, sat)) * sm(0.14f, 0.40f, lum);
			metal = Math.max(metal, 0.18f * sm(0.25f, 0.5f, lum));
			float gloss = 0f;
			if (mat != null) {
				int mb = mat[v] & 255;
				metal = (mb >> 4) / 15f;
				gloss = (mb & 15) / 15f;
			}
			// диффузный свет (с обёрткой, чтобы тени были мягкими)
			float d1 = nR * k1r + nU * k1u + nF * k1f, d2 = nR * k2r + nU * k2u + nF * k2f, d3 = nR * k3r + nU * k3u + nF * k3f;
			float lit = 0.34f + 0.62f * Math.max(0f, d1 * 0.8f + 0.2f) + 0.26f * Math.max(0f, d2) + 0.22f * Math.max(0f, d3);
			float dk = 1f - 0.58f * metal;
			// отражение вида в окружении
			float k2d = 2f * adv;
			float rr = k2d * nR - vR, ru = k2d * nU - vU, rf = k2d * nF - vF;
			float fres = 0.04f + 0.50f * metal;
			float fr = 1f - adv;
			fr = fr * fr * fr * fr * fr;
			float F = fres + (1f - fres) * fr;
			float refl = env(rr, ru, rf) * F * (0.30f + 0.95f * metal);
			// блик ключевого света
			float hR = k1r + vR, hU = k1u + vU, hF = k1f + vF;
			float hl = (float) Math.sqrt(hR * hR + hU * hU + hF * hF);
			float nh = hl > 1e-4f ? Math.max(0f, (nR * hR + nU * hU + nF * hF) / hl) : 0f;
			float spec;
			if (mat == null) {
				float n2 = nh * nh;
				n2 *= n2;
				n2 *= n2;
				n2 *= n2;
				spec = n2 * n2 * (0.55f + 1.4f * metal) + n2 * (0.10f + 0.25f * metal);
			} else {
				float e1 = 8f + 240f * gloss * gloss;
				float sp = nh > 0f ? (float) Math.pow(nh, e1) : 0f;
				float sp2 = nh > 0f ? (float) Math.pow(nh, e1 * 0.3f) : 0f;
				spec = sp * (0.55f + 1.4f * metal) + sp2 * (0.06f + 0.22f * metal);
			}
			float tr = 1f + (r - 1f) * metal, tg = 1f + (gr - 1f) * metal, tb = 1f + (b - 1f) * metal;  // тон отражения
			float or = r * dk * lit + (refl + spec * 0.6f) * tr;
			float og = gr * dk * lit + (refl + spec * 0.6f) * tg;
			float ob = b * dk * lit + (refl + spec * 0.6f) * tb;
			// мягкое ограничение, чтобы блики не выжигали цвет в плоский белый
			or = or / (1f + 0.18f * or) * 1.14f;
			og = og / (1f + 0.18f * og) * 1.14f;
			ob = ob / (1f + 0.18f * ob) * 1.14f;
			int ir = Math.min(255, Math.max(0, (int) (or * 255f))), ig = Math.min(255, Math.max(0, (int) (og * 255f))),
					ib = Math.min(255, Math.max(0, (int) (ob * 255f)));
			mcol[v] = (c & 0xFF000000) | (ir << 16) | (ig << 8) | ib;
		}
		for (int t = 0; t < tris; t++) {
			int a = idx[t * 3] & 0xFFFF, b = idx[t * 3 + 1] & 0xFFFF, c = idx[t * 3 + 2] & 0xFFFF;
			if (!(mfront[a] || mfront[b] || mfront[c])) {
				continue;
			}
			raw(a, b, c);
			raw(c, b, a);
		}
	}

	private float[] mn = new float[0];
	private byte[] mneed = new byte[0];
	private final float[] envO = new float[3], difO = new float[3];

	/**
	 * Сетка с «настоящим» освещением по миру: отражения неба, облаков и горизонта (SkyEnv), блик от солнца или луны,
	 * Френель, рассеянный свет по освещённости игрока и киношная тональная коррекция. Свет считается только для видимых вершин.
	 * mat: по байту на вершину (старшие 4 бита — металличность, младшие — глянец).
	 */
	void meshShadedSky(float[] pos, float[] nor, int[] col, byte[] mat, short[] qidx, int nq, short[] idx, int tris) {
		int nv = pos.length / 3;
		if (mp.length < nv * 3) {
			mp = new float[nv * 3];
			mcol = new int[nv];
			mfront = new boolean[nv];
		}
		if (mn.length < nv * 3) {
			mn = new float[nv * 3];
			mneed = new byte[nv];
		}
		float m00 = m.m00(), m01 = m.m01(), m02 = m.m02(), m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
		float m20 = m.m20(), m21 = m.m21(), m22 = m.m22(), m30 = m.m30(), m31 = m.m31(), m32 = m.m32();
		for (int v = 0; v < nv; v++) {
			float x = pos[v * 3], y = pos[v * 3 + 1], z = pos[v * 3 + 2];
			float px = m00 * x + m10 * y + m20 * z + m30;
			float py = m01 * x + m11 * y + m21 * z + m31;
			float pz = m02 * x + m12 * y + m22 * z + m32;
			mp[v * 3] = px;
			mp[v * 3 + 1] = py;
			mp[v * 3 + 2] = pz;
			mneed[v] = 0;
			float ox = nor[v * 3], oy = nor[v * 3 + 1], oz = nor[v * 3 + 2];
			float nx = m00 * ox + m10 * oy + m20 * oz;
			float ny = m01 * ox + m11 * oy + m21 * oz;
			float nz = m02 * ox + m12 * oy + m22 * oz;
			float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
			if (nl < 1e-6f || pl < 1e-6f) {
				mfront[v] = true;
				mn[v * 3] = 0f;
				mn[v * 3 + 1] = 0f;
				mn[v * 3 + 2] = 0f;
				continue;
			}
			nx /= nl;
			ny /= nl;
			nz /= nl;
			mn[v * 3] = nx;
			mn[v * 3 + 1] = ny;
			mn[v * 3 + 2] = nz;
			mfront[v] = -(nx * -px + ny * -py + nz * -pz) / pl < 0.35f;
		}
		for (int t = 0; t < nq; t++) {
			int a = qidx[t * 4] & 0xFFFF, b = qidx[t * 4 + 1] & 0xFFFF, c = qidx[t * 4 + 2] & 0xFFFF, d = qidx[t * 4 + 3] & 0xFFFF;
			if (mfront[a] || mfront[b] || mfront[c] || mfront[d]) {
				mneed[a] = 1;
				mneed[b] = 1;
				mneed[c] = 1;
				mneed[d] = 1;
			}
		}
		for (int t = 0; t < tris; t++) {
			int a = idx[t * 3] & 0xFFFF, b = idx[t * 3 + 1] & 0xFFFF, c = idx[t * 3 + 2] & 0xFFFF;
			if (mfront[a] || mfront[b] || mfront[c]) {
				mneed[a] = 1;
				mneed[b] = 1;
				mneed[c] = 1;
			}
		}
		float[] eo = envO, dO = difO;
		for (int v = 0; v < nv; v++) {
			if (mneed[v] == 0) {
				continue;
			}
			int c = col[v];
			float nx = mn[v * 3], ny = mn[v * 3 + 1], nz = mn[v * 3 + 2];
			if (nx == 0f && ny == 0f && nz == 0f) {
				mcol[v] = c;
				continue;
			}
			float px = mp[v * 3], py = mp[v * 3 + 1], pz = mp[v * 3 + 2];
			float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
			float vx = -px / pl, vy = -py / pl, vz = -pz / pl;          // на камеру (мировые оси)
			float ndv = nx * vx + ny * vy + nz * vz;
			if (ndv < 0f) {
				nx = -nx;
				ny = -ny;
				nz = -nz;
				ndv = -ndv;
			}
			float r = ((c >> 16) & 255) / 255f, gr = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
			r *= r;
			gr *= gr;
			b *= b;                                                      // в линейный цвет
			float metal = 0.18f, gloss = 0.4f;
			if (mat != null) {
				int mb = mat[v] & 255;
				metal = (mb >> 4) / 15f;
				gloss = (mb & 15) / 15f;
			}
			float rough = 1f - gloss;
			// отражённый луч (мировые оси)
			float k2 = 2f * ndv;
			float rx = k2 * nx - vx, ry = k2 * ny - vy, rz = k2 * nz - vz;
			// на скользящих углах отражённый луч между вершинами «бежит» быстро: заранее размываем окружение, чтобы не было зубцов
			float fg = 1f - ndv;
			float rEnv = Math.min(1f, rough + (1f - rough) * fg * fg * 0.55f);
			SkyEnv.env(rx, ry, rz, rEnv, eo);
			SkyEnv.diffuse(nx, ny, nz, dO);
			// Френель: у металла отражение окрашено цветом основы, у диэлектрика 4% и растёт к краю
			float fr = 1f - ndv;
			float fr2 = fr * fr;
			float fr5 = fr2 * fr2 * fr;
			float f0r = 0.04f + (r - 0.04f) * metal, f0g = 0.04f + (gr - 0.04f) * metal, f0b = 0.04f + (b - 0.04f) * metal;
			float cap = 1f - 0.65f * rough;                                // шероховатость гасит край
			float Fr = f0r + (1f - f0r) * fr5 * cap, Fg = f0g + (1f - f0g) * fr5 * cap, Fb = f0b + (1f - f0b) * fr5 * cap;
			float dk = 1f - metal;
			float or = r * dk * dO[0] + eo[0] * Fr;
			float og = gr * dk * dO[1] + eo[1] * Fg;
			float ob = b * dk * dO[2] + eo[2] * Fb;
			// блик солнца или луны (Блинн-Фонг)
			if (SkyEnv.sunI > 0.003f) {
				float hx = SkyEnv.sx + vx, hy = SkyEnv.sy + vy, hz = SkyEnv.sz + vz;
				float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
				float nl2 = nx * SkyEnv.sx + ny * SkyEnv.sy + nz * SkyEnv.sz;
				if (hl > 1e-4f && nl2 > 0f) {
					float nh = Math.max(0f, (nx * hx + ny * hy + nz * hz) / hl);
					float al = Math.min(420f, 2f / (rough * rough * rough * rough + 0.0006f));
					float u = 1f - nh;
					float sp = al * u > 9f ? 0f : (float) Math.exp(al * Math.log(nh)) * (al + 8f) * 0.0398f * 0.12f * (0.35f + 0.65f * gloss);
					float sI = sp * SkyEnv.sunI * SkyEnv.skyVis * SkyEnv.skyVis * (0.04f + 0.96f * Math.max(metal, 0.12f)) * Math.min(1f, nl2 * 4f);
					or += SkyEnv.sunC[0] * sI * (0.6f + 0.4f * f0r);
					og += SkyEnv.sunC[1] * sI * (0.6f + 0.4f * f0g);
					ob += SkyEnv.sunC[2] * sI * (0.6f + 0.4f * f0b);
				}
			}
			// тональная коррекция ACES и гамма
			or = tone(or * 0.80f * skyBright);
			og = tone(og * 0.80f * skyBright);
			ob = tone(ob * 0.80f * skyBright);
			int ir = Math.min(255, (int) (or * 255f + 0.5f)), ig = Math.min(255, (int) (og * 255f + 0.5f)), ib = Math.min(255, (int) (ob * 255f + 0.5f));
			mcol[v] = (c & 0xFF000000) | (ir << 16) | (ig << 8) | ib;
		}
		for (int t = 0; t < nq; t++) {
			int a = qidx[t * 4] & 0xFFFF, b = qidx[t * 4 + 1] & 0xFFFF, c = qidx[t * 4 + 2] & 0xFFFF, d = qidx[t * 4 + 3] & 0xFFFF;
			if (!(mfront[a] || mfront[b] || mfront[c] || mfront[d])) {
				continue;
			}
			put(mp[a * 3], mp[a * 3 + 1], mp[a * 3 + 2], mcol[a]);
			put(mp[b * 3], mp[b * 3 + 1], mp[b * 3 + 2], mcol[b]);
			put(mp[c * 3], mp[c * 3 + 1], mp[c * 3 + 2], mcol[c]);
			put(mp[d * 3], mp[d * 3 + 1], mp[d * 3 + 2], mcol[d]);
			if (noCull) {
				continue;
			}
			put(mp[d * 3], mp[d * 3 + 1], mp[d * 3 + 2], mcol[d]);
			put(mp[c * 3], mp[c * 3 + 1], mp[c * 3 + 2], mcol[c]);
			put(mp[b * 3], mp[b * 3 + 1], mp[b * 3 + 2], mcol[b]);
			put(mp[a * 3], mp[a * 3 + 1], mp[a * 3 + 2], mcol[a]);
		}
		for (int t = 0; t < tris; t++) {
			int a = idx[t * 3] & 0xFFFF, b = idx[t * 3 + 1] & 0xFFFF, c = idx[t * 3 + 2] & 0xFFFF;
			if (!(mfront[a] || mfront[b] || mfront[c])) {
				continue;
			}
			raw(a, b, c);
			if (!noCull) {
				raw(c, b, a);
			}
		}
	}

	/** Общая яркость кирки (множитель до тональной коррекции), из настройки. */
	static float skyBright = 1.4f;
	/** Конвейер рисует обе стороны граней без отсечения: непрозрачные сетки можно выводить одной стороной. */
	static boolean noCull;

	private static float tone(float x) {
		if (x <= 0f) {
			return 0f;
		}
		float t = (x * (2.51f * x + 0.03f)) / (x * (2.43f * x + 0.59f) + 0.14f);
		return (float) Math.sqrt(Math.min(1f, t));
	}

	private void raw(int a, int b, int c) {
		put(mp[a * 3], mp[a * 3 + 1], mp[a * 3 + 2], mcol[a]);
		put(mp[b * 3], mp[b * 3 + 1], mp[b * 3 + 2], mcol[b]);
		put(mp[c * 3], mp[c * 3 + 1], mp[c * 3 + 2], mcol[c]);
		put(mp[c * 3], mp[c * 3 + 1], mp[c * 3 + 2], mcol[c]);
	}

	/** Умножает текущую матрицу на: v' = P*v - cen (P — 3x3 по строкам). */
	void mulAlign(float[] p, float[] cen) {
		Matrix4f a = new Matrix4f(p[0], p[3], p[6], 0f, p[1], p[4], p[7], 0f, p[2], p[5], p[8], 0f, -cen[0], -cen[1], -cen[2], 1f);
		m.mul(a);
	}

	/** Четырехугольник с обеих сторон. */
	void quad(float[] a, float[] b, float[] c, float[] d, int ca, int cb, int cc, int cd) {
		vx(a[0], a[1], a[2], ca);
		vx(b[0], b[1], b[2], cb);
		vx(c[0], c[1], c[2], cc);
		vx(d[0], d[1], d[2], cd);
		vx(d[0], d[1], d[2], cd);
		vx(c[0], c[1], c[2], cc);
		vx(b[0], b[1], b[2], cb);
		vx(a[0], a[1], a[2], ca);
	}

	/**
	 * Одиночный треугольник для конвейера TRIANGLE_STRIP (лента): по краям добавлены повторные вершины («склейка»), поэтому
	 * соседние фигуры не соединяются длинными лишними треугольниками. Если игра не отсекает обратные грани, рисуется одна сторона.
	 */
	void tri(float[] a, float[] b, float[] c, int ca, int cb, int cc) {
		vx(a[0], a[1], a[2], ca);
		vx(a[0], a[1], a[2], ca);
		vx(b[0], b[1], b[2], cb);
		vx(c[0], c[1], c[2], cc);
		vx(c[0], c[1], c[2], cc);
		if (!noCull) {
			vx(a[0], a[1], a[2], ca);
			vx(a[0], a[1], a[2], ca);
			vx(c[0], c[1], c[2], cc);
			vx(b[0], b[1], b[2], cb);
			vx(b[0], b[1], b[2], cb);
		}
	}

	/** Одна вершина «как есть» (для самосборных лент: стыковку вырожденными вершинами делает вызывающий код). */
	void vert(float[] p, int c) {
		vx(p[0], p[1], p[2], c);
	}

	/** Умножает текущую матрицу на базис: локальный x → (ux,uy,uz), y → (nx,ny,nz), z → (wx,wy,wz). */
	void basis(float ux, float uy, float uz, float nx, float ny, float nz, float wx, float wy, float wz) {
		m.mul(new Matrix4f(ux, uy, uz, 0f, nx, ny, nz, 0f, wx, wy, wz, 0f, 0f, 0f, 0f, 1f));
	}

	/** Точка из кольцевого буфера (без выделения памяти). Не хранить дольше нескольких вызовов. */
	static float[] p(float x, float y, float z) {
		float[] a = RING[ringIdx];
		ringIdx = (ringIdx + 1) & (RING.length - 1);
		a[0] = x;
		a[1] = y;
		a[2] = z;
		return a;
	}

	// ------------------------------------------------------------ примитивы

	void sphere(float rx, float ry, float rz, int color, int stacks, int slices, boolean lit) {
		lumpy(rx, ry, rz, 0f, 0f, 0f, color, stacks, slices, lit);
	}

	private float[] sx = new float[0], sy = new float[0], sz = new float[0];
	private int[] sc = new int[0];

	/** Сфера с "рваной" поверхностью (для огня, дыма, огненного шара). Вершины преобразуются один раз. */
	void lumpy(float rx, float ry, float rz, float amp, float seed, float time, int color,
			int stacks, int slices, boolean lit) {
		stacks = q(stacks);
		slices = q(slices);
		int w = slices + 1;
		int total = (stacks + 1) * w;
		if (sx.length < total) {
			sx = new float[total];
			sy = new float[total];
			sz = new float[total];
			sc = new int[total];
		}
		float[][] t2 = cs(slices);
		float[] cl0 = t2[0], sl0 = t2[1];
		for (int i = 0; i <= stacks; i++) {
			float lat = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
			float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat);
			for (int j = 0; j <= slices; j++) {
				float lon = TAU * j / slices;
				float ux = cl * cl0[j], uy = sl, uz = cl * sl0[j];
				float k = amp == 0f ? 1f : 1f + amp * noise(lat, lon, seed, time);
				t.set(rx * ux * k, ry * uy * k, rz * uz * k);
				m.transformPosition(t);
				int idx = i * w + j;
				sx[idx] = t.x;
				sy[idx] = t.y;
				sz[idx] = t.z;
				sc[idx] = lit ? shade(color, ux, uy, uz) : color;
			}
		}
		for (int i = 0; i < stacks; i++) {
			for (int j = 0; j < slices; j++) {
				int a = i * w + j, b = a + 1, c = a + w + 1, d = a + w;
				raw(a);
				raw(b);
				raw(c);
				raw(d);
				raw(d);
				raw(c);
				raw(b);
				raw(a);
			}
		}
	}

	private void raw(int i) {
		put(sx[i], sy[i], sz[i], sc[i]);
	}

	static float noise(float lat, float lon, float seed, float time) {
		float v = fsin(lon * 3 + seed + time * 1.7f) * fcos(lat * 2.0f + seed * 0.7f)
				+ 0.7f * fsin(lat * 5 - lon * 2 + time * 1.1f + seed * 1.3f)
				+ 0.5f * fsin(lon * 7 + lat * 3 - time * 2.3f + seed * 2.1f);
		return v / 2.2f;
	}

	/** Цилиндр/конус вдоль +Y от 0 до h. */
	void cylinder(float r0, float r1, float h, int sides, int color, boolean lit, boolean caps) {
		sides = q(sides);
		float[][] t2 = cs(sides);
		float[] cc = t2[0], ss = t2[1];
		float slope = (r0 - r1) / Math.max(h, 1.0e-4f);
		int top = 0, bot = 0;
		if (caps && lit) {
			top = shade(color, 0, 1, 0);
			bot = shade(color, 0, -1, 0);
		} else if (caps) {
			top = color;
			bot = color;
		}
		for (int s = 0; s < sides; s++) {
			float c0 = cc[s], s0 = ss[s], c1 = cc[s + 1], s1 = ss[s + 1];
			int k0 = lit ? shade(color, c0, slope, s0) : color;
			int k1 = lit ? shade(color, c1, slope, s1) : color;
			quad(p(r0 * c0, 0, r0 * s0), p(r0 * c1, 0, r0 * s1), p(r1 * c1, h, r1 * s1), p(r1 * c0, h, r1 * s0),
					k0, k1, k1, k0);
			if (caps) {
				if (r1 > 1.0e-4f) {
					quad(p(0, h, 0), p(r1 * c0, h, r1 * s0), p(r1 * c1, h, r1 * s1), p(0, h, 0), top, top, top, top);
				}
				if (r0 > 1.0e-4f) {
					quad(p(0, 0, 0), p(r0 * c1, 0, r0 * s1), p(r0 * c0, 0, r0 * s0), p(0, 0, 0), bot, bot, bot, bot);
				}
			}
		}
	}

	/** Бокс с центром в начале координат. */
	void box(float sx, float sy, float sz, int color, boolean lit) {
		float x = sx / 2f, y = sy / 2f, z = sz / 2f;
		face(p(-x, -y, z), p(x, -y, z), p(x, y, z), p(-x, y, z), color, lit, 0, 0, 1);
		face(p(x, -y, -z), p(-x, -y, -z), p(-x, y, -z), p(x, y, -z), color, lit, 0, 0, -1);
		face(p(x, -y, z), p(x, -y, -z), p(x, y, -z), p(x, y, z), color, lit, 1, 0, 0);
		face(p(-x, -y, -z), p(-x, -y, z), p(-x, y, z), p(-x, y, -z), color, lit, -1, 0, 0);
		face(p(-x, y, z), p(x, y, z), p(x, y, -z), p(-x, y, -z), color, lit, 0, 1, 0);
		face(p(-x, -y, -z), p(x, -y, -z), p(x, -y, z), p(-x, -y, z), color, lit, 0, -1, 0);
	}

	private void face(float[] a, float[] b, float[] c, float[] d, int color, boolean lit, float nx, float ny, float nz) {
		int k = lit ? shade(color, nx, ny, nz) : color;
		quad(a, b, c, d, k, k, k, k);
	}

	/** Призма: многоугольник в плоскости XZ (pts = {x, z}), выдавленный по Y от y0 до y1. */
	void prism(float[][] pts, float y0, float y1, int top, int side, int bottom) {
		int n = pts.length;
		float[] c = {0, 0};
		for (float[] q : pts) {
			c[0] += q[0] / n;
			c[1] += q[1] / n;
		}
		for (int i = 0; i < n; i++) {
			float[] a = pts[i], b = pts[(i + 1) % n];
			quad(p(a[0], y1, a[1]), p(b[0], y1, b[1]), p(c[0], y1, c[1]), p(c[0], y1, c[1]), top, top, top, top);
			quad(p(b[0], y0, b[1]), p(a[0], y0, a[1]), p(c[0], y0, c[1]), p(c[0], y0, c[1]), bottom, bottom, bottom, bottom);
			quad(p(a[0], y0, a[1]), p(b[0], y0, b[1]), p(b[0], y1, b[1]), p(a[0], y1, a[1]), side, side, side, side);
		}
	}

	/** Тор в плоскости XZ. */
	void torus(float major, float minor, int segA, int segB, int color, boolean lit) {
		segA = q(segA);
		segB = Math.max(3, Math.min(segB, q(segB)));
		float[][] ta = cs(segA), tb = cs(segB);
		float[] ca = ta[0], sa = ta[1], cb = tb[0], sb = tb[1];
		for (int i = 0; i < segA; i++) {
			for (int j = 0; j < segB; j++) {
				float[] p00 = tp(major, minor, ca[i], sa[i], cb[j], sb[j]);
				int c00 = lit ? shade(color, p00[3], p00[4], p00[5]) : color;
				float x00 = p00[0], y00 = p00[1], z00 = p00[2];
				float[] p10 = tp(major, minor, ca[i + 1], sa[i + 1], cb[j], sb[j]);
				int c10 = lit ? shade(color, p10[3], p10[4], p10[5]) : color;
				float x10 = p10[0], y10 = p10[1], z10 = p10[2];
				float[] p11 = tp(major, minor, ca[i + 1], sa[i + 1], cb[j + 1], sb[j + 1]);
				int c11 = lit ? shade(color, p11[3], p11[4], p11[5]) : color;
				float x11 = p11[0], y11 = p11[1], z11 = p11[2];
				float[] p01 = tp(major, minor, ca[i], sa[i], cb[j + 1], sb[j + 1]);
				int c01 = lit ? shade(color, p01[3], p01[4], p01[5]) : color;
				quad(p(x00, y00, z00), p(x10, y10, z10), p(x11, y11, z11), p(p01[0], p01[1], p01[2]), c00, c10, c11, c01);
			}
		}
	}

	private final float[][] tpBuf = new float[4][6];
	private int tpI = 0;

	private float[] tp(float major, float minor, float ca, float sa, float cb, float sb) {
		float[] o = tpBuf[tpI];
		tpI = (tpI + 1) & 3;
		float rad = major + minor * cb;
		o[0] = rad * ca;
		o[1] = minor * sb;
		o[2] = rad * sa;
		o[3] = cb * ca;
		o[4] = sb;
		o[5] = cb * sa;
		return o;
	}

	/** Трубка между двумя точками (в локальных координатах) с радиусами ra и rb. */
	void tube(float[] a, float[] b, float ra, float rb, int sides, int color, boolean lit) {
		float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-5f) {
			return;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		float ux, uy, uz;
		if (Math.abs(dy) > 0.95f) {
			ux = 1f;
			uy = 0f;
			uz = 0f;
		} else {
			ux = 0f;
			uy = 1f;
			uz = 0f;
		}
		// u = normalize(d x up)
		float px = dy * uz - dz * uy, py = dz * ux - dx * uz, pz = dx * uy - dy * ux;
		float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
		px /= pl;
		py /= pl;
		pz /= pl;
		// v = d x u
		float vx = dy * pz - dz * py, vy = dz * px - dx * pz, vz = dx * py - dy * px;
		sides = Math.max(3, Math.min(sides, q(sides)));
		float[][] t2 = cs(sides);
		for (int s = 0; s < sides; s++) {
			float c0 = t2[0][s], s0 = t2[1][s];
			float c1 = t2[0][s + 1], s1 = t2[1][s + 1];
			float n0x = px * c0 + vx * s0, n0y = py * c0 + vy * s0, n0z = pz * c0 + vz * s0;
			float n1x = px * c1 + vx * s1, n1y = py * c1 + vy * s1, n1z = pz * c1 + vz * s1;
			int k0 = lit ? shade(color, n0x, n0y, n0z) : color;
			int k1 = lit ? shade(color, n1x, n1y, n1z) : color;
			quad(p(a[0] + n0x * ra, a[1] + n0y * ra, a[2] + n0z * ra),
					p(a[0] + n1x * ra, a[1] + n1y * ra, a[2] + n1z * ra),
					p(b[0] + n1x * rb, b[1] + n1y * rb, b[2] + n1z * rb),
					p(b[0] + n0x * rb, b[1] + n0y * rb, b[2] + n0z * rb),
					k0, k1, k1, k0);
		}
	}

	/** Плоская лента на земле (в плоскости XZ, y = 0) между двумя точками. */
	void groundStroke(float x0, float z0, float x1, float z1, float halfW, int color) {
		float dx = x1 - x0, dz = z1 - z0;
		float len = (float) Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0e-6f) {
			return;
		}
		float px = -dz / len * halfW, pz = dx / len * halfW;
		quad(p(x0 + px, 0, z0 + pz), p(x0 - px, 0, z0 - pz), p(x1 - px, 0, z1 - pz), p(x1 + px, 0, z1 + pz),
				color, color, color, color);
	}

	/**
	 * Цельная плоская линия по земле (плоскость XZ) с общими вершинами и мягкими краями: без щелей и наложений в изломах.
	 * xz - пары координат, n - число точек. Центр линии цвета (rgb, aCenter), края (rgb, aEdge).
	 */
	void groundPoly(float[] xz, int n, boolean closed, float hw, int rgb, int aCenter, int aEdge) {
		if (n < 2) {
			return;
		}
		float[] lx = new float[n], lz = new float[n], rx = new float[n], rz = new float[n];
		for (int i = 0; i < n; i++) {
			int ip = closed ? (i + n - 1) % n : Math.max(0, i - 1);
			int in = closed ? (i + 1) % n : Math.min(n - 1, i + 1);
			float d0x = xz[i * 2] - xz[ip * 2], d0z = xz[i * 2 + 1] - xz[ip * 2 + 1];
			float d1x = xz[in * 2] - xz[i * 2], d1z = xz[in * 2 + 1] - xz[i * 2 + 1];
			float l0 = (float) Math.sqrt(d0x * d0x + d0z * d0z), l1 = (float) Math.sqrt(d1x * d1x + d1z * d1z);
			float n0x = l0 > 1e-7f ? -d0z / l0 : 0f, n0z = l0 > 1e-7f ? d0x / l0 : 0f;
			float n1x = l1 > 1e-7f ? -d1z / l1 : n0x, n1z = l1 > 1e-7f ? d1x / l1 : n0z;
			if (l0 <= 1e-7f) {
				n0x = n1x;
				n0z = n1z;
			}
			float mx = n0x + n1x, mz = n0z + n1z;
			float ml = (float) Math.sqrt(mx * mx + mz * mz);
			if (ml < 1e-5f) {
				mx = n1x;
				mz = n1z;
				ml = 1f;
			}
			mx /= ml;
			mz /= ml;
			float dot = mx * n1x + mz * n1z;
			float sc = 1f / Math.max(0.45f, dot);
			lx[i] = xz[i * 2] + mx * hw * sc;
			lz[i] = xz[i * 2 + 1] + mz * hw * sc;
			rx[i] = xz[i * 2] - mx * hw * sc;
			rz[i] = xz[i * 2 + 1] - mz * hw * sc;
		}
		int cc = argb(aCenter, rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255), ce = argb(aEdge, rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
		int segs = closed ? n : n - 1;
		for (int i = 0; i < segs; i++) {
			int j = (i + 1) % n;
			quad(p(lx[i], 0, lz[i]), p(xz[i * 2], 0, xz[i * 2 + 1]), p(xz[j * 2], 0, xz[j * 2 + 1]), p(lx[j], 0, lz[j]), ce, cc, cc, ce);
			quad(p(xz[i * 2], 0, xz[i * 2 + 1]), p(rx[i], 0, rz[i]), p(rx[j], 0, rz[j]), p(xz[j * 2], 0, xz[j * 2 + 1]), cc, ce, ce, cc);
		}
	}

	/**
	 * Цельная лента, повернутая к камере, с общими вершинами и мягкими краями (для лент неба, хвостов метеоритов).
	 * pts - точки (x,y,z), hw - полуширина в каждой точке, a - альфа центра в каждой точке.
	 */
	void softRibbon(float[][] pts, int n, float[] hw, float[] a, int rgb, float[] cam) {
		if (n < 2) {
			return;
		}
		float[][] L = new float[n][], R = new float[n][];
		for (int i = 0; i < n; i++) {
			float[] p0 = pts[Math.max(0, i - 1)], p1 = pts[Math.min(n - 1, i + 1)], c = pts[i];
			float dx = p1[0] - p0[0], dy = p1[1] - p0[1], dz = p1[2] - p0[2];
			float tx = cam[0] - c[0], ty = cam[1] - c[1], tz = cam[2] - c[2];
			float sx = dy * tz - dz * ty, sy = dz * tx - dx * tz, sz = dx * ty - dy * tx;
			float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
			if (sl < 1e-6f) {
				sx = 0f;
				sy = 1f;
				sz = 0f;
				sl = 1f;
			}
			sx = sx / sl * hw[i];
			sy = sy / sl * hw[i];
			sz = sz / sl * hw[i];
			L[i] = new float[] {c[0] + sx, c[1] + sy, c[2] + sz};
			R[i] = new float[] {c[0] - sx, c[1] - sy, c[2] - sz};
		}
		int r = rgb >> 16 & 255, g2 = rgb >> 8 & 255, b2 = rgb & 255;
		for (int i = 0; i < n - 1; i++) {
			int ca = argb(Math.max(0, Math.min(255, Math.round(a[i]))), r, g2, b2), cb = argb(Math.max(0, Math.min(255, Math.round(a[i + 1]))), r, g2, b2);
			int ea = argb(0, r, g2, b2);
			quad(p(L[i][0], L[i][1], L[i][2]), p(pts[i][0], pts[i][1], pts[i][2]), p(pts[i + 1][0], pts[i + 1][1], pts[i + 1][2]), p(L[i + 1][0], L[i + 1][1], L[i + 1][2]), ea, ca, cb, ea);
			quad(p(pts[i][0], pts[i][1], pts[i][2]), p(R[i][0], R[i][1], R[i][2]), p(R[i + 1][0], R[i + 1][1], R[i + 1][2]), p(pts[i + 1][0], pts[i + 1][1], pts[i + 1][2]), ca, ea, ea, cb);
		}
	}

	/** Плоское кольцо в плоскости XZ с градиентом цвета от внутреннего края к внешнему. */
	void flatRing(float r0, float r1, int segments, int cIn, int cOut) {
		segments = q(segments);
		float[][] t2 = cs(segments);
		for (int s = 0; s < segments; s++) {
			float c0 = t2[0][s], s0 = t2[1][s], c1 = t2[0][s + 1], s1 = t2[1][s + 1];
			quad(p(r0 * c0, 0, r0 * s0), p(r1 * c0, 0, r1 * s0), p(r1 * c1, 0, r1 * s1), p(r0 * c1, 0, r0 * s1),
					cIn, cOut, cOut, cIn);
		}
	}

	/** Лента, повернутая к камере (для молний и искр). cam = camLocal(). */
	void ribbon(float[] a, float[] b, float halfWidth, float[] cam, int color) {
		float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		float mx = (a[0] + b[0]) * 0.5f, my = (a[1] + b[1]) * 0.5f, mz = (a[2] + b[2]) * 0.5f;
		float tx = cam[0] - mx, ty = cam[1] - my, tz = cam[2] - mz;
		float sx = dy * tz - dz * ty, sy = dz * tx - dx * tz, sz = dx * ty - dy * tx;
		float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0e-6f) {
			return;
		}
		sx = sx / sl * halfWidth;
		sy = sy / sl * halfWidth;
		sz = sz / sl * halfWidth;
		quad(p(a[0] + sx, a[1] + sy, a[2] + sz), p(a[0] - sx, a[1] - sy, a[2] - sz),
				p(b[0] - sx, b[1] - sy, b[2] - sz), p(b[0] + sx, b[1] + sy, b[2] + sz),
				color, color, color, color);
	}

	/**
	 * Мягкая светящаяся линия: лента, повёрнутая к камере, яркая по центру и плавно гаснущая к краям
	 * (cCenter по оси линии, cEdge по краям). Для молний, лучей и контуров.
	 */
	void glowLine(float[] a, float[] b, float halfWidth, float[] cam, int cCenter, int cEdge) {
		float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
		float mx = (a[0] + b[0]) * 0.5f, my = (a[1] + b[1]) * 0.5f, mz = (a[2] + b[2]) * 0.5f;
		float tx = cam[0] - mx, ty = cam[1] - my, tz = cam[2] - mz;
		float sx = dy * tz - dz * ty, sy = dz * tx - dx * tz, sz = dx * ty - dy * tx;
		float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0e-8f) {
			return;
		}
		float k = halfWidth / sl;
		sx *= k;
		sy *= k;
		sz *= k;
		quad(p(a[0] - sx, a[1] - sy, a[2] - sz), p(a[0], a[1], a[2]), p(b[0], b[1], b[2]), p(b[0] - sx, b[1] - sy, b[2] - sz),
				cEdge, cCenter, cCenter, cEdge);
		quad(p(a[0], a[1], a[2]), p(a[0] + sx, a[1] + sy, a[2] + sz), p(b[0] + sx, b[1] + sy, b[2] + sz), p(b[0], b[1], b[2]),
				cCenter, cEdge, cEdge, cCenter);
	}

	/** Направление света в текущих локальных координатах (для моделей с готовыми нормалями). */
	float[] lightLocal() {
		Matrix4f inv = new Matrix4f(m).invert();
		Vector3f v = new Vector3f(KLX, KLY, KLZ);
		inv.transformDirection(v);
		float l = v.length();
		if (l < 1.0e-6f) {
			return new float[] {KLX, KLY, KLZ};
		}
		return new float[] {v.x / l, v.y / l, v.z / l};
	}

	/** Мягкий круглый спрайт, повернутый к камере: яркий центр (cIn) плавно угасает к краю (cOut). */
	void disc(float[] pos, float r, float[] cam, int cIn, int cOut) {
		int full = Settings.quality == 0 ? 10 : Settings.quality == 1 ? 16 : 22;
		// чем меньше спрайт на экране, тем меньше секторов (далёкая точка не нуждается в гладкой окружности)
		float dx = cam[0] - pos[0], dy = cam[1] - pos[1], dz = cam[2] - pos[2];
		float d2 = dx * dx + dy * dy + dz * dz;
		float ratio2 = d2 > 1.0e-6f ? r * r / d2 : 1f;
		int n = ratio2 > 0.0225f ? full : ratio2 > 0.0025f ? Math.min(full, 12) : ratio2 > 0.0004f ? 8 : 6;
		discN(pos, r, cam, cIn, cOut, n);
	}

	/** То же, но с заданным числом секторов (для далёких мелких спрайтов хватает 4–6). */
	void discN(float[] pos, float r, float[] cam, int cIn, int cOut, int n) {
		float vx = cam[0] - pos[0], vy = cam[1] - pos[1], vz = cam[2] - pos[2];
		float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (vl < 1.0e-6f) {
			return;
		}
		vx /= vl;
		vy /= vl;
		vz /= vl;
		float rx = vz, rz = -vx;
		float rl = (float) Math.sqrt(rx * rx + rz * rz);
		if (rl < 1.0e-6f) {
			rx = 1f;
			rz = 0f;
			rl = 1f;
		}
		rx /= rl;
		rz /= rl;
		float ux = vy * rz, uy = vz * rx - vx * rz, uz = -vy * rx;
		float[][] t2 = cs(n);
		float cx0 = pos[0], cy0 = pos[1], cz0 = pos[2];
		if (n < 9) {
			// мелкий далёкий спрайт: один «веер» без промежуточного кольца
			for (int i = 0; i < n; i++) {
				float c0 = t2[0][i] * r, s0 = t2[1][i] * r, c1 = t2[0][i + 1] * r, s1 = t2[1][i + 1] * r;
				quad(p(cx0, cy0, cz0),
						p(cx0 + rx * c0 + ux * s0, cy0 + uy * s0, cz0 + rz * c0 + uz * s0),
						p(cx0 + rx * c1 + ux * s1, cy0 + uy * s1, cz0 + rz * c1 + uz * s1),
						p(cx0, cy0, cz0), cIn, cOut, cOut, cIn);
			}
			return;
		}
		// два кольца: яркость падает по кривой, близкой к гауссиане (мягкое свечение вместо линейного конуса)
		int cMid = lerpColor(cIn, cOut, 0.58f);
		float rm = 0.5f;
		for (int i = 0; i < n; i++) {
			float ca = t2[0][i], sa = t2[1][i], cb = t2[0][i + 1], sb = t2[1][i + 1];
			float c0 = ca * r * rm, s0 = sa * r * rm, c1 = cb * r * rm, s1 = sb * r * rm;
			float C0 = ca * r, S0 = sa * r, C1 = cb * r, S1 = sb * r;
			quad(p(cx0, cy0, cz0),
					p(cx0 + rx * c0 + ux * s0, cy0 + uy * s0, cz0 + rz * c0 + uz * s0),
					p(cx0 + rx * c1 + ux * s1, cy0 + uy * s1, cz0 + rz * c1 + uz * s1),
					p(cx0, cy0, cz0), cIn, cMid, cMid, cIn);
			quad(p(cx0 + rx * c0 + ux * s0, cy0 + uy * s0, cz0 + rz * c0 + uz * s0),
					p(cx0 + rx * C0 + ux * S0, cy0 + uy * S0, cz0 + rz * C0 + uz * S0),
					p(cx0 + rx * C1 + ux * S1, cy0 + uy * S1, cz0 + rz * C1 + uz * S1),
					p(cx0 + rx * c1 + ux * s1, cy0 + uy * s1, cz0 + rz * c1 + uz * s1),
					cMid, cOut, cOut, cMid);
		}
	}

	/** Вертикальный мягкий эллипс-спрайт (поворачивается к камере только вокруг оси Y): для языков пламени. */
	void flameDisc(float[] pos, float rx, float ry, float[] cam, int cIn, int cOut) {
		float vx = cam[0] - pos[0], vz = cam[2] - pos[2];
		float vl = (float) Math.sqrt(vx * vx + vz * vz);
		if (vl < 1.0e-6f) {
			return;
		}
		float rxv = vz / vl, rzv = -vx / vl;
		int n = Settings.quality == 0 ? 8 : Settings.quality == 1 ? 12 : 16;
		float[][] t2 = cs(n);
		float cx0 = pos[0], cy0 = pos[1], cz0 = pos[2];
		for (int i = 0; i < n; i++) {
			float c0 = t2[0][i] * rx, s0 = t2[1][i] * ry, c1 = t2[0][i + 1] * rx, s1 = t2[1][i + 1] * ry;
			quad(p(cx0, cy0, cz0),
					p(cx0 + rxv * c0, cy0 + s0, cz0 + rzv * c0),
					p(cx0 + rxv * c1, cy0 + s1, cz0 + rzv * c1),
					p(cx0, cy0, cz0), cIn, cOut, cOut, cIn);
		}
	}

	/** Квадрат, всегда повернутый к камере. */
	void billboard(float[] pos, float half, float[] cam, int color) {
		float vx = cam[0] - pos[0], vy = cam[1] - pos[1], vz = cam[2] - pos[2];
		float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (vl < 1.0e-6f) {
			return;
		}
		vx /= vl;
		vy /= vl;
		vz /= vl;
		// right = up x v, up2 = v x right
		float rx = vz, ry = 0f, rz = -vx;
		float rl = (float) Math.sqrt(rx * rx + rz * rz);
		if (rl < 1.0e-6f) {
			rx = 1f;
			rz = 0f;
			rl = 1f;
		}
		rx /= rl;
		rz /= rl;
		float ux = vy * rz - vz * ry, uy = vz * rx - vx * rz, uz = vx * ry - vy * rx;
		quad(p(pos[0] - rx * half - ux * half, pos[1] - ry * half - uy * half, pos[2] - rz * half - uz * half),
				p(pos[0] + rx * half - ux * half, pos[1] + ry * half - uy * half, pos[2] + rz * half - uz * half),
				p(pos[0] + rx * half + ux * half, pos[1] + ry * half + uy * half, pos[2] + rz * half + uz * half),
				p(pos[0] - rx * half + ux * half, pos[1] - ry * half + uy * half, pos[2] - rz * half + uz * half),
				color, color, color, color);
	}
}
