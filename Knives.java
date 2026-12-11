package com.blackholedeath;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Ножи из CS2: настоящие модели с костями и анимациями (простой, осмотр, удар, появление),
 * цвета берутся из текстур. Рисуются нашим рендером в руке вместо меча.
 */
final class Knives {
	// ------------------------------------------------------------------ данные

	private static final class Bone {
		String name;
		int parent;
		float px, py, pz, rx, ry, rz;
		Mesh mesh;
		int[] kids = new int[0];
	}

	private static final class Mesh {
		int bone, ci;
		float[] pos, nor;
		short[] idx;
		int tris;
	}

	private static final class Track {
		float[] rot, pos, scale;
	}

	private static final class Anim {
		String name;
		float len;
		boolean loop;
		int nf;
		Track[] tracks;
	}

	private static final class Model {
		String id;
		byte[] z;
		boolean ready;
		Bone[] bones;
		Mesh[] meshes;
		Anim[] anims;
		float[] align = new float[9], cen = new float[3], delta = new float[3];
		int root = -1, camera = -1, rh = -1, rhp = -1, lh = -1, lhp = -1;
		int[] roots = new int[0];
	}

	static final class Entry {
		final String id, name;
		final int model;
		final int index;
		final byte[] colZ;
		int[][] colors;

		Entry(String id, String name, int model, int index, byte[] colZ) {
			this.id = id;
			this.name = name;
			this.model = model;
			this.index = index;
			this.colZ = colZ;
		}
	}

	private static List<Entry> list;
	private static Model[] models;
	private static boolean failed;

	private Knives() { }

	static synchronized List<Entry> all() {
		if (list != null || failed) {
			return list == null ? new ArrayList<>() : list;
		}
		list = new ArrayList<>();
		try (InputStream in = Knives.class.getResourceAsStream("/assets/blackholedeath/knives/knife_rig.bin")) {
			if (in == null) {
				failed = true;
				return list;
			}
			DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(in, 1 << 16));
			byte[] magic = new byte[4];
			d.readFully(magic);
			int nm = d.readUnsignedShort();
			models = new Model[nm];
			for (int i = 0; i < nm; i++) {
				Model m = new Model();
				m.id = readStr(d);
				m.z = new byte[d.readInt()];
				d.readFully(m.z);
				models[i] = m;
			}
			int ns = d.readUnsignedShort();
			for (int i = 0; i < ns; i++) {
				String id = readStr(d), name = readStr(d);
				int model = d.readUnsignedShort();
				byte[] z = new byte[d.readInt()];
				d.readFully(z);
				list.add(new Entry(id, name, model, i, z));
			}
		} catch (Throwable t) {
			failed = true;
		}
		return list;
	}

	private static String readStr(DataInputStream d) throws java.io.IOException {
		byte[] b = new byte[d.readUnsignedShort()];
		d.readFully(b);
		return new String(b, StandardCharsets.UTF_8);
	}

	private static String readStr(ByteBuffer b) {
		byte[] s = new byte[b.getShort() & 0xFFFF];
		b.get(s);
		return new String(s, StandardCharsets.UTF_8);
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
		List<Entry> l = all();
		for (Entry e : l) {
			if (e.id.equals(id)) {
				return e;
			}
		}
		return null;
	}

	/** Номер для ключей-«битов» модели предмета: 0 = нет ножа, иначе позиция в списке + 1. */
	static int code(String id) {
		if (id == null || id.isEmpty()) {
			return 0;
		}
		Entry e = find(id);
		return e == null ? 0 : e.index + 1;
	}

	private static void decode(Model m) throws Exception {
		ByteBuffer b = ByteBuffer.wrap(inflate(m.z));
		int nb = b.getShort() & 0xFFFF;
		m.bones = new Bone[nb];
		for (int i = 0; i < nb; i++) {
			Bone bo = new Bone();
			bo.name = readStr(b);
			bo.parent = b.getShort();
			bo.px = b.getFloat();
			bo.py = b.getFloat();
			bo.pz = b.getFloat();
			bo.rx = b.getFloat();
			bo.ry = b.getFloat();
			bo.rz = b.getFloat();
			m.bones[i] = bo;
			switch (bo.name) {
				case "camera" -> m.camera = i;
				case "righthand" -> m.rh = i;
				case "righthand_pos" -> m.rhp = i;
				case "lefthand" -> m.lh = i;
				case "lefthand_pos" -> m.lhp = i;
				default -> { }
			}
		}
		for (int i = 0; i < 9; i++) {
			m.align[i] = b.getFloat();
		}
		for (int i = 0; i < 3; i++) {
			m.cen[i] = b.getFloat();
		}
		b.getFloat();
		for (int i = 0; i < 3; i++) {
			m.delta[i] = b.getFloat();
		}
		int nmesh = b.getShort() & 0xFFFF;
		m.meshes = new Mesh[nmesh];
		for (int i = 0; i < nmesh; i++) {
			Mesh me = new Mesh();
			me.ci = i;
			me.bone = b.getShort() & 0xFFFF;
			int nv = b.getInt();
			me.tris = b.getInt();
			me.pos = new float[nv * 3];
			for (int k = 0; k < me.pos.length; k++) {
				me.pos[k] = b.getFloat();
			}
			me.nor = new float[nv * 3];
			for (int k = 0; k < me.nor.length; k++) {
				me.nor[k] = b.get() / 127f;
			}
			me.idx = new short[me.tris * 3];
			for (int k = 0; k < me.idx.length; k++) {
				me.idx[k] = b.getShort();
			}
			m.meshes[i] = me;
			m.bones[me.bone].mesh = me;
		}
		int na = b.getShort() & 0xFFFF;
		m.anims = new Anim[na];
		for (int i = 0; i < na; i++) {
			Anim a = new Anim();
			a.name = readStr(b);
			a.len = b.getFloat();
			a.loop = b.get() != 0;
			a.nf = b.getInt();
			int nt = b.getShort() & 0xFFFF;
			a.tracks = new Track[nb];
			for (int k = 0; k < nt; k++) {
				int bi = b.getShort() & 0xFFFF;
				int mask = b.get() & 255;
				Track t = new Track();
				if ((mask & 1) != 0) {
					t.rot = readF(b, a.nf * 3);
				}
				if ((mask & 2) != 0) {
					t.pos = readF(b, a.nf * 3);
				}
				if ((mask & 4) != 0) {
					t.scale = readF(b, a.nf * 3);
				}
				a.tracks[bi] = t;
			}
			m.anims[i] = a;
		}
		// дети и корни
		List<List<Integer>> kids = new ArrayList<>();
		for (int i = 0; i < nb; i++) {
			kids.add(new ArrayList<>());
		}
		List<Integer> roots = new ArrayList<>();
		for (int i = 0; i < nb; i++) {
			int p = m.bones[i].parent;
			if (p >= 0) {
				kids.get(p).add(i);
			} else {
				roots.add(i);
			}
		}
		for (int i = 0; i < nb; i++) {
			m.bones[i].kids = kids.get(i).stream().mapToInt(Integer::intValue).toArray();
		}
		m.roots = roots.stream().mapToInt(Integer::intValue).toArray();
		m.ready = true;
	}

	private static float[] readF(ByteBuffer b, int n) {
		float[] f = new float[n];
		for (int i = 0; i < n; i++) {
			f[i] = b.getFloat();
		}
		return f;
	}

	private static Model model(Entry e) {
		all();
		if (models == null) {
			return null;
		}
		Model m = models[e.model];
		if (!m.ready) {
			try {
				decode(m);
			} catch (Throwable t) {
				m.ready = false;
				return null;
			}
		}
		return m;
	}

	private static int[][] colors(Entry e, Model m) {
		if (e.colors == null) {
			try {
				ByteBuffer b = ByteBuffer.wrap(inflate(e.colZ));
				int[][] c = new int[m.meshes.length][];
				for (int i = 0; i < c.length; i++) {
					int nv = m.meshes[i].pos.length / 3;
					c[i] = new int[nv];
					for (int k = 0; k < nv; k++) {
						c[i][k] = b.getInt();
					}
				}
				e.colors = c;
			} catch (Throwable t) {
				return null;
			}
		}
		return e.colors;
	}

	// ------------------------------------------------------------------ анимация

	private static String curId;
	private static String curAnim = "static_idle";
	private static long animStart;
	private static boolean pendingInspect;
	private static int inspectN, meleeN;
	private static float lastSwing;

	/** Запуск анимации осмотра ножа (клавиша Z). */
	static void inspect() {
		pendingInspect = true;
	}

	private static Anim anim(Model m, String name) {
		for (Anim a : m.anims) {
			if (a.name.equals(name)) {
				return a;
			}
		}
		return null;
	}

	private static void play(Model m, String name, long now) {
		if (anim(m, name) == null) {
			return;
		}
		curAnim = name;
		animStart = now;
	}

	private static void sample(float[] arr, int nf, boolean loop, float t, float len, float[] out) {
		float f = Math.max(0f, t) * 30f;
		int i0 = (int) Math.floor(f);
		float fr = f - i0;
		if (i0 >= nf - 1) {
			i0 = nf - 1;
			fr = 0f;
		}
		int i1 = Math.min(nf - 1, i0 + 1);
		for (int k = 0; k < 3; k++) {
			out[k] = arr[i0 * 3 + k] + (arr[i1 * 3 + k] - arr[i0 * 3 + k]) * fr;
		}
	}

	private static final float[] TR = new float[3], TP = new float[3], TS = new float[3];

	private static void drawBone(Gfx g, Model m, int[][] cols, int bi, Anim an, float t, boolean arms) {
		Bone b = m.bones[bi];
		g.push();
		float rx = b.rx, ry = b.ry, rz = b.rz, ax = 0f, ay = 0f, az = 0f, sx = 1f, sy = 1f, sz = 1f;
		if (an != null && an.tracks[bi] != null) {
			Track tr = an.tracks[bi];
			if (tr.rot != null) {
				sample(tr.rot, an.nf, an.loop, t, an.len, TR);
				rx += TR[0];
				ry += TR[1];
				rz += TR[2];
			}
			if (tr.pos != null) {
				sample(tr.pos, an.nf, an.loop, t, an.len, TP);
				ax = TP[0];
				ay = TP[1];
				az = TP[2];
			}
			if (tr.scale != null) {
				sample(tr.scale, an.nf, an.loop, t, an.len, TS);
				sx = TS[0];
				sy = TS[1];
				sz = TS[2];
			}
		}
		g.translate(b.px + ax, b.py + ay, b.pz + az);
		// как в формате Bedrock: углы вокруг X и Y инвертируются
		g.rotZ((float) Math.toRadians(rz));
		g.rotY((float) Math.toRadians(-ry));
		g.rotX((float) Math.toRadians(-rx));
		if (sx != 1f || sy != 1f || sz != 1f) {
			g.scale(sx, sy, sz);
		}
		g.translate(-b.px, -b.py, -b.pz);
		if (b.mesh != null) {
			Mesh me = b.mesh;
			g.meshShaded(me.pos, me.nor, cols[me.ci], me.idx, me.tris, 0.58f, 0.5f);
		}
		if (arms && (bi == m.rh || bi == m.lh)) {
			arm(g, m, bi == m.rh ? m.rhp : m.lhp, b);
		}
		for (int k : b.kids) {
			drawBone(g, m, cols, k, an, t, arms);
		}
		g.pop();
	}

	private static final int[][] FACES = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
	private static final float[] FSH = {0.78f, 0.95f, 0.86f, 1.0f, 0.70f, 0.82f};

	private static int shade(int c, float k) {
		int r = Math.min(255, (int) (((c >> 16) & 255) * k)), gr = Math.min(255, (int) (((c >> 8) & 255) * k)), bl = Math.min(255, (int) ((c & 255) * k));
		return 0xFF000000 | (r << 16) | (gr << 8) | bl;
	}

	/** Рука как у Стива: отрезок 4x4 пикселя от плеча (кость руки) к месту хвата. */
	private static void arm(Gfx g, Model m, int posBone, Bone hand) {
		if (posBone < 0) {
			return;
		}
		Bone h = m.bones[posBone];
		float ux = h.px - hand.px, uy = h.py - hand.py, uz = h.pz - hand.pz;
		float len = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (len < 1e-3f) {
			return;
		}
		ux /= len;
		uy /= len;
		uz /= len;
		// любой перпендикуляр
		float vx = uy * 1f - uz * 0f, vy = uz * 0f - ux * 1f, vz = 0f;   // u x (0,0,1)
		float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (vl < 1e-3f) {
			vx = 0f;
			vy = uz;
			vz = -uy;
			vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
		}
		vx /= vl;
		vy /= vl;
		vz /= vl;
		float wx = uy * vz - uz * vy, wy = uz * vx - ux * vz, wz = ux * vy - uy * vx;
		int sleeve = 0xFF00A8A8, skin = 0xFFC48A66;
		float[][] cs = new float[8][];
		for (int seg = 0; seg < 2; seg++) {
			float t0 = seg == 0 ? 0f : 0.34f, t1 = seg == 0 ? 0.34f : 1f;
			int col = seg == 0 ? sleeve : skin;
			int n = 0;
			for (int ti = 0; ti < 2; ti++) {
				float t = ti == 0 ? t0 : t1;
				for (int sv = -1; sv <= 1; sv += 2) {
					for (int sw = -1; sw <= 1; sw += 2) {
						cs[n++] = new float[] {
								hand.px + ux * len * t + vx * 2f * sv + wx * 2f * sw,
								hand.py + uy * len * t + vy * 2f * sv + wy * 2f * sw,
								hand.pz + uz * len * t + vz * 2f * sv + wz * 2f * sw};
					}
				}
			}
			for (int f = 0; f < 6; f++) {
				int c = shade(col, FSH[f]);
				g.quad(cs[FACES[f][0]], cs[FACES[f][1]], cs[FACES[f][2]], cs[FACES[f][3]], c, c, c, c);
			}
		}
	}

	// ------------------------------------------------------------------ рисование в мире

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
			curId = null;
			return;
		}
		int sword = heldSword(mc);
		if (sword < 0 || Settings.knifeMap[sword].isEmpty()) {
			curId = null;
			return;
		}
		Entry e = find(Settings.knifeMap[sword]);
		if (e == null) {
			curId = null;
			return;
		}
		Model m = model(e);
		if (m == null) {
			return;
		}
		int[][] cols = colors(e, m);
		if (cols == null) {
			return;
		}
		float a = Tracker.alpha(now);
		float swing = attackAnim(mc, a);

		// события анимации
		if (!e.id.equals(curId)) {
			curId = e.id;
			curAnim = "static_idle";
			play(m, "draw", now);
			lastSwing = 0f;
		}
		if (pendingInspect) {
			pendingInspect = false;
			String[] ins = {"inspect", "inspect_1", "inspect_2"};
			for (int tries = 0; tries < 3; tries++) {
				String nm = ins[inspectN++ % 3];
				if (anim(m, nm) != null) {
					play(m, nm, now);
					break;
				}
			}
		}
		if (swing > 0.001f && lastSwing <= 0.001f) {
			String nm = "melee_" + (1 + meleeN++ % 3);
			play(m, nm, now);
		}
		lastSwing = swing;
		Anim an = anim(m, curAnim);
		float t = (now - animStart) / 1000f;
		if (an != null && !an.loop && t >= an.len && !curAnim.equals("static_idle")) {
			curAnim = "static_idle";
			animStart = now;
			an = anim(m, curAnim);
			t = 0f;
		}
		if (an != null && an.loop && an.len > 0f) {
			t = t % an.len;
		}
		if (an != null && an.name.equals("static_idle") && an.len > 0f) {
			t = ((now - animStart) / 1000f) % an.len;
		}

		Tracker.Snap p = Tracker.PLAYER;
		boolean first = mc.player.getEyePosition().distanceToSqr(cam) < 1.0;
		float size = Settings.knifeSize;
		float oldAmbient = g.ambient;
		g.ambient = 1f;
		g.push();
		if (first) {
			float yaw = lerpAngle(p.pyaw, p.cyaw, a), pitch = p.ppitch + (p.cpitch - p.ppitch) * a;
			g.world(cam.x, cam.y, cam.z);
			g.rotY(-(float) Math.toRadians(yaw));
			g.rotX((float) Math.toRadians(pitch));
			g.translate(0f, 0.05f, 0.1f);
			float k = size * 0.9f / 16f;
			g.scale(k, k, -k);
			if (m.camera >= 0) {
				Bone c = m.bones[m.camera];
				g.translate(-c.px, -c.py, -c.pz);
			}
			g.translate(-m.delta[0], -m.delta[1], -m.delta[2]);
			for (int r : m.roots) {
				drawBone(g, m, cols, r, an, t, Settings.knifeHands);
			}
		} else {
			double px = p.x(a), py = p.y(a), pz = p.z(a);
			g.world(px, py, pz);
			g.rotY(-(float) Math.toRadians(Tracker.bodyYaw));
			boolean sneak = mc.player.isShiftKeyDown();
			float sw = (float) Math.sin(Math.min(1f, swing) * Math.PI);
			g.translate(-0.36f, sneak ? 0.95f : 1.08f, 0.34f);
			g.rotX(-0.15f - 1.1f * sw);
			g.rotY(0.1f);
			float k = size * 0.034f;
			g.scale(k, k, k);
			g.mulAlign(m.align, m.cen);
			for (int r : m.roots) {
				drawBone(g, m, cols, r, null, 0f, false);
			}
		}
		g.pop();
		g.ambient = oldAmbient;
	}

	// ------------------------------------------------------------------ картинки в меню

	private static Object pipeline;
	private static java.lang.reflect.Method blit;
	private static boolean blitTried;
	private static final Map<String, Identifier> IDS = new HashMap<>();

	/** Рисует картинку ножа (настоящая текстура, сглаженная) квадратом size x size. */
	static void icon(GuiGraphicsExtractor g, String id, int x, int y, int size) {
		try {
			if (!blitTried) {
				blitTried = true;
				for (String cn : new String[] {"net.minecraft.client.renderer.RenderPipelines", "com.mojang.blaze3d.pipeline.RenderPipelines"}) {
					try {
						pipeline = Class.forName(cn).getField("GUI_TEXTURED").get(null);
						break;
					} catch (Throwable ignored) {
						// пробуем следующий
					}
				}
				if (pipeline != null) {
					for (java.lang.reflect.Method me : g.getClass().getMethods()) {
						if (me.getName().equals("blit") && me.getParameterCount() == 12 && me.getParameterTypes()[0].isInstance(pipeline)) {
							blit = me;
							break;
						}
					}
				}
			}
			if (blit == null) {
				return;
			}
			Identifier tex = IDS.computeIfAbsent(id, k -> Identifier.fromNamespaceAndPath("blackholedeath", "textures/gui/knife/" + k + ".png"));
			double[] v = {x, y, 0, 0, size, size, 256, 256, 256, 256};
			Class<?>[] pt = blit.getParameterTypes();
			Object[] args = new Object[12];
			args[0] = pipeline;
			args[1] = tex;
			for (int i = 2; i < 12; i++) {
				double d = v[i - 2];
				args[i] = pt[i] == float.class ? (Object) (float) d : pt[i] == double.class ? (Object) d : (Object) (int) d;
			}
			blit.invoke(g, args);
		} catch (Throwable t) {
			blit = null;
		}
	}
}
