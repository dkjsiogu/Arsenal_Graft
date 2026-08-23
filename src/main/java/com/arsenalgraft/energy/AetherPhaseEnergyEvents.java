package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 以太相引擎事件绑定——当前只负责服务器 tick 回能(无限模式下为空操作)、
 * 登录/克隆/登出时的清理与持久化占位。后续引入消耗经济后,
 * 在 {@code onServerTick} 里补同步包即可。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class AetherPhaseEnergyEvents {

    private static final String SAVE_KEY = "arsenalgraft.aether_energy";
    private static final int SYNC_INTERVAL = 10;

    private AetherPhaseEnergyEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            AetherPhaseEnergy.tick(player);
            if (player.tickCount % SYNC_INTERVAL == 0) {
                com.arsenalgraft.network.SyncAetherPhaseEnergyPacket.sendTo(player);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof Player player
                && player.getPersistentData().contains(SAVE_KEY, Tag.TAG_DOUBLE)) {
            AetherPhaseEnergy.setCurrent(player, player.getPersistentData().getDouble(SAVE_KEY));
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        AetherPhaseEnergy.migrate(event.getOriginal(), event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof Player player) {
            player.getPersistentData().putDouble(SAVE_KEY, AetherPhaseEnergy.current(player));
            AetherPhaseEnergy.remove(player.getUUID());
        }
    }
}