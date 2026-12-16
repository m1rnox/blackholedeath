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

	private static boolean cullProbed;

	/**
	 * Узнаёт у игры, отсекает ли конвейер обратные грани. Если отсечения нет, непрозрачная кирка рисуется одной стороной
	 * (вдвое меньше вершин); если отсечение есть или узнать не удалось — как раньше, обеими сторонами.
	 */
	private static void probeCull() {
		cullProbed = true;
		try {
			Object rt = RenderTypes.debugFilledBox();
			Object pipe = null;
			for (Class<?> c = rt.getClass(); c != null && pipe == null; c = c.getSuperclass()) {
				for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
					if (m.getParameterCount() == 0 && m.getReturnType().getSimpleName().equals("RenderPipeline")) {
						m.setAccessible(true);
						pipe = m.invoke(rt);
						break;
					}
				}
			}
			if (pipe == null) {
				return;
			}
			for (java.lang.reflect.Method m : pipe.getClass().getMethods()) {
				if (m.getParameterCount() == 0 && m.getReturnType() == boolean.class && m.getName().toLowerCase().contains("cull")) {
					Gfx.noCull = !((Boolean) m.invoke(pipe));
					return;
				}
			}
		} catch (Throwable t) {
			Gfx.noCull = false;
		}
	}

	static void render(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		long now = System.nanoTime() / 1_000_000L;
		Vec3 cam = context.levelState().cameraRenderState.pos;
		PoseStack pose = context.poseStack();
		if (!cullProbed) {
			probeCull();
		}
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
		HarvestRing.render(g, now, cam, mc);
		Fog.render(g, now, cam, mc);
		RainFx.render(g, now, cam, mc);
	}
}
