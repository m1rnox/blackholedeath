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

	/** Вспышка неоновых частиц в точке удара. */
	private static final class Burst {
		final double x, y, z, hy;
		final long start;
		final int seed;
		final boolean lightning;
		LightningFx.Bolt bolt;

		Burst(double x, double y, double z, double hy, long start, int seed, boolean lightning) {
			this.lightning = lightning;
			this.x = x;
			this.y = y;
			this.z = z;
			this.hy = hy;
			this.start = start;
			this.seed = seed;
		}
	}

	private static final java.util.ArrayList<Burst> BURSTS = new java.util.ArrayList<>();
	private static int burstSeq = 1;

	private Pvp() { }

	static void reset() {
		MARKS.clear();
		BURSTS.clear();
	}

	/** Вызывается, когда локальный игрок ударил сущность. */
	static void onAttack(Entity e) {
		long now = System.nanoTime() / 1_000_000L;
		if (Settings.mark != Settings.Mark.OFF && e instanceof LivingEntity) {
			MARKS.put(e.getId(), new Mark(e, now));
		}
		if (Settings.hitFx != Settings.HitFx.OFF && e instanceof LivingEntity) {
			if (BURSTS.size() > 24) {
				BURSTS.remove(0);
			}
			boolean lt = Settings.hitFx == Settings.HitFx.LIGHTNING;
			BURSTS.add(new Burst(e.getX(), e.getY(), e.getZ(), e.getBbHeight() * 0.62, now, burstSeq++ * 7919, lt));
			if (lt) {
				lightningSound(e, now);
			}
		}
	}

	private static long lastThunder = 0;

	/** Треск удара и (не чаще раза в секунду) раскат грома. */
	private static void lightningSound(Entity e, long now) {
		net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		Sounds.play(level, Sounds.HOLE_ZAP2, e.getX(), e.getY() + 1.0, e.getZ(), 1.6f, 1.25f + 0.2f * (burstSeq % 3));
		if (now - lastThunder > 1100) {
			lastThunder = now;
			Sounds.play(level, Sounds.THUNDER, e.getX(), e.getY() + 2.0, e.getZ(), 0.9f, 1.15f + 0.15f * (burstSeq % 3));
		}
	}

	/** Белая вспышка экрана от молнии (слабая, зависит от расстояния). */
	static void extractFlash(GuiGraphicsExtractor g, Minecraft mc) {
		if (BURSTS.isEmpty() || mc.player == null) {
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		float f = 0f;
		for (Burst b : BURSTS) {
			if (!b.lightning) {
				continue;
			}
			double dx = b.x - mc.player.getX(), dy = b.y - mc.player.getY(), dz = b.z - mc.player.getZ();
			f = Math.max(f, LightningFx.screenFlash((now - b.start) * 0.001f, Math.sqrt(dx * dx + dy * dy + dz * dz)));
		}
		int a = Math.round(Math.max(0f, Math.min(0.5f, f)) * 255f);
		if (a > 0) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), (a << 24) | 0x00C8D8FF);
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
		float frac = Math.min(1f, hp / max);
		String hpText = String.format("%.1f", hp);
		int col = frac > 0.5f ? Neon.PURPLE : frac > 0.25f ? Neon.ORANGE : 0xFFFF4D4D;
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		if (Settings.hpSize == 0) {
			// мини: число и тонкая полоска рядом с прицелом, без рамки
			int x = cx + 12, y = cy - 8;
			g.text(mc.font, hpText, x, y, col, true);
			int bw = 40, by = y + 10;
			g.fill(x, by, x + bw, by + 3, 0xB0101820);
			g.fill(x, by, x + Math.round(bw * frac), by + 3, col);
			return;
		}
		if (Settings.hpSize == 1) {
			// малый: узкая панель, имя обрезается
			String shown = name.length() > 12 ? name.substring(0, 11) + "." : name;
			int pw = Math.max(64, mc.font.width(shown) + mc.font.width(hpText) + 22), ph = 22;
			int x = cx + 14, y = cy - ph / 2;
			Neon.panel(g, x, y, pw, ph, col);
			g.text(mc.font, shown, x + 5, y + 4, Neon.TEXT, false);
			g.text(mc.font, hpText, x + pw - 5 - mc.font.width(hpText), y + 4, col, false);
			int bx = x + 5, by = y + 15, bw = pw - 10;
			g.fill(bx, by, bx + bw, by + 3, 0xFF1B2433);
			g.fill(bx, by, bx + Math.round(bw * frac), by + 3, col);
			return;
		}
		int pw = Math.max(112, mc.font.width(name) + 30);
		int ph = 34;
		int x = cx + 22, y = cy - ph / 2;
		Neon.panel(g, x, y, pw, ph, Neon.PURPLE);
		g.text(mc.font, name, x + 8, y + 6, Neon.TEXT, true);
		g.text(mc.font, hpText, x + pw - 8 - mc.font.width(hpText), y + 6, col, true);
		int bx = x + 8, by = y + 22, bw = pw - 16;
		g.fill(bx, by, bx + bw, by + 5, 0xFF1B2433);
		int fw = Math.round(bw * frac);
		g.fill(bx, by, bx + fw, by + 5, col);
		g.fill(bx, by, bx + fw, by + 1, Neon.withAlpha(0xFFFFFF, 90));
	}

	// ------------------------------------------------------------------ метки вокруг тела

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		renderBursts(g, now, cam);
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

	// ------------------------------------------------------------------ неоновые частицы удара

	private static void renderBursts(Gfx g, long now, Vec3 cam) {
		if (BURSTS.isEmpty()) {
			return;
		}
		int[] rgb = Settings.color(Settings.hitFxColor, now, 1f);
		for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext();) {
			Burst b = it.next();
			float age = (now - b.start) * 0.001f;
			float life = b.lightning ? LightningFx.LIFE : Settings.hitFx == Settings.HitFx.SPIRAL ? 1.3f : 1.0f;
			if (age > life) {
				it.remove();
				continue;
			}
			double dx = b.x - cam.x, dy = b.y - cam.y, dz = b.z - cam.z;
			if (dx * dx + dy * dy + dz * dz > (b.lightning ? 110.0 * 110.0 : 40.0 * 40.0)) {
				continue;
			}
			if (b.lightning) {
				if (b.bolt == null) {
					b.bolt = new LightningFx.Bolt();
				}
				g.push();
				g.world(b.x, b.y, b.z);
				LightningFx.draw(g, g.camLocal(), b.bolt, age, b.seed, (float) b.hy, Settings.quality);
				g.pop();
				continue;
			}
			float u = age / life;
			g.push();
			g.world(b.x, b.y, b.z);
			float[] cl = g.camLocal();
			switch (Settings.hitFx) {
				case PHOTO -> fxPhoto(g, cl, (float) b.hy, age, u, rgb, b.seed);
				case SPARKS -> fxSparks(g, cl, (float) b.hy, age, u, rgb, b.seed);
				case CUBES -> fxCubes(g, cl, (float) b.hy, age, u, rgb, b.seed);
				case SPIRAL -> fxSpiral(g, cl, (float) b.hy, age, u, rgb, b.seed);
				case WAVES -> fxWaves(g, (float) b.hy, u, rgb);
				default -> { }
			}
			g.pop();
		}
	}

	private static int neon(int[] rgb, int a, int lift) {
		return Gfx.argb(Math.max(0, Math.min(255, a)), Math.min(255, rgb[0] + lift), Math.min(255, rgb[1] + lift), Math.min(255, rgb[2] + lift));
	}

	/** Звёздочки-вспышки, светящиеся пятна и кольцо на земле, как на фото. */
	private static void fxPhoto(Gfx g, float[] cl, float hy, float age, float u, int[] rgb, int seed) {
		int n = Math.max(8, Math.round(26 * Settings.particles()));
		float fade = 1f - Gfx.smooth((u - 0.45f) / 0.55f);
		for (int i = 0; i < n; i++) {
			float ang = ExplosionFx.rh(seed, i) * Gfx.TAU;
			float spd = 0.9f + 1.6f * ExplosionFx.rh(seed, i + 100);
			float e = (ExplosionFx.rh(seed, i + 200) - 0.35f) * 1.2f;
			float d = 2.3f * spd * (1f - (float) Math.exp(-2.6f * age)) / 2.6f;
			float x = (float) Math.cos(ang) * d * (1f - Math.abs(e) * 0.4f), z = (float) Math.sin(ang) * d * (1f - Math.abs(e) * 0.4f);
			float y = hy + e * d + age * 0.55f - 0.15f * age * age;
			float tw = 0.6f + 0.4f * Gfx.fsin(age * 14f + i * 1.7f);
			float s = (0.06f + 0.07f * ExplosionFx.rh(seed, i + 300)) * (1f + 0.5f * (1f - u)) * tw;
			star(g, cl, x, y, z, s, rgb, fade);
		}
		// мягкие светящиеся пятна
		for (int i = 0; i < 5; i++) {
			float ang = ExplosionFx.rh(seed, i + 400) * Gfx.TAU;
			float d = 0.25f + 0.5f * u;
			float[] pos = Gfx.p((float) Math.cos(ang) * d, hy * (0.7f + 0.5f * ExplosionFx.rh(seed, i + 500)) + age * 0.3f, (float) Math.sin(ang) * d);
			g.disc(pos, 0.2f * (1f - u * 0.6f), cl, neon(rgb, Math.round(120 * (1f - u)), 40), neon(rgb, 0, 0));
		}
		// кольцо на земле
		float rr = 0.35f + 1.25f * Gfx.smooth(u * 1.4f);
		g.push();
		g.translate(0f, 0.04f, 0f);
		float ra = Math.max(0f, 1f - u * 1.1f);
		g.flatRing(rr - 0.1f, rr + 0.02f, 40, neon(rgb, 0, 0), neon(rgb, Math.round(240 * ra), 60));
		g.flatRing(rr - 0.02f, rr + 0.1f, 40, neon(rgb, Math.round(240 * ra), 60), neon(rgb, 0, 0));
		g.pop();
	}

	/** Четырёхконечная звёздочка со свечением. */
	static void star(Gfx g, float[] cl, float x, float y, float z, float s, int[] rgb, float fade) {
		if (fade <= 0.01f || s < 0.01f) {
			return;
		}
		float vx = cl[0] - x, vz = cl[2] - z;
		float vl = Math.max(1.0e-4f, (float) Math.sqrt(vx * vx + vz * vz));
		float rx = vz / vl, rz = -vx / vl;
		int core = neon(rgb, Math.round(255 * fade), 110);
		int glow = neon(rgb, Math.round(110 * fade), 0);
		g.ribbon(Gfx.p(x, y - s * 1.5f, z), Gfx.p(x, y + s * 1.5f, z), s * 0.28f, cl, core);
		g.ribbon(Gfx.p(x - rx * s * 1.5f, y, z - rz * s * 1.5f), Gfx.p(x + rx * s * 1.5f, y, z + rz * s * 1.5f), s * 0.28f, cl, core);
		g.billboard(Gfx.p(x, y, z), s * 1.1f, cl, glow);
	}

	private static void fxSparks(Gfx g, float[] cl, float hy, float age, float u, int[] rgb, int seed) {
		int n = Math.max(10, Math.round(30 * Settings.particles()));
		float fade = 1f - Gfx.smooth((u - 0.5f) / 0.5f);
		for (int i = 0; i < n; i++) {
			float ang = ExplosionFx.rh(seed, i) * Gfx.TAU;
			float spd = 2.5f + 3.5f * ExplosionFx.rh(seed, i + 100);
			float e = (ExplosionFx.rh(seed, i + 200) - 0.3f) * 1.4f;
			float vx = (float) Math.cos(ang) * spd, vz = (float) Math.sin(ang) * spd, vy = e * spd;
			float t1 = age, t0 = Math.max(0f, age - 0.07f);
			float x1 = vx * t1, y1 = hy + vy * t1 - 4.5f * t1 * t1, z1 = vz * t1;
			float x0 = vx * t0, y0 = hy + vy * t0 - 4.5f * t0 * t0, z0 = vz * t0;
			g.ribbon(Gfx.p(x0, y0, z0), Gfx.p(x1, y1, z1), 0.05f, cl, neon(rgb, Math.round(90 * fade), 0));
			g.ribbon(Gfx.p(x0, y0, z0), Gfx.p(x1, y1, z1), 0.016f, cl, neon(rgb, Math.round(255 * fade), 120));
		}
	}

	private static void fxCubes(Gfx g, float[] cl, float hy, float age, float u, int[] rgb, int seed) {
		int n = Math.max(6, Math.round(16 * Settings.particles()));
		float fade = 1f - Gfx.smooth((u - 0.5f) / 0.5f);
		for (int i = 0; i < n; i++) {
			float ang = ExplosionFx.rh(seed, i) * Gfx.TAU;
			float spd = 1.2f + 2.0f * ExplosionFx.rh(seed, i + 100);
			float e = ExplosionFx.rh(seed, i + 200) * 1.3f;
			float x = (float) Math.cos(ang) * spd * age, z = (float) Math.sin(ang) * spd * age;
			float y = hy + e * spd * age - 3.2f * age * age;
			float sz = 0.05f + 0.05f * ExplosionFx.rh(seed, i + 300);
			g.push();
			g.translate(x, y, z);
			g.rotY(age * (4f + i % 5));
			g.rotX(age * (3f + i % 4));
			g.box(sz, sz, sz, neon(rgb, Math.round(235 * fade), 40), false);
			g.box(sz * 1.9f, sz * 1.9f, sz * 1.9f, neon(rgb, Math.round(70 * fade), 0), false);
			g.pop();
		}
	}

	private static void fxSpiral(Gfx g, float[] cl, float hy, float age, float u, int[] rgb, int seed) {
		float fade = 1f - Gfx.smooth((u - 0.6f) / 0.4f);
		int pts = Math.max(6, Math.round(14 * Settings.particles()));
		for (int strand = 0; strand < 3; strand++) {
			for (int k = 0; k < pts; k++) {
				float f = k / (float) pts;
				float lag = f * 0.55f;
				float tt = Math.max(0f, age - lag);
				float ang = tt * 7f + strand * 2.094f;
				float rad = 0.45f + 0.35f * Math.min(1f, tt * 1.5f);
				float y = hy * 0.2f + tt * 1.9f;
				float a = (1f - f) * fade * (age > lag ? 1f : 0f);
				if (a <= 0.01f) {
					continue;
				}
				float[] pos = Gfx.p((float) Math.cos(ang) * rad, y, (float) Math.sin(ang) * rad);
				g.billboard(pos, 0.045f + 0.03f * (1f - f), cl, neon(rgb, Math.round(255 * a), 90));
				g.billboard(pos, 0.12f * (1f - f * 0.5f), cl, neon(rgb, Math.round(70 * a), 0));
			}
		}
	}

	private static void fxWaves(Gfx g, float hy, float u, int[] rgb) {
		for (int k = 0; k < 3; k++) {
			float ph = u * 1.5f - k * 0.18f;
			if (ph <= 0f || ph >= 1f) {
				continue;
			}
			float r = 0.2f + 1.7f * Gfx.smooth(ph);
			float a = 1f - ph;
			g.push();
			g.translate(0f, hy + (k - 1) * 0.12f, 0f);
			g.flatRing(r - 0.05f, r + 0.01f, 40, neon(rgb, 0, 0), neon(rgb, Math.round(255 * a), 80));
			g.flatRing(r - 0.01f, r + 0.05f, 40, neon(rgb, Math.round(255 * a), 80), neon(rgb, 0, 0));
			g.pop();
		}
		float ra = Math.max(0f, 1f - u * 1.2f);
		float gr = 0.3f + 1.4f * Gfx.smooth(u * 1.3f);
		g.push();
		g.translate(0f, 0.04f, 0f);
		g.flatRing(gr - 0.08f, gr + 0.02f, 40, neon(rgb, 0, 0), neon(rgb, Math.round(230 * ra), 60));
		g.flatRing(gr - 0.02f, gr + 0.08f, 40, neon(rgb, Math.round(230 * ra), 60), neon(rgb, 0, 0));
		g.pop();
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
