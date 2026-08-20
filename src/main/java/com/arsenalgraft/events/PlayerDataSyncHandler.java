package com.arsenalgraft.events;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.combat.BodyThreatPredictionHandler;
import com.arsenalgraft.combat.MultiWeaponAttackHandler;
import com.arsenalgraft.combat.SecondaryWeaponAttributeHandler;
import com.arsenalgraft.combat.WeaponCooldownManager;
import com.arsenalgraft.network.AutoAttackPacket;
import com.arsenalgraft.network.MagicTargetingPacket;
import com.arsenalgraft.network.SyncCatalogPacket;
import com.arsenalgraft.network.SyncModificationDataPacket;
import com.arsenalgraft.rift.RiftRitualRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 玩家数据同步事件处理器
 *
 * 负责在关键时刻同步玩家的改造数据到客户端
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public class PlayerDataSyncHandler {

    /**
     * 玩家登录时同步数据
     */
    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncPlayerData(player, "登录");
            RiftRitualRuntime.restore(player);
            RiftRitualRuntime.syncPlayer(player);
            // 下发改造库摘要（专用服上客户端注册表为空，需显式同步）
            PacketDistributor.sendToPlayer(player, SyncCatalogPacket.create());
        }
    }

    /**
     * 玩家登出时清理缓存数据
     */
    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // 清理武器冷却管理器缓存
            WeaponCooldownManager.removePlayer(player.getUUID());
            // 清理多武器攻击处理器缓存
            MultiWeaponAttackHandler.cleanupPlayer(player.getUUID());
            // 清理机械臂武器缓存
            MechanicalArmWeaponCache.invalidate(player.getUUID());
            // 清理自动攻击频率限制记录
            AutoAttackPacket.cleanupPlayer(player.getUUID());
            MagicTargetingPacket.cleanupPlayer(player.getUUID());
            BodyThreatPredictionHandler.cleanupPlayer(player.getUUID());
            PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
            BodyPressureSync.cleanupPlayer(player.getUUID());
            com.arsenalgraft.skill.SkillShieldState.cleanup(player.getUUID());
            // 镇守仪式先落盘再卸载:进度可以等玩家回来，但抽空方块的原始状态丢了就还不回地形。
            RiftRitualRuntime.persistAndUnload(player);
            com.arsenalgraft.command.ArsenalCommands.cleanupPlayer(player.getUUID());
            // 清理副武器属性修饰符
            SecondaryWeaponAttributeHandler.onPlayerLogout(player);
            ArsenalGraft.LOGGER.debug("玩家 {} 登出，已清理缓存数据", player.getName().getString());
        }
    }

    /**
     * 玩家重生时同步数据
     */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cleanupTransientPlayerState(player);
            syncPlayerData(player, "重生");
            RiftRitualRuntime.syncPlayer(player);
        }
    }

    /**
     * 玩家切换维度时同步数据
     */
    @SubscribeEvent
    public static void onPlayerChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncPlayerData(player, "切换维度");
            RiftRitualRuntime.syncPlayer(player);
        }
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(player -> {
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            int removed = data.removeUnavailableModifications(player);
            if (removed > 0) {
                MechanicalArmWeaponCache.invalidate(player.getUUID());
                PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
                ArsenalGraft.LOGGER.warn("玩家 {} 的 {} 个悬空改造已在数据包同步后移除",
                        player.getName().getString(), removed);
            }
            PacketDistributor.sendToPlayer(player, SyncCatalogPacket.create());
        });
    }

    private static void cleanupTransientPlayerState(ServerPlayer player) {
        WeaponCooldownManager.removePlayer(player.getUUID());
        MultiWeaponAttackHandler.cleanupPlayer(player.getUUID());
        MechanicalArmWeaponCache.invalidate(player.getUUID());
        AutoAttackPacket.cleanupPlayer(player.getUUID());
        MagicTargetingPacket.cleanupPlayer(player.getUUID());
        BodyThreatPredictionHandler.cleanupPlayer(player.getUUID());
        PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
        SecondaryWeaponAttributeHandler.invalidatePlayerCache(player.getUUID());
    }

    /**
     * 服务端tick - 处理改造tick逻辑
     *
     * <p>身体信号走六相位流水线（感知→中枢→执行→调节→后果→衰减），
     * 威胁预判在流水线的感知相位内执行。</p>
     */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        ModificationRegistry.tickAllPlayers(event.getServer());
        BodyTickPipeline.tickAllPlayers(event.getServer());
        RiftRitualRuntime.tick(event.getServer());
        // 护盾技能预算随服务器 tick 推进时长,到时自动清除。
        // 压力惩罚与超载浮字由 BodyTickPipeline 的 CONSEQUENCE 相位统一处理,不再单独 tick。
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            com.arsenalgraft.skill.SkillShieldState.tick(player.getUUID());
        }
        BodyPressureSync.tick(event.getServer());
    }

    /**
     * 关服前把在线玩家的镇守仪式精确刷盘。
     *
     * <p>tick 里的周期落盘最多滞后 10 秒，关服正好落在窗口里就会回退一小段进度。
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        RiftRitualRuntime.persistAll(event.getServer());
    }

    /**
     * 同步玩家数据到客户端
     */
    private static void syncPlayerData(ServerPlayer player, String reason) {
        PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
        ArsenalGraft.LOGGER.debug("同步玩家 {} 的改造数据到客户端（原因: {}）",
                player.getName().getString(), reason);
    }
}
