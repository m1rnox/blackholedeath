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
			ok = true;
		} catch (Exception | LinkageError e) {
			ok = false;
		}
	}

	/** Рисует модель в текущей системе координат (начало в центре модели). Двустороннее освещение по нормалям. */
	static void draw(Gfx g) {
		load();
		if (!ok) {
			return;
		}
		float[] l = g.lightLocal();
		float amb = g.ambient;
		int nf = tri.length / 3;
		for (int f = 0; f < nf; f++) {
			int i0 = tri[f * 3], i1 = tri[f * 3 + 1], i2 = tri[f * 3 + 2];
			float d = Math.abs(nrm[f * 3] * l[0] + nrm[f * 3 + 1] * l[1] + nrm[f * 3 + 2] * l[2]);
			float s = amb + (1f - amb) * d;
			float[] a = Gfx.p(pos[i0 * 3], pos[i0 * 3 + 1], pos[i0 * 3 + 2]);
			float[] b = Gfx.p(pos[i1 * 3], pos[i1 * 3 + 1], pos[i1 * 3 + 2]);
			float[] c = Gfx.p(pos[i2 * 3], pos[i2 * 3 + 1], pos[i2 * 3 + 2]);
			int ca = Gfx.mul(col[i0], s), cb = Gfx.mul(col[i1], s), cc = Gfx.mul(col[i2], s);
			g.quad(a, b, c, c, ca, cb, cc, cc);
		}
	}
}
