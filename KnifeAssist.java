package com.blackholedeath;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Помощники для ножей: звуки ударов, различие «удар» / «открыл дверь», режим от первого лица,
 * проверка стен вокруг руки. Всё, что может отличаться между версиями игры, вызывается через
 * рефлексию в try/catch: при любой ошибке нож просто работает по-старому.
 */
final class KnifeAssist {
	private KnifeAssist() { }

	// ------------------------------------------------------------------ чтение полей/методов

	private static Object options(Minecraft mc) {
		try {
			return Minecraft.class.getField("options").get(mc);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Object call(Object o, String name) {
		try {
			return o.getClass().getMethod(name).invoke(o);
		} catch (Throwable t) {
			return null;
		}
	}

	// ------------------------------------------------------------------ кнопки мыши

	private static Field useKeyF, atkKeyF;
	private static Method downM;
	private static boolean keysTried;
	private static boolean useWas, atkWas;
	private static boolean useDown, atkDown;
	private static long useEdge = -100000L, atkEdge = -100000L;

	/** Вызывать каждый кадр: запоминает, когда в последний раз нажали «использовать» и «атаковать». */
	static void pollKeys(Minecraft mc, long now) {
		try {
			Object o = options(mc);
			if (o == null) {
				return;
			}
			if (!keysTried) {
				keysTried = true;
				useKeyF = o.getClass().getField("keyUse");
				atkKeyF = o.getClass().getField("keyAttack");
				downM = useKeyF.getType().getMethod("isDown");
			}
			if (downM == null) {
				return;
			}
			boolean u = (Boolean) downM.invoke(useKeyF.get(o));
			boolean a = (Boolean) downM.invoke(atkKeyF.get(o));
			if (u && !useWas) {
				useEdge = now;
			}
			if (a && !atkWas) {
				atkEdge = now;
			}
			useWas = u;
			atkWas = a;
			useDown = u;
			atkDown = a;
		} catch (Throwable t) {
			downM = null;
		}
	}

	/** Кнопка «атаковать/ломать» сейчас зажата (и не зажата «использовать»). */
	static boolean attackHeld() {
		return downM != null && atkDown && !useDown;
	}

	/** Взмах руки вызван правой кнопкой (открыл сундук, дверь, поставил блок), а не ударом. */
	static boolean isUseSwing(long now) {
		if (downM == null) {
			return false;
		}
		if (useDown && !atkDown) {
			return true;
		}
		if (atkDown && !useDown) {
			return false;
		}
		boolean ur = now - useEdge < 500L, ar = now - atkEdge < 500L;
		return ur && (!ar || useEdge > atkEdge);
	}

	// ------------------------------------------------------------------ на что смотрим

	private static Field hitF;
	private static boolean hitTried;

	/** 0 = мимо, 1 = блок, 2 = существо; в out[0..2] точка попадания. Возвращает -1, если узнать не удалось. */
	static int target(Minecraft mc, double[] out) {
		try {
			if (!hitTried) {
				hitTried = true;
				hitF = Minecraft.class.getField("hitResult");
			}
			if (hitF == null) {
				return -1;
			}
			Object hr = hitF.get(mc);
			if (hr == null) {
				return 0;
			}
			Object type = call(hr, "getType");
			Object loc = call(hr, "getLocation");
			if (loc instanceof Vec3 v && out != null) {
				out[0] = v.x;
				out[1] = v.y;
				out[2] = v.z;
			}
			String n = type == null ? "" : ((Enum<?>) type).name();
			return n.equals("BLOCK") ? 1 : n.equals("ENTITY") ? 2 : 0;
		} catch (Throwable t) {
			hitF = null;
			return -1;
		}
	}

	// ------------------------------------------------------------------ звуки ударов

	private static SoundEvent evStab, evMob, evWall1, evWall2;
	private static long lastSfx = -100000L;
	private static int lastWall = -1;

	private static SoundEvent ev(String name) {
		return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, name));
	}

	private static void init() {
		if (evStab == null) {
			evStab = ev("knife_hit_stab");
			evMob = ev("knife_hit_mob");
			evWall1 = ev("knife_hit_wall_1");
			evWall2 = ev("knife_hit_wall_2");
		}
	}

	private static boolean canPlay(long now) {
		if (!Settings.knifeHitSounds || !Knives.shown()) {
			return false;
		}
		if (now - lastSfx < 90L) {
			return false;
		}
		lastSfx = now;
		return true;
	}

	/** Удар по существу: обычный звук, а в прыжке (критический удар) звук knife_stab. */
	static void onAttackEntity(Minecraft mc, Entity target) {
		try {
			long now = System.nanoTime() / 1_000_000L;
			if (mc.level == null || mc.player == null || !canPlay(now)) {
				return;
			}
			init();
			boolean crit = isCrit(mc, target);
			float pitch = 0.97f + 0.06f * (float) Math.random();
			Sounds.play(mc.level, crit ? evStab : evMob, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 1.0f,
					pitch, false);
		} catch (Throwable ignored) {
			// звук не важен
		}
	}

	/** Удар по стене (блок под прицелом): один из двух звуков случайно, два раза подряд один и тот же не играет. */
	static void onSwingAtWall(Minecraft mc, double[] hit) {
		try {
			long now = System.nanoTime() / 1_000_000L;
			if (mc.level == null || mc.player == null || !canPlay(now)) {
				return;
			}
			init();
			int k = Math.random() < 0.5 ? 0 : 1;
			if (k == lastWall && Math.random() < 0.7) {
				k = 1 - k;
			}
			lastWall = k;
			Sounds.play(mc.level, k == 0 ? evWall1 : evWall2, hit[0], hit[1], hit[2], 1.0f, 0.97f + 0.06f * (float) Math.random(), false);
		} catch (Throwable ignored) {
			// звук не важен
		}
	}

	private static Object callArg(Object o, String name, float arg) {
		try {
			return o.getClass().getMethod(name, float.class).invoke(o, arg);
		} catch (Throwable t) {
			return null;
		}
	}

	/** Критический удар как в игре: в воздухе, падая, не бегом, не в воде, не на лестнице, перезарядка почти готова. */
	private static boolean isCrit(Minecraft mc, Entity target) {
		if (!(target instanceof LivingEntity)) {
			return false;
		}
		Object p = mc.player;
		Object og = call(p, "onGround");
		if (!(og instanceof Boolean b) || b) {
			return false;
		}
		if (Boolean.TRUE.equals(call(p, "onClimbable")) || Boolean.TRUE.equals(call(p, "isInWater"))
				|| Boolean.TRUE.equals(call(p, "isPassenger")) || Boolean.TRUE.equals(call(p, "isSprinting"))) {
			return false;
		}
		try {
			Object fd = p.getClass().getField("fallDistance").get(p);
			if (fd instanceof Number n && n.doubleValue() <= 0.0) {
				return false;
			}
		} catch (Throwable ignored) {
			// не нашли поле: считаем, что падает
		}
		Object s = callArg(p, "getAttackStrengthScale", 0.5f);
		return !(s instanceof Number n) || n.floatValue() >= 0.9f;
	}

	// ------------------------------------------------------------------ вид и рука

	private static Method camTypeM, fpM;

	/** Камера от первого лица (а не по расстоянию до глаз: на большой скорости оно «прыгает» и рука мигала). */
	static boolean firstPerson(Minecraft mc, Vec3 cam) {
		try {
			Object o = options(mc);
			if (o != null) {
				if (camTypeM == null) {
					camTypeM = o.getClass().getMethod("getCameraType");
				}
				Object ct = camTypeM.invoke(o);
				if (fpM == null) {
					fpM = ct.getClass().getMethod("isFirstPerson");
				}
				return (Boolean) fpM.invoke(ct);
			}
		} catch (Throwable t) {
			camTypeM = null;
		}
		return mc.player.getEyePosition().distanceToSqr(cam) < 6.25;
	}

	/** Основная рука игрока левая (настройка «Основная рука»). */
	static boolean mainArmLeft(Minecraft mc) {
		try {
			Object arm = call(mc.player, "getMainArm");
			return arm instanceof Enum<?> e && e.name().equalsIgnoreCase("LEFT");
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ стены вокруг руки

	private static Constructor<?> clipCtor;
	private static Object blockCollider, fluidNone;
	private static Method clipM, resTypeM, resLocM;
	private static boolean clipTried;

	/** Точки вокруг руки и ножа: вправо, вверх, вперёд (в блоках). */
	private static final float[][] SAMPLES = {
		{0f, 0f, 1.0f}, {0.5f, -0.3f, 1.0f}, {-0.5f, -0.3f, 1.0f}, {0f, 0.35f, 1.0f}, {0.5f, 0.35f, 1.0f},
		{0.7f, -0.5f, 0.6f}, {-0.7f, -0.5f, 0.6f}, {0.9f, 0f, 0.5f}, {-0.9f, 0f, 0.5f},
		{0.8f, -0.6f, 0.3f}, {-0.8f, -0.6f, 0.3f},
	};

	private static void initClip(Minecraft mc) {
		clipTried = true;
		try {
			Class<?> cc = Class.forName("net.minecraft.world.level.ClipContext");
			for (Constructor<?> c : cc.getConstructors()) {
				Class<?>[] pt = c.getParameterTypes();
				if (pt.length == 5 && pt[0] == Vec3.class && pt[1] == Vec3.class) {
					clipCtor = c;
					for (Object k : pt[2].getEnumConstants()) {
						if (((Enum<?>) k).name().equals("COLLIDER")) {
							blockCollider = k;
						}
					}
					for (Object k : pt[3].getEnumConstants()) {
						if (((Enum<?>) k).name().equals("NONE")) {
							fluidNone = k;
						}
					}
					break;
				}
			}
			clipM = mc.level.getClass().getMethod("clip", cc);
			if (clipCtor == null || blockCollider == null || fluidNone == null) {
				clipCtor = null;
			}
		} catch (Throwable t) {
			clipCtor = null;
		}
	}

	/** Расстояние от from до первого блока на отрезке или -1, если путь свободен. */
	private static double ray(Minecraft mc, Vec3 from, Vec3 to) throws Exception {
		Class<?> p4 = clipCtor.getParameterTypes()[4];
		Object who = mc.player;
		if (!p4.isInstance(who)) {
			who = p4.getMethod("of", Entity.class).invoke(null, mc.player);
		}
		Object ctx = clipCtor.newInstance(from, to, blockCollider, fluidNone, who);
		Object res = clipM.invoke(mc.level, ctx);
		if (res == null) {
			return -1.0;
		}
		if (resTypeM == null) {
			resTypeM = res.getClass().getMethod("getType");
			resLocM = res.getClass().getMethod("getLocation");
		}
		if (((Enum<?>) resTypeM.invoke(res)).name().equals("MISS")) {
			return -1.0;
		}
		return Math.sqrt(((Vec3) resLocM.invoke(res)).distanceToSqr(from));
	}

	/**
	 * Во сколько раз надо приблизить нож к камере, чтобы он не уходил в стену сбоку, сверху или впереди.
	 * Если всё свободно, вернёт 1. На экране при уменьшении к камере всё выглядит так же.
	 */
	static float clearScale(Minecraft mc, Vec3 cam, float yawDeg, float pitchDeg) {
		return clearScale(mc, cam, yawDeg, pitchDeg, SAMPLES);
	}

	/** То же, но по своим точкам (вправо, вверх, вперёд от камеры, в блоках): для длинных предметов вроде кирки. */
	static float clearScale(Minecraft mc, Vec3 cam, float yawDeg, float pitchDeg, float[][] samples) {
		return clearScale(mc, cam, yawDeg, pitchDeg, samples, 0.3f, 0.04);
	}

	/** То же с нижней границей уменьшения и запасом до стены (в блоках). */
	static float clearScale(Minecraft mc, Vec3 cam, float yawDeg, float pitchDeg, float[][] samples, float floor, double margin) {
		try {
			if (mc.level == null || mc.player == null) {
				return 1f;
			}
			if (!clipTried) {
				initClip(mc);
			}
			if (clipCtor == null) {
				return 1f;
			}
			double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
			double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
			double fx = -sy * cp, fy = -sp, fz = cy * cp;
			double rx = -cy, ry = 0.0, rz = -sy;
			double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
			float min = 1f;
			for (float[] s : samples) {
				double ox = rx * s[0] + ux * s[1] + fx * s[2];
				double oy = ry * s[0] + uy * s[1] + fy * s[2];
				double oz = rz * s[0] + uz * s[1] + fz * s[2];
				double d = Math.sqrt(ox * ox + oy * oy + oz * oz);
				double h = ray(mc, cam, new Vec3(cam.x + ox, cam.y + oy, cam.z + oz));
				if (h >= 0.0) {
					float r = (float) ((h - margin) / d);
					if (r < min) {
						min = r;
					}
				}
			}
			return Math.max(floor, Math.min(1f, min));
		} catch (Throwable t) {
			clipCtor = null;
			return 1f;
		}
	}
}
