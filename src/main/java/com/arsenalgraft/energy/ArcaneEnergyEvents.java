package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 魔能系统的事件绑定——每服务器 tick 回能、登录/重生恢复、登出清理。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ArcaneEnergyEvents {

    private ArcaneEnergyEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            ArcaneEnergy.tick(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) {
            return;
        }
        ArcaneEnergy.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        ArcaneEnergy.remove(event.getEntity().getUUID());
    }
}