package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;

/**
 * 把魔能属性注册到玩家实体类型上,否则服务器会崩溃:
 * {@code Can't find attribute arsenalgraft:max_arcane_energy}
 */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = ArsenalGraft.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ArcaneEnergyAttributes {

    private ArcaneEnergyAttributes() {}

    @SubscribeEvent
    public static void onModifyAttributes(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(ArcaneEnergy.MAX_ENERGY.get()));
        event.add(EntityType.PLAYER, net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE
                .wrapAsHolder(ArcaneEnergy.ENERGY_REGEN.get()));
    }
}