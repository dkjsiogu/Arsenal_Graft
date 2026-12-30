package com.arsenalgraft.events;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.body.organ.ArcaneWingsBehavior;
import com.arsenalgraft.body.organ.ArcaneSprintBehavior;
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
import com.arsenalgraft.network.SyncTrackedModificationDataPacket;
import com.arsenalgraft.network.WillWorldPacket;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.LegacyRitualMigration;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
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
            com.arsenalgraft.rift.conquest.ConquestSacrifices.reconcile(player);
            com.arsenalgraft.realm.HomeCreatorRuntime.cleanupLegacyWillModifiers(player);
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            for (InstalledModification mod : data.getAllModifications()) {
                mod.refreshAttributeModifiers(player);
            }
            com.arsenalgraft.combat.CombatSurvivalScaling.apply(player);
            com.arsenalgraft.realm.HomeCreatorRuntime.refreshHomeHover(player);
            syncModificationData(player, "登录");
            ConquestRuntime.sync(player);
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
            ConquestRuntime.invalidateSources(player.getUUID());
            var realms = com.arsenalgraft.realm.RealmRuntime.get(player.server);
            realms.gates().close(player.getUUID()); realms.returns().cancel(player.getUUID()); realms.control().clear(player.getUUID());
            ArcaneWingsBehavior.releaseFlight(player);
            ArcaneSprintBehavior.releaseSpeed(player);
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
            syncModificationData(player, "重生");
            ConquestRuntime.sync(player);
        }
    }

    /**
     * 玩家切换维度时同步数据
     */
    @SubscribeEvent
    public static void onPlayerChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncModificationData(player, "切换维度");
            ConquestRuntime.sync(player);
        }
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(player -> {
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            int removed = data.removeUnavailableModifications(player);
            for (InstalledModification mod : data.getAllModifications()) {
                mod.reconcileAttributesFromTemplate(player);
            }
            if (removed > 0) {
                MechanicalArmWeaponCache.invalidate(player.getUUID());
                ArsenalGraft.LOGGER.warn("玩家 {} 的 {} 个悬空改造已在数据包同步后移除",
                        player.getName().getString(), removed);
            }
            syncModificationData(player, removed > 0 ? "数据包同步清理悬空改造" : "数据包重载刷新器官属性");
            PacketDistributor.sendToPlayer(player, SyncCatalogPacket.create());
        });
    }

    /**
     * 观察者开始追踪某玩家时,把被追踪者的改造数据发给观察者。
     *
     * <p>登录/重生/换维度都会重建追踪关系并重触发本事件,无需在那些事件里对旁观者补发。
     * 这是远程玩家机械臂/虚相书第三人称渲染的数据入口。</p>
     */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof ServerPlayer target) {
            PacketDistributor.sendToPlayer(viewer, SyncTrackedModificationDataPacket.fromPlayer(target));
        }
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
        ConquestRuntime.tick(event.getServer());
        LegacyRitualMigration.tick(event.getServer());
        BodyPressureSync.tick(event.getServer());
    }

    /**
     * 关服前把在线玩家的镇守仪式精确刷盘。
     *
     * <p>tick 里的周期落盘最多滞后 10 秒，关服正好落在窗口里就会回退一小段进度。
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ConquestRuntime.stop();
        com.arsenalgraft.rift.conquest.ConquestSavedData.get(event.getServer()).settleAll();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        com.arsenalgraft.rift.conquest.WorldLossRuntime.stop();
    }

    /**
     * 同步玩家数据到客户端:自己收全量包(写 capability),追踪者收远程包(写快照存储)。
     *
     * <p>所有会改动改造数据的路径(安装/卸载/菜单/施法选择等)都必须经由本方法,
     * 保证旁观者看到的机械臂武器、虚相书与本人一致。</p>
     */
    public static void syncModificationData(ServerPlayer player, String reason) {
        com.arsenalgraft.body.genetic.GeneticMovement.refresh(player);
        ArcaneWingsBehavior.refreshFlight(player);
        ArcaneSprintBehavior.refreshSpeed(player);
        com.arsenalgraft.realm.HomeCreatorRuntime.refreshHomeHover(player);
        com.arsenalgraft.equipment.EquipmentGraft.reconcileInventory(player);
        com.arsenalgraft.body.organ.BoneClutchBehavior.removeClutch(player);
        PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
        PacketDistributor.sendToPlayersTrackingEntity(player, SyncTrackedModificationDataPacket.fromPlayer(player));
        WillWorldPacket.syncTo(player);
        ArsenalGraft.LOGGER.debug("同步玩家 {} 的改造数据到客户端（原因: {}）",
                player.getName().getString(), reason);
    }
}
