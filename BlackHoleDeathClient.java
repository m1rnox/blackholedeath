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

		ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick(mc, settingsKey));
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(FxRenderer::render);
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath(MOD_ID, "screen_fx"), ScreenOverlay::extract);
	}

	private static void onTick(Minecraft mc, KeyMapping settingsKey) {
		while (settingsKey.consumeClick()) {
			if (mc.screen == null) {
				mc.setScreen(new SettingsScreen());
			}
		}

		ClientLevel level = mc.level;
		if (level == null) {
			if (lastLevel != null) {
				Tracker.clearAll();
				DeathFx.reset();
				JumpFx.reset();
				lastLevel = null;
			}
			return;
		}
		if (level != lastLevel) {
			Tracker.retain(level);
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
	}
}
