package com.blackholedeath;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Настоящая 3D-модель Шахеда (упрощённая из исходной сетки в ~2 млн полигонов до ~5,5 тыс., цвета вершин сохранены).
 * Данные в ShahedData (base64). Нос направлен по +Z, верх по +Y, размах по X, длина около 0,98.
 */
final class ShahedModel {
	static final float LENGTH = 0.979f;
	private static boolean tried;
	private static boolean ok;
	private static float[] pos;
	private static int[] col;
	private static int[] tri;
	private static float[] nrm;
	/** Сглаженные нормали в углах треугольников (по 3 числа на угол, всего 9 на грань). */
	private static float[] cn;

	private ShahedModel() { }

	static boolean available() {
		load();
		return ok;
	}

	private static synchronized void load() {
		if (tried) {
			return;
		}
		tried = true;
		try {
			byte[] all = java.util.Base64.getDecoder().decode(String.join("", ShahedData.B64));
			ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
			int nv = bb.getInt(), nf = bb.getInt();
			pos = new float[nv * 3];
			for (int i = 0; i < nv * 3; i++) {
				pos[i] = bb.getFloat();
			}
			col = new int[nv];
			for (int i = 0; i < nv; i++) {
				int r = bb.get() & 255, g = bb.get() & 255, b = bb.get() & 255;
				col[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
			}
			tri = new int[nf * 3];
			for (int i = 0; i < nf * 3; i++) {
				tri[i] = bb.getShort() & 0xFFFF;
			}
			nrm = new float[nf * 3];
			for (int f = 0; f < nf; f++) {
				int a = tri[f * 3] * 3, b = tri[f * 3 + 1] * 3, c = tri[f * 3 + 2] * 3;
				float ux = pos[b] - pos[a], uy = pos[b + 1] - pos[a + 1], uz = pos[b + 2] - pos[a + 2];
				float vx = pos[c] - pos[a], vy = pos[c + 1] - pos[a + 1], vz = pos[c + 2] - pos[a + 2];
				float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
				float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				if (l < 1.0e-12f) {
					l = 1f;
				}
				nrm[f * 3] = nx / l;
				nrm[f * 3 + 1] = ny / l;
				nrm[f * 3 + 2] = nz / l;
			}
			smoothNormals(nv, nf);
			ok = true;
		} catch (Exception | LinkageError e) {
			ok = false;
		}
	}

	/**
	 * Нормали в углах граней: усредняются нормали соседних граней, если угол между ними меньше ~55°
	 * (плавные обтекаемые поверхности), а чёткие рёбра и сгибы крыльев остаются острыми.
	 */
	private static void smoothNormals(int nv, int nf) {
		int[] cnt = new int[nv + 1];
		for (int i = 0; i < nf * 3; i++) {
			cnt[tri[i] + 1]++;
		}
		for (int i = 0; i < nv; i++) {
			cnt[i + 1] += cnt[i];
		}
		int[] fill = new int[nv];
		int[] adj = new int[nf * 3];
		for (int f = 0; f < nf; f++) {
			for (int k = 0; k < 3; k++) {
				int v = tri[f * 3 + k];
				adj[cnt[v] + fill[v]++] = f;
			}
		}
		cn = new float[nf * 9];
		final float cosMax = (float) Math.cos(Math.toRadians(55.0));
		for (int f = 0; f < nf; f++) {
			float fx = nrm[f * 3], fy = nrm[f * 3 + 1], fz = nrm[f * 3 + 2];
			for (int k = 0; k < 3; k++) {
				int v = tri[f * 3 + k];
				float sx = 0f, sy = 0f, sz = 0f;
				for (int a = cnt[v]; a < cnt[v + 1]; a++) {
					int g2 = adj[a];
					float gx = nrm[g2 * 3], gy = nrm[g2 * 3 + 1], gz = nrm[g2 * 3 + 2];
					if (fx * gx + fy * gy + fz * gz >= cosMax) {
						sx += gx;
						sy += gy;
						sz += gz;
					}
				}
				float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
				if (l < 1.0e-9f) {
					sx = fx;
					sy = fy;
					sz = fz;
					l = 1f;
				}
				cn[f * 9 + k * 3] = sx / l;
				cn[f * 9 + k * 3 + 1] = sy / l;
				cn[f * 9 + k * 3 + 2] = sz / l;
			}
		}
	}

	/** Рисует модель в текущей системе координат (начало в центре модели). Двустороннее освещение по нормалям. */
	static void draw(Gfx g) {
		load();
		if (!ok) {
			return;
		}
		float[] cam = g.camLocal();
		int nf = tri.length / 3;
		for (int f = 0; f < nf; f++) {
			int i0 = tri[f * 3], i1 = tri[f * 3 + 1], i2 = tri[f * 3 + 2];
			float[] a = Gfx.p(pos[i0 * 3], pos[i0 * 3 + 1], pos[i0 * 3 + 2]);
			float[] b = Gfx.p(pos[i1 * 3], pos[i1 * 3 + 1], pos[i1 * 3 + 2]);
			float[] c = Gfx.p(pos[i2 * 3], pos[i2 * 3 + 1], pos[i2 * 3 + 2]);
			// двустороннее освещение: если грань смотрит от камеры, переворачиваем нормаль
			float side = (nrm[f * 3] * (cam[0] - a[0]) + nrm[f * 3 + 1] * (cam[1] - a[1]) + nrm[f * 3 + 2] * (cam[2] - a[2])) >= 0f ? 1f : -1f;
			int ca = g.shadeSoft(col[i0], side * cn[f * 9], side * cn[f * 9 + 1], side * cn[f * 9 + 2],
					pos[i0 * 3], pos[i0 * 3 + 1], pos[i0 * 3 + 2], 0.30f, 0.10f);
			int cb = g.shadeSoft(col[i1], side * cn[f * 9 + 3], side * cn[f * 9 + 4], side * cn[f * 9 + 5],
					pos[i1 * 3], pos[i1 * 3 + 1], pos[i1 * 3 + 2], 0.30f, 0.10f);
			int cc = g.shadeSoft(col[i2], side * cn[f * 9 + 6], side * cn[f * 9 + 7], side * cn[f * 9 + 8],
					pos[i2 * 3], pos[i2 * 3 + 1], pos[i2 * 3 + 2], 0.30f, 0.10f);
			g.quad(a, b, c, c, ca, cb, cc, cc);
		}
	}
}
