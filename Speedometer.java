package com.blackholedeath;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/** Показ скорости игрока под прицелом (настройка «Скорость игрока» на вкладке «Ножи»). */
final class Speedometer {
	private Speedometer() { }

	private static float shown;
	private static long last;

	static void extract(GuiGraphicsExtractor g, Minecraft mc, int w, int h) {
		if (!Settings.knifeSpeed || Settings.vanilla || mc.player == null) {
			return;
		}
		Vec3 d = mc.player.getDeltaMovement();
		float bps = (float) Math.sqrt(d.x * d.x + d.z * d.z) * 20f;
		long now = System.nanoTime() / 1_000_000L;
		float dt = last == 0 ? 0.016f : Math.min(0.2f, (now - last) / 1000f);
		last = now;
		shown += (bps - shown) * Math.min(1f, dt * 12f);
		if (shown < 0.05f) {
			shown = 0f;
		}
		String s;
		switch (Settings.speedUnit) {
			case 1 -> s = String.format("%.0f км/ч", shown * 3.6f);
			case 2 -> s = String.format("%.0f ед/с", shown * 52.5f);
			default -> s = String.format("%.1f бл/с", shown);
		}
		int col = shown < 5.7f ? 0xFFFFFFFF : shown < 9f ? 0xFF8CFF9A : shown < 14f ? 0xFF4DE8FF : 0xFFFF7BE9;
		int tw = mc.font.width(s);
		int x = (w - tw) / 2, y = h / 2 + 24;
		g.fill(x - 4, y - 3, x + tw + 4, y + 11, 0x66000000);
		g.text(mc.font, s, x, y, col, true);
	}
}
