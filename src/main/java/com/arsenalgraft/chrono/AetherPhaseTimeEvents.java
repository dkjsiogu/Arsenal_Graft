package com.arsenalgraft.chrono;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** 仅以 tick 频率缩放实体时间，不再次乘速度或反向加快攻击蓄力。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class AetherPhaseTimeEvents {

    private AetherPhaseTimeEvents() {}

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) AetherPhaseTimeFieldRuntime.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        AetherPhaseTimeFieldRuntime.clear();
    }

    @SubscribeEvent
    public static void onEntityTickPre(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return;
        }
        if (entity instanceof LivingEntity living && living.isDeadOrDying()) {
            return;
        }
        // 领域所有者自己不受影响;其他实体按距离减速。
        if (AetherPhaseTimeFieldRuntime.shouldSuppressEntityTick(entity)) {
            event.setCanceled(true);
        }
    }
}
