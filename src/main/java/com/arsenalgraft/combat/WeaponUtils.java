package com.arsenalgraft.combat;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * 武器判定工具类
 */
public final class WeaponUtils {
    private WeaponUtils() {}

    /**
     * 检查物品是否是武器（通过 ATTACK_DAMAGE 属性判断，兼容 mod 武器）
     */
    public static boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var modifiers = stack.getAttributeModifiers();
        for (var entry : modifiers.modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)) {
                AttributeModifier modifier = entry.modifier();
                if (modifier.amount() > 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
