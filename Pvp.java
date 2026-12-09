package com.blackholedeath;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** PvP-функции: здоровье цели под прицелом и красивая метка вокруг тела, когда вы бьёте моба или игрока. */
final class Pvp {
	private static final class Mark {
		final Entity entity;
		final long start;

		Mark(Entity entity, long start) {
			this.entity = entity;
			this.start = start;
		}
	}

	private static final Map<Integer, Mark> MARKS = new HashMap<>();

	private Pvp() { }

	static void reset() {
		MARKS.clear();
	}

	/** Вызывается, когда локальный игрок ударил сущность. */
	static void onAttack(Entity e) {
		if (Settings.mark != Settings.Mark.OFF && e instanceof LivingEntity) {
			MARKS.put(e.getId(), new Mark(e, System.nanoTime() / 1_000_000L));
		}
	}

	// ------------------------------------------------------------------ цель под прицелом

	/** Ближайшая сущность на линии взгляда (до 7 блоков): моб или другой игрок. */
	static LivingEntity target(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		Vec3 eye = mc.player.getEyePosition();
		Vec3 look = mc.player.getLookAngle();
		LivingEntity best = null;
		double bestT = 7.0;
		for (Mob m : Tracker.MOBS.values()) {
			double t = hit(m, eye, look, bestT);
			if (t >= 0) {
				bestT = t;
				best = m;
			}
		}
		for (LivingEntity p : mc.level.players()) {
			if (p == mc.player) {
				continue;
			}
			double t = hit(p, eye, look, bestT);
			if (t >= 0) {
				bestT = t;
				best = p;
			}
		}
		return best;
	}

	private static double hit(LivingEntity e, Vec3 eye, Vec3 look, double maxT) {
		if (e.isRemoved() || e.isInvisible() || e.isDeadOrDying()) {
			return -1;
		}
		double cx = e.getX() - eye.x, cy = e.getY() + e.getBbHeight() * 0.5 - eye.y, cz = e.getZ() - eye.z;
		double t = cx * look.x + cy * look.y + cz * look.z;
		if (t < 0 || t > maxT) {
			return -1;
		}
		double px = cx - look.x * t, py = cy - look.y * t, pz = cz - look.z * t;
		double r = Math.max(e.getBbWidth() * 0.65, e.getBbHeight() * 0.55);
		return px * px + py * py + pz * pz < r * r ? t : -1;
	}

	static void extract(GuiGraphicsExtractor g, Minecraft mc) {
		if (!Settings.hpBar || mc.player == null || mc.screen != null) {
			return;
		}
		LivingEntity t = target(mc);
		if (t == null) {
			return;
		}
		String name = t.getName().getString();
		float hp = Math.max(0f, t.getHealth()), max = Math.max(1f, t.getMaxHealth());
		String hpText = String.format("%.1f", hp);
		int pw = Math.max(112, mc.font.width(name) + 30);
		int ph = 34;
		int x = g.guiWidth() / 2 + 22, y = g.guiHeight() / 2 - ph / 2;
		Neon.panel(g, x, y, pw, ph, Neon.PURPLE);
		g.text(mc.font, name, x + 8, y + 6, Neon.TEXT, true);
		g.text(mc.font, hpText, x + pw - 8 - mc.font.width(hpText), y + 6, Neon.PURPLE, true);
		int bx = x + 8, by = y + 22, bw = pw - 16;
		g.fill(bx, by, bx + bw, by + 5, 0xFF1B2433);
		int fw = Math.round(bw * Math.min(1f, hp / max));
		int col = hp / max > 0.5f ? Neon.PURPLE : hp / max > 0.25f ? Neon.ORANGE : 0xFFFF4D4D;
		g.fill(bx, by, bx + fw, by + 5, col);
		g.fill(bx, by, bx + fw, by + 1, Neon.withAlpha(0xFFFFFF, 90));
	}

	// ------------------------------------------------------------------ метки вокруг тела

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (Settings.mark == Settings.Mark.OFF || MARKS.isEmpty()) {
			return;
		}
		long dur = Settings.markSeconds * 1000L;
		float a = Tracker.alpha(now);
		float oldAmbient = g.ambient;
		g.ambient = 0.8f;
		for (Iterator<Mark> it = MARKS.values().iterator(); it.hasNext();) {
			Mark m = it.next();
			long age = now - m.start;
			Entity e = m.entity;
			if (age > dur || e.isRemoved()) {
				it.remove();
				continue;
			}
			double x = e.xo + (e.getX() - e.xo) * a, y = e.yo + (e.getY() - e.yo) * a, z = e.zo + (e.getZ() - e.zo) * a;
			double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
			if (dx * dx + dy * dy + dz * dz > 48.0 * 48.0) {
				continue;
			}
			float fade = Gfx.smooth(age / 160f) * (1f - Gfx.smooth((age - (dur - 450f)) / 450f));
			if (fade <= 0.01f) {
				continue;
			}
			float w = e.getBbWidth(), h = e.getBbHeight();
			float R = Math.max(0.55f, w * 0.85f + 0.25f);
			int[] rgb = Settings.color(Settings.markColor, now, 1f);
			g.push();
			g.world(x, y, z);
			float t = age * 0.001f;
			switch (Settings.mark) {
				case CRYSTALS -> crystals(g, R, h, t, rgb, fade, e.getId());
				case BOLTS -> bolts(g, R, h, t, rgb, fade, e.getId());
				case STARS -> stars(g, R, h, t, rgb, fade, e.getId());
				case RINGS -> rings(g, R, h, t, rgb, fade);
				default -> { }
			}
			g.pop();
		}
		g.ambient = oldAmbient;
	}

	private static void crystals(Gfx g, float R, float h, float t, int[] rgb, float fade, int id) {
		int n = Math.max(6, Math.round(14 * Settings.particles()));
		for (int i = 0; i < n; i++) {
			float ang = t * 1.5f + i * Gfx.TAU / n + ExplosionFx.rh(id, i) * 0.4f;
			float rad = R * (0.85f + 0.2f * Gfx.fsin(t * 2.2f + i));
			float yy = h * (0.08f + 0.84f * ((i * 0.618f) % 1f)) + Gfx.fsin(t * 2f + i * 1.7f) * 0.08f;
			float size = (0.15f + 0.08f * ((i * 7) % 3)) * Math.min(1.5f, 0.8f + h * 0.3f);
			float pop = Gfx.smooth(t * 5f - i * 0.04f);
			int base = (i % 2 == 0) ? Gfx.argb(215, rgb[0], rgb[1], rgb[2])
					: Gfx.argb(215, Math.min(255, rgb[0] + 70), Math.min(255, rgb[1] + 70), Math.min(255, rgb[2] + 70));
			crystal(g, (float) Math.cos(ang) * rad, yy, (float) Math.sin(ang) * rad, size * pop, t * 2.5f + i, base, fade);
		}
	}

	private static void crystal(Gfx g, float cx, float cy, float cz, float size, float spin, int color, float fade) {
		if (size < 0.005f) {
			return;
		}
		g.push();
		g.translate(cx, cy, cz);
		g.rotY(spin);
		g.rotX(spin * 0.6f);
		float w = size * 0.55f, hh = size;
		float[][] v = {{0, hh, 0}, {0, -hh, 0}, {w, 0, 0}, {0, 0, w}, {-w, 0, 0}, {0, 0, -w}};
		int[][] faces = {{0, 2, 3}, {0, 3, 4}, {0, 4, 5}, {0, 5, 2}, {1, 3, 2}, {1, 4, 3}, {1, 5, 4}, {1, 2, 5}};
		float[] shade = {1.15f, 0.9f, 0.7f, 1.0f, 0.8f, 0.6f, 0.75f, 0.95f};
		int alpha = Math.round((color >>> 24) * fade);
		for (int f = 0; f < 8; f++) {
			int c = Gfx.withAlpha(Gfx.mul(color, shade[f]), alpha);
			float[] a = v[faces[f][0]], b = v[faces[f][1]], d = v[faces[f][2]];
			g.quad(Gfx.p(a[0], a[1], a[2]), Gfx.p(b[0], b[1], b[2]), Gfx.p(d[0], d[1], d[2]), Gfx.p(d[0], d[1], d[2]), c, c, c, c);
		}
		g.pop();
	}

	private static void bolts(Gfx g, float R, float h, float t, int[] rgb, float fade, int id) {
		float[] cam = g.camLocal();
		int n = Math.max(3, Math.round(6 * Settings.particles()));
		int glow = Gfx.argb(Math.round(110 * fade), rgb[0], rgb[1], rgb[2]);
		int core = Gfx.argb(Math.round(255 * fade), Math.min(255, rgb[0] + 110), Math.min(255, rgb[1] + 110), Math.min(255, rgb[2] + 110));
		for (int i = 0; i < n; i++) {
			if (((t * 7f + i * 0.37f) % 1f) > 0.82f) {
				continue; // мерцание
			}
			float ang = t * 0.9f + i * Gfx.TAU / n;
			float bx = (float) Math.cos(ang) * R, bz = (float) Math.sin(ang) * R;
			float y0 = h * (0.15f + 0.5f * ExplosionFx.rh(id, i + 40)), len = h * 0.45f;
			float px = bx, py = y0 + len, pz = bz;
			for (int k = 1; k <= 5; k++) {
				float u = k / 5f;
				float off = ((k % 2 == 0) ? 1f : -1f) * 0.12f * (1f - 0.3f * u);
				float nx = bx + (float) -Math.sin(ang) * off, nz = bz + (float) Math.cos(ang) * off;
				float ny = y0 + len * (1f - u);
				g.ribbon(Gfx.p(px, py, pz), Gfx.p(nx, ny, nz), 0.07f, cam, glow);
				g.ribbon(Gfx.p(px, py, pz), Gfx.p(nx, ny, nz), 0.022f, cam, core);
				px = nx;
				py = ny;
				pz = nz;
			}
		}
	}

	private static void stars(Gfx g, float R, float h, float t, int[] rgb, float fade, int id) {
		float[] cam = g.camLocal();
		int n = Math.max(4, Math.round(9 * Settings.particles()));
		for (int i = 0; i < n; i++) {
			float ang = t * 1.1f + i * Gfx.TAU / n;
			float rad = R * (0.8f + 0.25f * Gfx.fsin(t * 2.4f + i));
			float yy = h * (0.1f + 0.85f * ((i * 0.37f + t * 0.3f) % 1f));
			float s = (0.12f + 0.06f * Gfx.fsin(t * 6f + i * 2f)) * Math.min(1.5f, 0.8f + h * 0.25f);
			float[] pos = {(float) Math.cos(ang) * rad, yy, (float) Math.sin(ang) * rad};
			float vx = cam[0] - pos[0], vz = cam[2] - pos[2];
			float vl = Math.max(1.0e-4f, (float) Math.sqrt(vx * vx + vz * vz));
			float rx = vz / vl, rz = -vx / vl;
			int glow = Gfx.argb(Math.round(120 * fade), rgb[0], rgb[1], rgb[2]);
			int core = Gfx.argb(Math.round(255 * fade), Math.min(255, rgb[0] + 100), Math.min(255, rgb[1] + 100), Math.min(255, rgb[2] + 100));
			g.ribbon(Gfx.p(pos[0], pos[1] - s, pos[2]), Gfx.p(pos[0], pos[1] + s, pos[2]), 0.035f, cam, core);
			g.ribbon(Gfx.p(pos[0] - rx * s, pos[1], pos[2] - rz * s), Gfx.p(pos[0] + rx * s, pos[1], pos[2] + rz * s), 0.035f, cam, core);
			g.billboard(Gfx.p(pos[0], pos[1], pos[2]), s * 0.9f, cam, glow);
		}
	}

	private static void rings(Gfx g, float R, float h, float t, int[] rgb, float fade) {
		for (int k = 0; k < 3; k++) {
			float ph = (t * 1.1f + k / 3f) % 1f;
			float yy = h * ph;
			float edge = Math.min(1f, Math.min(ph, 1f - ph) * 5f);
			g.push();
			g.translate(0f, yy, 0f);
			g.torus(R * (0.95f + 0.1f * ph), 0.035f, 40, 5, Gfx.argb(Math.round(230 * fade * edge), rgb[0], rgb[1], rgb[2]), false);
			g.torus(R * (0.95f + 0.1f * ph), 0.09f, 40, 5, Gfx.argb(Math.round(60 * fade * edge), rgb[0], rgb[1], rgb[2]), false);
			g.pop();
		}
	}
}
