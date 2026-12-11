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
		int root = -1, camera = -1, rh = -1, rhp = -1, lh = -1, lhp = -1, kar = -1, gripBone = -2;
		float[] grip, idleGrip, handLocal;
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
		if (m.rh >= 0) {
			m.kar = m.bones[m.rh].parent;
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
			b.get();
			a.loop = a.name.equals("static_idle");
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
		sndList = sounds().get(m.id + " " + name);
		sndIdx = 0;
	}

	// ------------------------------------------------------------------ звуки

	private static Map<String, List<Object[]>> sndMap;
	private static List<Object[]> sndList;
	private static int sndIdx;
	private static final Map<String, net.minecraft.sounds.SoundEvent> SND_EV = new HashMap<>();

	/** Звуки по анимациям: строки «модель анимация время имя» из knife_sounds.txt. */
	private static Map<String, List<Object[]>> sounds() {
		if (sndMap != null) {
			return sndMap;
		}
		sndMap = new HashMap<>();
		try (InputStream in = Knives.class.getResourceAsStream("/assets/blackholedeath/knives/knife_sounds.txt")) {
			if (in != null) {
				for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\r?\\n")) {
					String[] p = line.trim().split(" ");
					if (p.length == 4) {
						sndMap.computeIfAbsent(p[0] + " " + p[1], k -> new ArrayList<>()).add(new Object[] {Float.parseFloat(p[2]), p[3]});
					}
				}
			}
		} catch (Exception ignored) {
			// без звуков нож всё равно работает
		}
		return sndMap;
	}

	private static void fireSounds(Minecraft mc, float t) {
		List<Object[]> l = sndList;
		if (l == null) {
			return;
		}
		while (sndIdx < l.size() && (Float) l.get(sndIdx)[0] <= t) {
			String name = (String) l.get(sndIdx++)[1];
			if (mc.level != null && mc.player != null) {
				net.minecraft.sounds.SoundEvent ev = SND_EV.computeIfAbsent(name, n -> net.minecraft.sounds.SoundEvent
						.createVariableRangeEvent(Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, "knife_" + n)));
				Sounds.play(mc.level, ev, mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), 0.9f, 1.0f, false);
			}
		}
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

	/** Применяет к g преобразование кости bi (позиция, поворот, масштаб) в момент t анимации an. */
	private static void boneTransform(Gfx g, Bone b, int bi, Anim an, float t) {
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
	}

	/**
	 * Где точка хвата в спокойном положении (static_idle, t=0) в системе модели: нож крепится так, чтобы
	 * эта точка всегда лежала в кулаке, а рука стояла на месте.
	 */
	private static float[] idleGrip(Gfx g, Model m) {
		if (m.idleGrip != null) {
			return m.idleGrip;
		}
		int gb = gripBoneOf(m);
		float[] gp = new float[3];
		gripPoint(m, gp);
		java.util.ArrayDeque<Integer> chain = new java.util.ArrayDeque<>();
		for (int i = gb; i >= 0; i = m.bones[i].parent) {
			chain.addFirst(i);
			if (chain.size() > 64) {
				break;
			}
		}
		Anim idle = anim(m, "static_idle");
		g.push();
		g.m.identity();
		for (int bi : chain) {
			boneTransform(g, m.bones[bi], bi, idle, 0f);
		}
		TV.set(gp[0], gp[1], gp[2]);
		g.m.transformPosition(TV);
		g.pop();
		m.idleGrip = new float[] {TV.x, TV.y, TV.z};
		return m.idleGrip;
	}

	private static final float[] HW = new float[3];

	/** Цепочка костей от корня до кости bi. */
	private static java.util.ArrayDeque<Integer> chainTo(Model m, int bi) {
		java.util.ArrayDeque<Integer> chain = new java.util.ArrayDeque<>();
		for (int i = bi; i >= 0; i = m.bones[i].parent) {
			chain.addFirst(i);
			if (chain.size() > 64) {
				break;
			}
		}
		return chain;
	}

	/**
	 * Мировая точка кулака. Кулак прикреплён к кости, которая несёт и руку, и нож (knife_and_right):
	 * он едет вместе с ней при «достать» и ударе, но не повторяет вращения самого ножа (осмотр).
	 */
	private static float[] handWorld(Gfx g, Model m, Anim an, float t) {
		int kb = m.kar >= 0 ? m.kar : gripBoneOf(m);
		if (m.handLocal == null) {
			float[] ig = idleGrip(g, m);
			Anim idle = anim(m, "static_idle");
			g.push();
			g.m.identity();
			for (int bi : chainTo(m, kb)) {
				boneTransform(g, m.bones[bi], bi, idle, 0f);
			}
			org.joml.Matrix4f inv = new org.joml.Matrix4f(g.m).invert();
			g.pop();
			TV.set(ig[0], ig[1], ig[2]);
			inv.transformPosition(TV);
			m.handLocal = new float[] {TV.x, TV.y, TV.z};
		}
		boolean still = an != null && an.name.startsWith("inspect");
		g.push();
		for (int bi : chainTo(m, kb)) {
			if (still) {
				boneTransform(g, m.bones[bi], bi, anim(m, "static_idle"), 0f);
			} else {
				boneTransform(g, m.bones[bi], bi, an, t);
			}
		}
		TV.set(m.handLocal[0], m.handLocal[1], m.handLocal[2]);
		g.m.transformPosition(TV);
		g.pop();
		HW[0] = TV.x;
		HW[1] = TV.y;
		HW[2] = TV.z;
		return HW;
	}

	private static void drawBone(Gfx g, Model m, int[][] cols, int bi, Anim an, float t, boolean arms) {
		Bone b = m.bones[bi];
		g.push();
		if (bi == m.kar && an != null && an.name.startsWith("inspect")) {
			// при осмотре держащая рука и нож не двигаются: вращается только сам нож
			boneTransform(g, b, bi, anim(m, "static_idle"), 0f);
		} else {
			boneTransform(g, b, bi, an, t);
		}
		if (b.mesh != null) {
			Mesh me = b.mesh;
			g.meshShaded(me.pos, me.nor, cols[me.ci], me.idx, me.tris, 0.58f, 0.5f);
		}
		for (int k : b.kids) {
			drawBone(g, m, cols, k, an, t, arms);
		}
		g.pop();
	}

	private static float rootScale = 0.05f;
	private static float sink = 1f;
	private static java.lang.reflect.Field hitF;
	private static java.lang.reflect.Method hitLoc;
	private static boolean hitTried;

	/** Во сколько раз надо приблизить вид к камере, чтобы нож не проходил сквозь блок впереди (1 = далеко). */
	private static float sinkTarget(Minecraft mc, Vec3 cam) {
		try {
			if (!hitTried) {
				hitTried = true;
				hitF = Minecraft.class.getField("hitResult");
			}
			if (hitF == null) {
				return 1f;
			}
			Object hr = hitF.get(mc);
			if (hr == null) {
				return 1f;
			}
			if (hitLoc == null) {
				hitLoc = hr.getClass().getMethod("getLocation");
			}
			Vec3 loc = (Vec3) hitLoc.invoke(hr);
			double d = Math.sqrt(loc.distanceToSqr(cam));
			return (float) Math.max(0.3, Math.min(1.0, (d - 0.12) / 0.95));
		} catch (Throwable t) {
			hitF = null;
			return 1f;
		}
	}
	private static final int[][] FACES = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
	private static final float[] FSH = {0.78f, 0.95f, 0.86f, 1.0f, 0.70f, 0.82f};

	private static int shade(int c, float k) {
		int r = Math.min(255, (int) (((c >> 16) & 255) * k)), gr = Math.min(255, (int) (((c >> 8) & 255) * k)), bl = Math.min(255, (int) ((c & 255) * k));
		return 0xFF000000 | (r << 16) | (gr << 8) | bl;
	}

	private static float rnd(int a, int b, int c) {
		int h = a * 73856093 ^ b * 19349663 ^ c * 83492791;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535f;
	}

	private static org.joml.Matrix4f rootM;
	private static final org.joml.Vector3f TV = new org.joml.Vector3f();

	private static final int[] SKIN = {0xFFBE8264, 0xFFAD7455, 0xFFC99274, 0xFF9C664A};
	private static final float[] GP = new float[3];

	private static void applyYaw(Gfx g) {
		if (KNIFE_YAW != 0f) {
			g.rotY((float) Math.toRadians(KNIFE_YAW));
		}
	}
	static final float FIST_X = Float.parseFloat(System.getProperty("bhd.fx", "-0.10")), FIST_Y = Float.parseFloat(System.getProperty("bhd.fy", "-0.14")), FIST_Z = Float.parseFloat(System.getProperty("bhd.fz", "0.50"));
	static final float KNIFE_YAW = Float.parseFloat(System.getProperty("bhd.yaw", "-18"));

	/**
	 * Точка хвата в системе модели: центр рукояти. Лезвие плоское и тонкое, рукоять толще,
	 * поэтому по профилю сечения вдоль длины ножа находим толстый конец и берём его середину.
	 */
	private static void gripPoint(Model m, float[] out) {
		if (m.grip != null) {
			System.arraycopy(m.grip, 0, out, 0, 3);
			return;
		}
		float[] p = m.align;
		final int nb = 24;
		float zmn = Float.MAX_VALUE, zmx = -Float.MAX_VALUE;
		for (Mesh me : m.meshes) {
			for (int i = 0; i + 2 < me.pos.length; i += 3) {
				float z = p[6] * me.pos[i] + p[7] * me.pos[i + 1] + p[8] * me.pos[i + 2];
				zmn = Math.min(zmn, z);
				zmx = Math.max(zmx, z);
			}
		}
		float[] x0 = new float[nb], x1 = new float[nb], y0 = new float[nb], y1 = new float[nb];
		java.util.Arrays.fill(x0, Float.MAX_VALUE);
		java.util.Arrays.fill(y0, Float.MAX_VALUE);
		java.util.Arrays.fill(x1, -Float.MAX_VALUE);
		java.util.Arrays.fill(y1, -Float.MAX_VALUE);
		float len = Math.max(1e-3f, zmx - zmn);
		for (Mesh me : m.meshes) {
			for (int i = 0; i + 2 < me.pos.length; i += 3) {
				float vx = me.pos[i], vy = me.pos[i + 1], vz = me.pos[i + 2];
				float z = p[6] * vx + p[7] * vy + p[8] * vz;
				int b = Math.min(nb - 1, (int) ((z - zmn) / len * nb));
				float x = p[0] * vx + p[1] * vy + p[2] * vz, y = p[3] * vx + p[4] * vy + p[5] * vz;
				x0[b] = Math.min(x0[b], x);
				x1[b] = Math.max(x1[b], x);
				y0[b] = Math.min(y0[b], y);
				y1[b] = Math.max(y1[b], y);
			}
		}
		float[] area = new float[nb];
		float mx = 0f;
		for (int b = 0; b < nb; b++) {
			if (x1[b] >= x0[b]) {
				area[b] = (x1[b] - x0[b] + 0.05f) * (y1[b] - y0[b] + 0.05f);
				mx = Math.max(mx, area[b]);
			}
		}
		float sz = 0f, sw = 0f, cx = 0f, cy = 0f;
		for (int b = 0; b < nb; b++) {
			if (area[b] >= mx * 0.55f) {
				sz += (b + 0.5f) * area[b];
				sw += area[b];
				cx += (x0[b] + x1[b]) * 0.5f * area[b];
				cy += (y0[b] + y1[b]) * 0.5f * area[b];
			}
		}
		float zc, xc, yc;
		if (sw <= 0f) {
			zc = zmn + len * 0.2f;
			xc = m.cen[0];
			yc = m.cen[1];
		} else {
			zc = zmn + len * (sz / sw) / nb;
			xc = cx / sw;
			yc = cy / sw;
		}
		float[] g = new float[3];
		// обратно из системы выравнивания в систему модели (P ортонормирована)
		for (int i = 0; i < 3; i++) {
			g[i] = p[i] * xc + p[3 + i] * yc + p[6 + i] * zc;
		}
		m.grip = g;
		System.arraycopy(g, 0, out, 0, 3);
	}

	/** Кость с мешем, ближайшая к точке хвата: рука привязывается к ней и двигается вместе с ножом. */
	private static int gripBoneOf(Model m) {
		if (m.gripBone != -2) {
			return m.gripBone;
		}
		float[] gp = new float[3];
		gripPoint(m, gp);
		float best = Float.MAX_VALUE;
		int bb = -1;
		for (Mesh me : m.meshes) {
			for (int i = 0; i + 2 < me.pos.length; i += 3) {
				float dx = me.pos[i] - gp[0], dy = me.pos[i + 1] - gp[1], dz = me.pos[i + 2] - gp[2];
				float d = dx * dx + dy * dy + dz * dz;
				if (d < best) {
					best = d;
					bb = me.bone;
				}
			}
		}
		m.gripBone = bb;
		return bb;
	}
	private static final int ARM_PX = 12;
	private static final float ARM_DX = Float.parseFloat(System.getProperty("bhd.dx", "0.30")), ARM_DY = Float.parseFloat(System.getProperty("bhd.dy", "0.80")), ARM_DZ = Float.parseFloat(System.getProperty("bhd.dz", "0.50"));
	private static final float FIST_PX = 1.5f;

	/**
	 * Правая рука: кулак на рукояти ножа (точка хвата берётся из выравнивания модели, она на 20% длины от рукояти),
	 * рука идёт от кулака к плечу снизу-справа. Длина 13 пикселей, толщина 4, как у Стива.
	 */
	private static void gripArm(Gfx g, Model m, float[] hand) {
		if (rootM == null) {
			return;
		}
		// кулак стоит на месте: фиксированная точка перед игроком
		float gx = hand[0], gy = hand[1], gz = hand[2];
		// направление руки: вниз, назад к игроку и немного вправо (в системе игрока: +Z вперёд, -X вправо)
		TV.set(0f, 0f, 0f);
		rootM.transformPosition(TV);
		float ex = TV.x, ey = TV.y, ez = TV.z;
		TV.set(-ARM_DX, -ARM_DY, -ARM_DZ);
		rootM.transformPosition(TV);
		float dx = TV.x - ex, dy = TV.y - ey, dz = TV.z - ez;
		float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dl < 1e-4f) {
			return;
		}
		dx /= dl;
		dy /= dl;
		dz /= dl;
		float cell = rootScale;
		float vx = dy, vy = -dx, vz = 0f;
		float vl = (float) Math.sqrt(vx * vx + vy * vy);
		if (vl < 1e-4f) {
			vx = 0f;
			vy = dz;
			vz = -dy;
			vl = (float) Math.sqrt(vy * vy + vz * vz);
		}
		vx /= vl;
		vy /= vl;
		vz /= vl;
		float wx = dy * vz - dz * vy, wy = dz * vx - dx * vz, wz = dx * vy - dy * vx;
		float step = cell / 4f;
		int segs = ARM_PX * 4, skinCells = SKIN_PX * 4;
		float ox = gx - dx * rootScale * FIST_PX, oy = gy - dy * rootScale * FIST_PX, oz = gz - dz * rootScale * FIST_PX;
		g.push();
		g.m.identity();
		float[][] q = new float[4][3];
		for (int s = 0; s < segs; s++) {
			boolean sleeveSeg = s >= skinCells;
			float t0 = s * step, t1 = t0 + step;
			for (int sd = 0; sd < 4; sd++) {
				for (int ci = 0; ci < 4; ci++) {
					float a0 = (-2f + ci) * step * 4f / 4f * 1f, a1 = a0 + step;
					a0 = (-2f + ci) * cell;
					a1 = a0 + cell;
					for (int k = 0; k < 4; k++) {
						float tt = (k == 0 || k == 3) ? t0 : t1;
						float aa = (k == 0 || k == 1) ? a0 : a1;
						float tv, tw;
						switch (sd) {
							case 0 -> { tv = aa; tw = 2f * cell; }
							case 1 -> { tv = 2f * cell; tw = -aa; }
							case 2 -> { tv = -aa; tw = -2f * cell; }
							default -> { tv = -2f * cell; tw = aa; }
						}
						q[k][0] = ox + dx * tt + vx * tv + wx * tw;
						q[k][1] = oy + dy * tt + vy * tv + wy * tw;
						q[k][2] = oz + dz * tt + vz * tv + wz * tw;
					}
					// пиксель текстуры = 1 клетка поперёк и 4 сегмента вдоль
					float r = rnd(s / 4, sd * 4 + ci, 5);
					int base = sleeveSeg ? 0xFF00AAAA : SKIN[r < 0.45f ? 0 : r < 0.72f ? 1 : r < 0.9f ? 2 : 3];
					float sh = sd == 0 ? 1.0f : sd == 1 ? 0.86f : sd == 2 ? 0.72f : 0.93f;
					int col = shade(base, sh);
					g.quad(q[0], q[1], q[2], q[3], col, col, col, col);
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			for (int j = 0; j < 4; j++) {
				float a0 = (-2f + i) * cell, b0 = (-2f + j) * cell;
				for (int k = 0; k < 4; k++) {
					float aa = (k == 0 || k == 3) ? a0 : a0 + cell, bb = (k < 2) ? b0 : b0 + cell;
					q[k][0] = ox + vx * aa + wx * bb;
					q[k][1] = oy + vy * aa + wy * bb;
					q[k][2] = oz + vz * aa + wz * bb;
				}
				int col = shade(0xFFC6916B, 0.7f + 0.15f * rnd(i, j, 3));
				g.quad(q[0], q[1], q[2], q[3], col, col, col, col);
			}
		}
		g.pop();
	}

	/**
	 * Рука как у Стива: ящик 4x4 пикселя модели, длинная ось Y кости руки (её длину задаёт анимация),
	 * пиксельная текстура (клетки 1/4 пикселя с лёгким шумом): кожа у кисти и рукав дальше.
	 * Рисуется в системе кости righthand_pos / lefthand_pos, поэтому следует за анимацией ножа.
	 */
	private static final int SKIN_PX = 8;
	private static final float ARM_Y0 = Float.parseFloat(System.getProperty("bhd.y0", "8"));
	private static final float ARM_Y1 = Float.parseFloat(System.getProperty("bhd.y1", "16"));
	private static final boolean ARM_FLIP = Boolean.getBoolean("bhd.flip");

	private static void arm(Gfx g, int side) {
		int n = Math.round((ARM_Y1 - ARM_Y0) * 4f);
		float cell = 0.25f;
		float[][] c = new float[4][3];
		for (int s = 0; s < n; s++) {
			float y0 = ARM_Y0 + s * cell, y1 = y0 + cell;
			// s растёт от дальнего конца к кисти (кисть у ARM_Y1, либо у ARM_Y0 при ARM_FLIP)
			int fromHand = ARM_FLIP ? s : n - 1 - s;
			boolean sleeve = fromHand >= SKIN_PX * 4;
			int base = sleeve ? 0xFF00AAAA : 0xFFC6916B;
			for (int sd = 0; sd < 4; sd++) {
				for (int ci = 0; ci < 4; ci++) {
					float a0 = -2f + ci, a1 = a0 + 1f;
					for (int k = 0; k < 4; k++) {
						float yy = (k == 0 || k == 3) ? y0 : y1;
						float aa = (k == 0 || k == 1) ? a0 : a1;
						float px, pz;
						switch (sd) {
							case 0 -> { px = aa; pz = 2f; }
							case 1 -> { px = 2f; pz = -aa; }
							case 2 -> { px = -aa; pz = -2f; }
							default -> { px = -2f; pz = aa; }
						}
						c[k][0] = px;
						c[k][1] = yy;
						c[k][2] = pz;
					}
					float sh = (sd == 0 ? 1.0f : sd == 1 ? 0.84f : sd == 2 ? 0.68f : 0.92f) * (0.92f + 0.16f * rnd(s, sd * 4 + ci, 7 + side));
					int col = shade(base, sh);
					g.quad(c[0], c[1], c[2], c[3], col, col, col, col);
				}
			}
		}
		// торцы
		for (int e = 0; e < 2; e++) {
			float yy = e == 0 ? ARM_Y0 : ARM_Y1;
			boolean handEnd = (e == 1) != ARM_FLIP;
			int base = handEnd ? 0xFFC6916B : 0xFF00AAAA;
			for (int i = 0; i < 4; i++) {
				for (int j = 0; j < 4; j++) {
					float a0 = -2f + i, b0 = -2f + j;
					for (int k = 0; k < 4; k++) {
						c[k][0] = (k == 0 || k == 3) ? a0 : a0 + 1f;
						c[k][1] = yy;
						c[k][2] = (k < 2) ? b0 : b0 + 1f;
					}
					int col = shade(base, 0.7f + 0.15f * rnd(i, j, 3 + e));
					g.quad(c[0], c[1], c[2], c[3], col, col, col, col);
				}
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

		fireSounds(mc, (now - animStart) / 1000f);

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
			// нож не должен лезть в стены: рядом с препятствием весь вид уменьшается к камере (на экране выглядит так же)
			float sinkT = sinkTarget(mc, cam);
			sink += (sinkT - sink) * 0.4f;
			g.scale(sink, sink, sink);
			if (rootM == null) {
				rootM = new org.joml.Matrix4f();
			}
			rootM.set(g.m);
			float k = size * 0.9f / 16f;
			rootScale = k * sink;
			float[] ig = idleGrip(g, m);
			g.translate(FIST_X, FIST_Y, FIST_Z);
			g.scale(k, k, -k);
			applyYaw(g);
			g.translate(-ig[0], -ig[1], -ig[2]);
			for (int r : m.roots) {
				drawBone(g, m, cols, r, an, t, false);
			}
			if (Settings.knifeHands) {
				float[] hw = handWorld(g, m, an, t);
				gripArm(g, m, hw);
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
