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
		Tracker.init();
		DeathFx.init();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		KeyMapping settingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.settings", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, category));

		KeyMapping emoteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.emote", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, category));

		// скрытая клавиша: мод сам "нажимает" её, когда включён прозрачный меч (читает модель предмета)
		KeyMapping glassKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.glass", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));

		// вторая скрытая клавиша: прячет обычный меч в руке, пока вместо него рисуется нож из CS2
		// по одной скрытой клавише на каждый вид меча: прячет обычный меч, только если на нём стоит нож
		KeyMapping[] knifeKeys = new KeyMapping[Settings.SWORD_IDS.length];
		for (int i = 0; i < knifeKeys.length; i++) {
			knifeKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
					"key.blackholedeath.knife_" + Settings.SWORD_IDS[i], InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
		}
		// настоящая клавиша: показать нож (анимация осмотра), по умолчанию Z
		KeyMapping inspectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blackholedeath.inspect", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			glassKey.setDown(Settings.glassSword);
			for (int i = 0; i < knifeKeys.length; i++) {
				knifeKeys[i].setDown(Settings.knifeOn && !Settings.knifeMap[i].isEmpty());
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

		ClientLevel level = mc.level;
		if (level == null) {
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
			lastLevel = level;
		}
		tick++;
		long now = System.nanoTime() / 1_000_000L;
		Tracker.tick(mc, now);
		DeathFx.tick(mc, level, tick, now);
		JumpFx.tick(mc, now);
		SkinModels.tick(mc);
		Emotes.tick(mc, emoteKey.isDown(), now);
	}
}
