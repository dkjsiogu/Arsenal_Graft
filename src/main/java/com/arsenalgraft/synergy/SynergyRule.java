package com.arsenalgraft.synergy;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.Set;

/**
 * 单条协同规则:安装的模板 tags 满足 requires 时激活,给予属性增益。
 */
public record SynergyRule(
        ResourceLocation id,
        Set<String> requires,
        String attributeId,
        double amount,
        AttributeModifier.Operation operation,
        String descriptionKey
) {
}
