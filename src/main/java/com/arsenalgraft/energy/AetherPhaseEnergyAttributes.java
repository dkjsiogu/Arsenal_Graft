package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;

/**
 * 把以太相引擎属性注册到玩家实体类型上。
 */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = ArsenalGraft.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class AetherPhaseEnergyAttributes {

    private AetherPhaseEnergyAttributes() {}

    @SubscribeEvent
    public static void onModifyAttributes(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(AetherPhaseEnergy.MAX_ENERGY.get()));
        event.add(EntityType.PLAYER, net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(AetherPhaseEnergy.ENERGY_REGEN.get()));
    }
}
