package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 魔能系统的事件绑定——每服务器 tick 回能、登录/重生恢复、登出落盘清理。
 *
 * <p>当前魔能不放在玩家改造附件里，而是挂在 {@code Player#getPersistentData()}：
 * NeoForge 会在玩家存档时一并保存该 NBT，覆盖登出、关服、重启。生存玩家不会因为
 * 重进游戏而清空魔能。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ArcaneEnergyEvents {

    private static final String SAVE_KEY = "arsenalgraft.arcane_energy";

    private ArcaneEnergyEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            ArcaneEnergy.tick(player);
            // 每 10 tick 把魔能同步给客户端 HUD;不每 tick 发,避免小包刷屏。
            if (player.tickCount % 10 == 0) {
                com.arsenalgraft.network.SyncArcaneEnergyPacket.sendTo(player);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof Player player && player.getPersistentData().contains(SAVE_KEY, net.minecraft.nbt.Tag.TAG_DOUBLE)) {
            ArcaneEnergy.setCurrent(player, player.getPersistentData().getDouble(SAVE_KEY));
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player player = event.getEntity();
        // 克隆(重生/换维度)时新旧玩家 UUID 相同且内存池按 UUID 索引：
        // 必须先读旧实体的当前内存值，再删旧槽，否则 setCurrent 写入的正是随后被 remove 删掉的那条。
        // 也不该读 persistentData——那只在登出时刷新，会话中途是陈旧值。
        if (original != null && player != null) {
            ArcaneEnergy.migrate(original, player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof Player player) {
            player.getPersistentData().putDouble(SAVE_KEY, ArcaneEnergy.current(player));
            ArcaneEnergy.remove(player.getUUID());
        }
    }
}
