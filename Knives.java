package com.blackholedeath;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Inflater;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Ножи из CS2: 3D-сетки с цветами из текстур (файл knife_pack.bin) и иконки. Рисуются нашим рендером в руке вместо меча.
 */
final class Knives {
	static final class Entry {
		final String id, name;
		final byte[] meshZ, iconZ;
		int[] icon;

		Entry(String id, String name, byte[] meshZ, byte[] iconZ) {
			this.id = id;
			this.name = name;
			this.meshZ = meshZ;
			this.iconZ = iconZ;
		}

		int[] icon() {
			if (icon == null) {
				try {
					byte[] raw = inflate(iconZ);
					icon = new int[32 * 32];
					for (int i = 0; i < icon.length; i++) {
						icon[i] = ((raw[i * 4] & 255) << 24) | ((raw[i * 4 + 1] & 255) << 16) | ((raw[i * 4 + 2] & 255) << 8) | (raw[i * 4 + 3] & 255);
					}
				} catch (Throwable t) {
					icon = new int[32 * 32];
				}
			}
			return icon;
		}
	}

	private static final class Mesh {
		float[] pos;
		int[] col;
		short[] idx;
		int tris;
		float len;
	}

	private static List<Entry> list;
	private static boolean failed;
	private static final java.util.Map<String, Mesh> MESHES = new java.util.HashMap<>();
	private static long inspectStart = Long.MIN_VALUE / 2;
	private static final long INSPECT_MS = 2400L;

	private Knives() { }

	static synchronized List<Entry> all() {
		if (list != null || failed) {
			return list == null ? new ArrayList<>() : list;
		}
		list = new ArrayList<>();
		try (InputStream in = Knives.class.getResourceAsStream("/assets/blackholedeath/knives/knife_pack.bin")) {
			if (in == null) {
				failed = true;
				return list;
			}
			DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(in, 1 << 16));
			byte[] magic = new byte[4];
			d.readFully(magic);
			int n = d.readInt();
			for (int i = 0; i < n; i++) {
				String id = readStr(d), name = readStr(d);
				byte[] m = new byte[d.readInt()];
				d.readFully(m);
				byte[] ic = new byte[d.readInt()];
				d.readFully(ic);
				list.add(new Entry(id, name, m, ic));
			}
		} catch (Throwable t) {
			failed = true;
		}
		return list;
	}

	private static String readStr(DataInputStream d) throws java.io.IOException {
		byte[] b = new byte[d.readUnsignedShort()];
		d.readFully(b);
		return new String(b, java.nio.charset.StandardCharsets.UTF_8);
	}

	private static byte[] inflate(byte[] z) throws Exception {
		Inflater inf = new Inflater();
		inf.setInput(z);
		ByteArrayOutputStream out = new ByteArrayOutputStream(z.length * 4);
		byte[] buf = new byte[1 << 16];
		while (!inf.finished()) {
			int k = inf.inflate(buf);
			if (k == 0 && (inf.needsInput() || inf.needsDictionary())) {
				break;
			}
			out.write(buf, 0, k);
		}
		inf.end();
		return out.toByteArray();
	}

	static Entry find(String id) {
		for (Entry e : all()) {
			if (e.id.equals(id)) {
				return e;
			}
		}
		List<Entry> l = all();
		return l.isEmpty() ? null : l.get(0);
	}

	/** Запуск анимации осмотра ножа (клавиша Z). */
	static void inspect() {
		inspectStart = System.nanoTime() / 1_000_000L;
	}

	private static Mesh mesh(String id) {
		Entry e = find(id);
		if (e == null) {
			return null;
		}
		if (MESHES.containsKey(e.id)) {
			return MESHES.get(e.id);
		}
		try {
			java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(inflate(e.meshZ));
			Mesh m = new Mesh();
			int nv = b.getInt();
			m.tris = b.getInt();
			m.len = b.getFloat();
			m.pos = new float[nv * 3];
			for (int i = 0; i < m.pos.length; i++) {
				m.pos[i] = b.getFloat();
			}
			m.col = new int[nv];
			for (int i = 0; i < nv; i++) {
				m.col[i] = b.getInt();
			}
			m.idx = new short[m.tris * 3];
			for (int i = 0; i < m.idx.length; i++) {
				m.idx[i] = b.getShort();
			}
			MESHES.put(e.id, m);
			return m;
		} catch (Throwable t) {
			MESHES.put(e.id, null);
			return null;
		}
	}

	private static net.minecraft.world.item.Item[] swordItems;

	/** Номер вида меча в руке (по Settings.SWORD_IDS) или -1. */
	private static int heldSword(Minecraft mc) {
		var s = mc.player.getMainHandItem();
		if (s == null) {
			return -1;
		}
		if (swordItems == null) {
			swordItems = new net.minecraft.world.item.Item[] {Items.WOODEN_SWORD, Items.STONE_SWORD, Items.COPPER_SWORD,
					Items.IRON_SWORD, Items.GOLDEN_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD};
		}
		for (int i = 0; i < swordItems.length; i++) {
			if (s.is(swordItems[i])) {
				return i;
			}
		}
		return -1;
	}

	private static java.lang.reflect.Method attackAnimM;
	private static boolean attackAnimTried;

	private static float attackAnim(Minecraft mc, float a) {
		try {
			if (!attackAnimTried) {
				attackAnimTried = true;
				attackAnimM = mc.player.getClass().getMethod("getAttackAnim", float.class);
			}
			if (attackAnimM != null) {
				return (Float) attackAnimM.invoke(mc.player, a);
			}
		} catch (Throwable ignored) {
			attackAnimM = null;
		}
		return 0f;
	}

	private static float lerpAngle(float a, float b, float t) {
		float d = b - a;
		d -= 360f * (float) Math.floor((d + 180f) / 360f);
		return a + d * t;
	}

	static void render(Gfx g, long now, Vec3 cam, Minecraft mc) {
		if (!Settings.knifeOn || mc.player == null || !Tracker.PLAYER.init) {
			return;
		}
		int sword = heldSword(mc);
		if (sword < 0 || Settings.knifeMap[sword].isEmpty()) {
			return;
		}
		Mesh m = mesh(Settings.knifeMap[sword]);
		if (m == null) {
			return;
		}
		// анимация осмотра: 0..1, пока идёт
		float it = (now - inspectStart) / (float) INSPECT_MS;
		boolean insp = it >= 0f && it < 1f;
		float ie = insp ? (float) Math.sin(Math.PI * Math.min(1f, it * 1.15f)) : 0f;
		float roll = insp ? (float) (Math.PI * 2.0 * 1.5 * Gfx.smooth(it)) : 0f;
		float a = Tracker.alpha(now);
		float swing = 0f;
		swing = attackAnim(mc, a);
		float sw = (float) Math.sin(Math.min(1f, swing) * Math.PI);
		float s = Settings.knifeSize;
		Tracker.Snap p = Tracker.PLAYER;
		boolean first = mc.player.getEyePosition().distanceToSqr(cam) < 1.0;
		float oldAmbient = g.ambient;
		g.ambient = 1f;
		g.push();
		if (first) {
			float yaw = lerpAngle(p.pyaw, p.cyaw, a), pitch = p.ppitch + (p.cpitch - p.ppitch) * a;
			g.world(cam.x, cam.y, cam.z);
			g.rotY(-(float) Math.toRadians(yaw));
			g.rotX((float) Math.toRadians(pitch));
			float bob = Gfx.fsin(now * 0.0016f) * 0.006f;
			g.translate(-0.30f + 0.06f * sw + 0.12f * ie, -0.24f + bob - 0.05f * sw + 0.10f * ie, 0.62f + 0.10f * sw - 0.04f * ie);
			g.rotY(0.30f - 0.5f * sw - 0.5f * ie);
			g.rotX(-0.20f - 1.05f * sw - 0.35f * ie);
			g.rotZ(-0.10f);
			if (Settings.knifeHands) {
				arm(g);
			}
			g.rotZ(roll);
			s *= 1.7f;
		} else {
			double px = p.x(a), py = p.y(a), pz = p.z(a);
			g.world(px, py, pz);
			g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
			boolean sneak = mc.player.isShiftKeyDown();
			g.translate(-0.36f, sneak ? 0.95f : 1.08f, 0.34f);
			g.rotX(-0.15f - 1.1f * sw - 0.5f * ie);
			g.rotY(0.1f);
			g.rotZ(roll);
			s *= 1.3f;
		}
		g.scale(s, s, s);
		g.meshTris(m.pos, m.col, m.idx, m.tris);
		g.pop();
		g.ambient = oldAmbient;
	}

	/** Простая рука (кулак + рукав), которая держит нож; рисуется только от первого лица. */
	private static void arm(Gfx g) {
		int skin = 0xFFC8946C, sleeve = 0xFF2E8F8F;
		g.push();
		g.translate(0f, -0.005f, -0.015f);
		g.box(0.085f, 0.085f, 0.10f, skin, true);
		g.pop();
		g.push();
		g.translate(0f, -0.02f, -0.30f);
		g.rotX(0.10f);
		g.box(0.11f, 0.11f, 0.42f, sleeve, true);
		g.pop();
	}
}
