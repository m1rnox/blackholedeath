package com.blackholedeath;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;

/** Единая точка 3D-рендера всех эффектов мода. */
final class FxRenderer {
	private FxRenderer() { }

	static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		Vec3 cam = context.levelState().cameraRenderState.pos;
		PoseStack pose = context.poseStack();
		VertexConsumer vc = context.bufferSource().getBuffer(RenderTypes.debugFilledBox());
		Gfx g = new Gfx(vc, pose.last().pose(), cam.x, cam.y, cam.z, now);

		// сначала непрозрачное, потом полупрозрачное
		SkinModels.render(g, now, cam, mc);
		Knives.render(g, now, cam, mc);
		Pickaxes.render(g, now, cam, mc);
		Hats.render(g, now, cam);
		DeathFx.render(g, now);
		Aura.render(g, now, cam, mc);
		Backpack.render(g, now, cam, mc);
		JumpFx.render(g, now);
		Emotes.render(g, now, cam, mc);
		AirFx.render(g, now, cam, mc);
		SkyFx.render(g, now, cam, mc);
		Pvp.render(g, now, cam, mc);
		BlockOutline.render(g, now, cam, mc);
		Fog.render(g, now, cam, mc);
	}
}
