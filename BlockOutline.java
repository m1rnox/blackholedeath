package com.blackholedeath;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Неоновая переливающаяся обводка блока, на который вы смотрите (рисуется поверх обычной). */
final class BlockOutline {
	private static long lastPos = Long.MIN_VALUE;
	private static long changeMs = 0;

	private BlockOutline() { }

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.blockOutline == Settings.BlockOutline.OFF || mc.level == null || mc.screen != null) {
			return;
		}
		HitResult hr = mc.hitResult;
		if (!(hr instanceof BlockHitResult bhr) || hr.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = bhr.getBlockPos();
		BlockState st = mc.level.getBlockState(pos);
		VoxelShape sh = st.getShape(mc.level, pos);
		if (sh.isEmpty()) {
			return;
		}
		long key = pos.asLong();
		if (key != lastPos) {
			lastPos = key;
			changeMs = now;
		}
		float appear = Gfx.smooth((now - changeMs) / 140f);
		List<AABB> boxes = sh.toAabbs();
		float w = new float[] {0.012f, 0.02f, 0.034f}[Math.max(0, Math.min(2, Settings.outlineWidth))];
		g.push();
		g.world(pos.getX(), pos.getY(), pos.getZ());
		float[] cl = g.camLocal();
		int count = 0;
		for (AABB b : boxes) {
			if (count++ >= 6) {
				break;
			}
			float e = 0.004f;
			float[] lo = {(float) b.minX - e, (float) b.minY - e, (float) b.minZ - e};
			float[] hi = {(float) b.maxX + e, (float) b.maxY + e, (float) b.maxZ + e};
			box(g, cl, lo, hi, w, now, appear);
		}
		g.pop();
	}

	private static float[] corner(float[] lo, float[] hi, int i) {
		return new float[] {(i & 1) != 0 ? hi[0] : lo[0], (i & 2) != 0 ? hi[1] : lo[1], (i & 4) != 0 ? hi[2] : lo[2]};
	}

	/** Цвет с переливом: фаза двигается по ребру, радужный режим меняет оттенок, остальные цвета мерцают яркостью. */
	private static int shade(long now, float phase, int alpha, int lift) {
		int idx = Settings.blockOutlineColor;
		int r, gg, b;
		if (idx >= 9) {
			int[] c = Gfx.hsvToRgb((now * 0.00028f + phase) % 1f, 0.85f, 1f);
			r = c[0];
			gg = c[1];
			b = c[2];
		} else {
			int[] c = Settings.color(idx, now, 1f);
			float k = 0.68f + 0.32f * Gfx.fsin(now * 0.004f - phase * Gfx.TAU * 2f);
			r = Math.round(c[0] * k);
			gg = Math.round(c[1] * k);
			b = Math.round(c[2] * k);
		}
		return Gfx.argb(Math.max(0, Math.min(255, alpha)), Math.min(255, r + lift), Math.min(255, gg + lift), Math.min(255, b + lift));
	}

	private static void line(Gfx g, float[] cl, float[] a, float[] b, float w, long now, float ph0, float ph1, float ap, float glowK, int segs) {
		for (int s = 0; s < segs; s++) {
			float f0 = s / (float) segs, f1 = (s + 1) / (float) segs;
			float[] p0 = Gfx.p(a[0] + (b[0] - a[0]) * f0, a[1] + (b[1] - a[1]) * f0, a[2] + (b[2] - a[2]) * f0);
			float[] p1 = Gfx.p(a[0] + (b[0] - a[0]) * f1, a[1] + (b[1] - a[1]) * f1, a[2] + (b[2] - a[2]) * f1);
			float ph = ph0 + (ph1 - ph0) * (f0 + f1) * 0.5f;
			g.ribbon(p0, p1, w * glowK, cl, shade(now, ph, Math.round(70 * ap), 0));
			g.ribbon(p0, p1, w, cl, shade(now, ph, Math.round(240 * ap), 90));
		}
	}

	private static void box(Gfx g, float[] cl, float[] lo, float[] hi, float w, long now, float ap) {
		Settings.BlockOutline mode = Settings.blockOutline;
		int segs = Settings.quality == 0 ? 3 : 6;
		int edge = 0;
		// грани-стекло
		if (mode == Settings.BlockOutline.FILL || mode == Settings.BlockOutline.GLOW) {
			int fa = mode == Settings.BlockOutline.FILL ? 55 : 26;
			for (int axis = 0; axis < 3; axis++) {
				int u = (axis + 1) % 3, v = (axis + 2) % 3;
				for (int side = 0; side < 2; side++) {
					int[] ci = new int[4];
					int[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
					for (int k = 0; k < 4; k++) {
						ci[k] = (side << axis) | (uv[k][0] << u) | (uv[k][1] << v);
					}
					float[] p0 = corner(lo, hi, ci[0]), p1 = corner(lo, hi, ci[1]), p2 = corner(lo, hi, ci[2]), p3 = corner(lo, hi, ci[3]);
					g.quad(Gfx.p(p0[0], p0[1], p0[2]), Gfx.p(p1[0], p1[1], p1[2]), Gfx.p(p2[0], p2[1], p2[2]), Gfx.p(p3[0], p3[1], p3[2]),
							shade(now, phaseOf(p0), Math.round(fa * ap), 0), shade(now, phaseOf(p1), Math.round(fa * ap), 0),
							shade(now, phaseOf(p2), Math.round(fa * ap), 0), shade(now, phaseOf(p3), Math.round(fa * ap), 0));
				}
			}
		}
		// рёбра
		for (int i = 0; i < 8; i++) {
			for (int bit = 1; bit <= 4; bit <<= 1) {
				if ((i & bit) != 0) {
					continue;
				}
				float[] a = corner(lo, hi, i), b = corner(lo, hi, i | bit);
				float ph0 = phaseOf(a), ph1 = phaseOf(b);
				switch (mode) {
					case CORNERS -> {
						float k = 0.3f;
						float[] m0 = {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
						float[] m1 = {b[0] - (b[0] - a[0]) * k, b[1] - (b[1] - a[1]) * k, b[2] - (b[2] - a[2]) * k};
						line(g, cl, a, m0, w * 1.4f, now, ph0, ph0 + (ph1 - ph0) * k, ap, 3.2f, 2);
						line(g, cl, m1, b, w * 1.4f, now, ph1 - (ph1 - ph0) * k, ph1, ap, 3.2f, 2);
					}
					case GLOW -> line(g, cl, a, b, w * 1.2f, now, ph0, ph1, ap, 4.5f, segs);
					case DOTS -> line(g, cl, a, b, w * 0.45f, now, ph0, ph1, ap * 0.55f, 2.2f, 2);
					default -> line(g, cl, a, b, w, now, ph0, ph1, ap, 3.2f, segs);
				}
				edge++;
			}
		}
		if (mode == Settings.BlockOutline.DOTS) {
			int n = Settings.quality == 0 ? 10 : 18;
			for (int d = 0; d < n; d++) {
				float s = ((now * 0.0011f) + d * (12f / n)) % 12f;
				int ei = (int) s;
				float f = s - ei;
				// ребро ei: перебираем в том же порядке
				int cnt = 0;
				for (int i = 0; i < 8; i++) {
					for (int bit = 1; bit <= 4; bit <<= 1) {
						if ((i & bit) != 0) {
							continue;
						}
						if (cnt++ != ei) {
							continue;
						}
						float[] a = corner(lo, hi, i), b = corner(lo, hi, i | bit);
						float[] pos = Gfx.p(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f);
						float ph = d / (float) n;
						g.billboard(pos, 0.045f * (w / 0.02f + 0.3f), cl, shade(now, ph, Math.round(255 * ap), 110));
						g.disc(pos, 0.13f * (w / 0.02f + 0.3f), cl, shade(now, ph, Math.round(150 * ap), 40), shade(now, ph, 0, 0));
					}
				}
			}
		}
	}

	private static float phaseOf(float[] p) {
		return (p[0] * 0.35f + p[1] * 0.25f + p[2] * 0.3f) % 1f;
	}
}
