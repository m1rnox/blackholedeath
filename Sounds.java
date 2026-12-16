package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Собственные звуки мода (ogg лежат в assets/blackholedeath/sounds, список в sounds.json). */
final class Sounds {
	static final SoundEvent EXPLOSION = ev("explosion");
	static final SoundEvent EXPLOSION_AIR = ev("explosion_air");
	static final SoundEvent BOMB_WHISTLE = ev("bomb_whistle");
	static final SoundEvent SHAHED_ENGINE = ev("shahed_engine");
	static final SoundEvent HOLE_OPEN = ev("hole_open");
	static final SoundEvent HOLE_HUM = ev("hole_hum");
	static final SoundEvent HOLE_ZAP = ev("hole_zap");
	static final SoundEvent HOLE_ZAP2 = ev("hole_zap2");
	static final SoundEvent HOLE_SWALLOW = ev("hole_swallow");
	static final SoundEvent HOLE_COLLAPSE = ev("hole_collapse");
	static final SoundEvent BURN_CRACK = ev("burn_crack");
	static final SoundEvent BURN_SHATTER = ev("burn_shatter");
	static final SoundEvent FIRE_LOOP = ev("fire_loop");
	static final SoundEvent WHOOSH = ev("whoosh");
	static final SoundEvent DEBRIS = ev("debris_rain");
	static final SoundEvent MACE_IMPACT = ev("mace_impact");
	static final SoundEvent THUNDER = ev("thunder");
	static final SoundEvent SHAHED_FALL = ev("shahed_fall");
	static final SoundEvent MACE_CHARGE = ev("mace_charge");
	static final SoundEvent METEOR = ev("meteor");
	static final SoundEvent PICK_DRAW = ev("pick_draw");
	static final SoundEvent PICK_SWING = ev("pick_swing");
	static final SoundEvent PICK_HIT = ev("pick_hit");
	/** Звуки добычи Fortnite: 8 записей одна за другой, как в оригинале, и звук анимации убийства. */
	static final SoundEvent[] FN_MINE = {ev("fn_mine_1"), ev("fn_mine_2"), ev("fn_mine_3"), ev("fn_mine_4"),
			ev("fn_mine_5"), ev("fn_mine_6"), ev("fn_mine_7"), ev("fn_mine_8")};
	private static final Identifier[] FN_MINE_IDS = {mineId(1), mineId(2), mineId(3), mineId(4), mineId(5), mineId(6), mineId(7), mineId(8)};
	static final SoundEvent FN_DEATH = ev("fn_death");
	/** Гроза: 9 раскатов грома (вырезаны из записи), 4 дальних (приглушённых) и 4 клипа дождя с плавными краями. */
	static final SoundEvent[] STORM_THUNDER = {ev("storm_thunder_1"), ev("storm_thunder_2"), ev("storm_thunder_3"), ev("storm_thunder_4"),
			ev("storm_thunder_5"), ev("storm_thunder_6"), ev("storm_thunder_7"), ev("storm_thunder_8"), ev("storm_thunder_9")};
	static final SoundEvent[] STORM_FAR = {ev("storm_far_1"), ev("storm_far_2"), ev("storm_far_3"), ev("storm_far_4")};
	static final SoundEvent[] STORM_RAIN = {ev("storm_rain_1"), ev("storm_rain_2"), ev("storm_rain_3"), ev("storm_rain_4")};

	private static Identifier mineId(int k) {
		return Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, "fn_mine_" + k);
	}

	private static java.lang.reflect.Method mgrM, stopM;
	private static boolean stopFailed;

	/**
	 * Обрывает ещё звучащую запись добычи номер idx (0..7), чтобы следующая стартовала сразу, без наложения.
	 * Работает через рефлексию; если в этой версии игры метода нет — тихо ничего не делает (записи просто наложатся).
	 */
	static void stopMine(Minecraft mc, int idx) {
		if (stopFailed || idx < 0 || idx > 7) {
			return;
		}
		try {
			if (mgrM == null) {
				mgrM = mc.getClass().getMethod("getSoundManager");
			}
			Object mgr = mgrM.invoke(mc);
			if (stopM == null) {
				for (java.lang.reflect.Method m : mgr.getClass().getMethods()) {
					Class<?>[] p = m.getParameterTypes();
					if (m.getName().equals("stop") && p.length == 2 && p[0] == Identifier.class && p[1] == SoundSource.class) {
						stopM = m;
						break;
					}
				}
				if (stopM == null) {
					stopFailed = true;
					return;
				}
			}
			stopM.invoke(mgr, FN_MINE_IDS[idx], SoundSource.AMBIENT);
		} catch (Throwable t) {
			stopFailed = true;
		}
	}

	private Sounds() { }

	/** Короткий пример звука ломания на выбранной громкости (при переключении громкости в настройках; в меню без мира — тишина). */
	static void previewMine() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		net.minecraft.world.phys.Vec3 p = mc.player.getEyePosition();
		play(mc.level, FN_MINE[0], p.x, p.y, p.z, Math.max(0.05f, Math.min(1f, Settings.pickMineVol)), 1.0f);
	}

	/** Событие создаётся без регистрации в реестре, поэтому мод остаётся чисто клиентским. */
	private static SoundEvent ev(String name) {
		return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, name));
	}

	static void play(ClientLevel level, SoundEvent e, double x, double y, double z, float volume, float pitch, boolean delay) {
		if (Settings.sound) {
			level.playLocalSound(x, y, z, e, SoundSource.AMBIENT, volume, pitch, delay);
		}
	}

	/** Звуки грозы идут по ползунку «Погода» в настройках звука игры. */
	static void playWeather(ClientLevel level, SoundEvent e, double x, double y, double z, float volume, float pitch) {
		if (Settings.sound) {
			level.playLocalSound(x, y, z, e, SoundSource.WEATHER, volume, pitch, false);
		}
	}

	static void play(ClientLevel level, SoundEvent e, double x, double y, double z, float volume, float pitch) {
		play(level, e, x, y, z, volume, pitch, false);
	}
}
