package com.blackholedeath;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Убирает у моба предметы в руках и броню (только на клиенте), чтобы после исчезновения тела не оставался висеть лук, меч и т.п. */
final class MobGear {
	private MobGear() { }

	static void strip(LivingEntity mob) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			try {
				mob.setItemSlot(slot, ItemStack.EMPTY);
			} catch (Throwable ignored) {
				// слот не поддерживается этим мобом
			}
		}
	}
}
