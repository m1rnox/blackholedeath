package com.blackholedeath;

import java.util.ArrayDeque;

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

	final VertexConsumer vc;
	final Matrix4f base;
	final double cx, cy, cz;
	final long now;
	Matrix4f m = new Matrix4f();
	/** Яркость теней: 0.42 = заметные тени, 1 = без освещения. */
	float ambient = 0.42f;

	private final ArrayDeque<Matrix4f> stack = new ArrayDeque<>();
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
		stack.push(new Matrix4f(m));
	}

	void pop() {
		m = stack.pop();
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

	/** Цвет с учетом освещения нормалью (nx, ny, nz) в локальных координатах. */
	int shade(int color, float nx, float ny, float nz) {
		if (ambient >= 0.999f) {
			return color;
		}
		n.set(nx, ny, nz);
		m.transformDirection(n);
		float len = n.length();
		if (len < 1.0e-6f) {
			return color;
		}
		float d = (n.x * LX + n.y * LY + n.z * LZ) / len;
		float s = ambient + (1f - ambient) * Math.max(0f, d);
		return mul(color, s);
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

	private void vx(float x, float y, float z, int c) {
		t.set(x, y, z);
		m.transformPosition(t);
		vc.addVertex(base, t.x, t.y, t.z).setColor(c);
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

	static float[] p(float x, float y, float z) {
		return new float[] {x, y, z};
	}

	// ------------------------------------------------------------ примитивы

	void sphere(float rx, float ry, float rz, int color, int stacks, int slices, boolean lit) {
		lumpy(rx, ry, rz, 0f, 0f, 0f, color, stacks, slices, lit);
	}

	/** Сфера с "рваной" поверхностью (для огня, дыма, огненного шара). */
	void lumpy(float rx, float ry, float rz, float amp, float seed, float time, int color,
			int stacks, int slices, boolean lit) {
		float[][][] pts = new float[stacks + 1][slices + 1][];
		int[][] cols = new int[stacks + 1][slices + 1];
		for (int i = 0; i <= stacks; i++) {
			float lat = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
			float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat);
			for (int j = 0; j <= slices; j++) {
				float lon = TAU * j / slices;
				float ux = cl * (float) Math.cos(lon), uy = sl, uz = cl * (float) Math.sin(lon);
				float k = 1f + amp * noise(lat, lon, seed, time);
				pts[i][j] = new float[] {rx * ux * k, ry * uy * k, rz * uz * k};
				cols[i][j] = lit ? shade(color, ux, uy, uz) : color;
			}
		}
		for (int i = 0; i < stacks; i++) {
			for (int j = 0; j < slices; j++) {
				quad(pts[i][j], pts[i][j + 1], pts[i + 1][j + 1], pts[i + 1][j],
						cols[i][j], cols[i][j + 1], cols[i + 1][j + 1], cols[i + 1][j]);
			}
		}
	}

	static float noise(float lat, float lon, float seed, float time) {
		double v = Math.sin(lon * 3 + seed + time * 1.7) * Math.cos(lat * 2.0 + seed * 0.7)
				+ 0.7 * Math.sin(lat * 5 - lon * 2 + time * 1.1 + seed * 1.3)
				+ 0.5 * Math.sin(lon * 7 + lat * 3 - time * 2.3 + seed * 2.1);
		return (float) (v / 2.2);
	}

	/** Цилиндр/конус вдоль +Y от 0 до h. */
	void cylinder(float r0, float r1, float h, int sides, int color, boolean lit, boolean caps) {
		for (int s = 0; s < sides; s++) {
			float a0 = TAU * s / sides, a1 = TAU * (s + 1) / sides;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
			float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			float slope = (r0 - r1) / Math.max(h, 1.0e-4f);
			int k0 = lit ? shade(color, c0, slope, s0) : color;
			int k1 = lit ? shade(color, c1, slope, s1) : color;
			quad(p(r0 * c0, 0, r0 * s0), p(r0 * c1, 0, r0 * s1), p(r1 * c1, h, r1 * s1), p(r1 * c0, h, r1 * s0),
					k0, k1, k1, k0);
			if (caps) {
				int top = lit ? shade(color, 0, 1, 0) : color;
				int bot = lit ? shade(color, 0, -1, 0) : color;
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
		for (int i = 0; i < segA; i++) {
			float a0 = TAU * i / segA, a1 = TAU * (i + 1) / segA;
			for (int j = 0; j < segB; j++) {
				float b0 = TAU * j / segB, b1 = TAU * (j + 1) / segB;
				float[] p00 = tp(major, minor, a0, b0), p10 = tp(major, minor, a1, b0);
				float[] p11 = tp(major, minor, a1, b1), p01 = tp(major, minor, a0, b1);
				int c00 = lit ? shade(color, p00[3], p00[4], p00[5]) : color;
				int c10 = lit ? shade(color, p10[3], p10[4], p10[5]) : color;
				int c11 = lit ? shade(color, p11[3], p11[4], p11[5]) : color;
				int c01 = lit ? shade(color, p01[3], p01[4], p01[5]) : color;
				quad(p00, p10, p11, p01, c00, c10, c11, c01);
			}
		}
	}

	private static float[] tp(float major, float minor, float a, float b) {
		float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
		float cb = (float) Math.cos(b), sb = (float) Math.sin(b);
		float rad = major + minor * cb;
		return new float[] {rad * ca, minor * sb, rad * sa, cb * ca, sb, cb * sa};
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
		for (int s = 0; s < sides; s++) {
			float a0 = TAU * s / sides, a1 = TAU * (s + 1) / sides;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
			float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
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

	/** Плоское кольцо в плоскости XZ с градиентом цвета от внутреннего края к внешнему. */
	void flatRing(float r0, float r1, int segments, int cIn, int cOut) {
		for (int s = 0; s < segments; s++) {
			float a0 = TAU * s / segments, a1 = TAU * (s + 1) / segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
			float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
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
