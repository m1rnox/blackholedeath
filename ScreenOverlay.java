package com.blackholedeath;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/** Затемнение возле чёрной дыры и белая вспышка взрыва (слабее, если игрок отвернулся). */
final class ScreenOverlay {
	private ScreenOverlay() { }

	static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();

		RainFx.extract(graphics, w, h);

		float dark = DeathFx.darknessAt(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
		int da = Math.round(Math.max(0f, Math.min(1f, dark)) * 255f);
		if (da > 0) {
			graphics.fill(0, 0, w, h, da << 24);
		}

		Shaders.extractLook(graphics, w, h);
		Pvp.extract(graphics, mc);
		Pvp.extractFlash(graphics, mc);
		Speedometer.extract(graphics, mc, w, h);
		Emotes.extract(graphics, mc);
		MaceFx.extract(graphics, mc);

		Vec3 eye = mc.player.getEyePosition();
		Vec3 look = mc.player.getLookAngle();
		float flash = DeathFx.flashAt(eye, look);
		int fa = Math.round(Math.max(0f, Math.min(1f, flash)) * 255f);
		if (fa > 0) {
			graphics.fill(0, 0, w, h, (fa << 24) | 0x00FFF4E0);
		}
	}
}
