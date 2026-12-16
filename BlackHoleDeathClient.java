package com.blackholedeath;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

public class BlackHoleDeathClient implements ClientModInitializer {
	public static final String MOD_ID = "blackholedeath";

	private static long tick = 0;
	private static ClientLevel lastLevel = null;

	@Override
	public void onInitializeClient() {
		Settings.load();
		SnowPacks.register();
		Tracker.init();
		DeathFx.init();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		KeyMapping settingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.settings", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, category));

		KeyMapping emoteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.emote", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, category));

		// служебные клавиши (мод сам «нажимает» их, читает модель предмета); лежат в отдельной группе, их не назначать
		KeyMapping.Category hidden = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "hidden"));
		KeyMapping glassKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.glass", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, hidden));

		// по клавише на каждый вид меча: прячет обычный меч, если на нём стоит нож; плюс 6 «битов» с номером ножа (для картинки в инвентаре)
		int sw = Settings.SWORD_IDS.length;
		KeyMapping[] knifeKeys = new KeyMapping[sw];
		KeyMapping[][] bitKeys = new KeyMapping[sw][6];
		for (int i = 0; i < sw; i++) {
			knifeKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
					"key.blackholedeath.knife_" + Settings.SWORD_IDS[i], InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, hidden));
			for (int k = 0; k < 6; k++) {
				bitKeys[i][k] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
						"key.blackholedeath.kb_" + Settings.SWORD_IDS[i] + "_" + k, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, hidden));
			}
		}
		// то же для кирок: клавиша на каждый вид топора прячет обычный топор, если на нём стоит кирка
		KeyMapping[] pickKeys = new KeyMapping[Settings.pickMap.length];
		for (int i = 0; i < pickKeys.length; i++) {
			pickKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
					"key.blackholedeath." + (i < sw ? "pick_" : "pickp_") + Settings.SWORD_IDS[i % sw], InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, hidden));
		}
		// настоящая клавиша: осмотр ножа (анимация), по умолчанию Z
		KeyMapping inspectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.inspect", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			glassKey.setDown(Settings.glassSword);
			for (int i = 0; i < knifeKeys.length; i++) {
				int code = Settings.knifeOn ? Knives.code(Settings.knifeMap[i]) : 0;
				knifeKeys[i].setDown(code != 0);
				for (int k = 0; k < 6; k++) {
					bitKeys[i][k].setDown(((code >> k) & 1) != 0);
				}
			}
			for (int i = 0; i < pickKeys.length; i++) {
				pickKeys[i].setDown(Settings.pickOn && Pickaxes.code(Settings.pickMap[i]) != 0);
			}
			while (inspectKey.consumeClick()) {
				if (mc.screen == null) {
					Knives.inspect();
				}
			}
			onTick(mc, settingsKey, emoteKey);
		});
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(FxRenderer::render);
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath(MOD_ID, "screen_fx"), ScreenOverlay::extract);
	}

	private static void onTick(Minecraft mc, KeyMapping settingsKey, KeyMapping emoteKey) {
		while (settingsKey.consumeClick()) {
			if (mc.screen == null) {
				mc.setScreen(new SettingsScreen());
			}
		}

		while (emoteKey.consumeClick()) {
			// клик учтён, колесо работает по удержанию
		}

		Shaders.tick(mc);
		SnowPacks.tick(mc);

		ClientLevel level = mc.level;
		if (level == null) {
			RainFx.reset();
			if (lastLevel != null) {
				Pvp.reset();
				Emotes.reset();
				Tracker.clearAll();
				DeathFx.reset();
				JumpFx.reset();
				lastLevel = null;
			}
			return;
		}
		if (level != lastLevel) {
			Tracker.retain(level);
			Pvp.reset();
			Emotes.reset();
			DeathFx.reset();
			JumpFx.reset();
			RainFx.reset();
			lastLevel = level;
		}
		tick++;
		long now = System.nanoTime() / 1_000_000L;
		Tracker.tick(mc, now);
		RainFx.tick(mc);
		DeathFx.tick(mc, level, tick, now);
		JumpFx.tick(mc, now);
		SkinModels.tick(mc);
		Emotes.tick(mc, emoteKey.isDown(), now);
	}
}
