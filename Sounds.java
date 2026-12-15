package com.blackholedeath;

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
	/** Звуки добычи Fortnite: 8 ударов по нарастающей (малый → самый сильный) и звук анимации убийства. */
	static final SoundEvent[] FN_MINE = {ev("fn_mine_1"), ev("fn_mine_2"), ev("fn_mine_3"), ev("fn_mine_4"),
			ev("fn_mine_5"), ev("fn_mine_6"), ev("fn_mine_7"), ev("fn_mine_8")};
	static final SoundEvent FN_DEATH = ev("fn_death");

	private Sounds() { }

	/** Событие создаётся без регистрации в реестре, поэтому мод остаётся чисто клиентским. */
	private static SoundEvent ev(String name) {
		return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, name));
	}

	static void play(ClientLevel level, SoundEvent e, double x, double y, double z, float volume, float pitch, boolean delay) {
		if (Settings.sound) {
			level.playLocalSound(x, y, z, e, SoundSource.AMBIENT, volume, pitch, delay);
		}
	}

	static void play(ClientLevel level, SoundEvent e, double x, double y, double z, float volume, float pitch) {
		play(level, e, x, y, z, volume, pitch, false);
	}
}
