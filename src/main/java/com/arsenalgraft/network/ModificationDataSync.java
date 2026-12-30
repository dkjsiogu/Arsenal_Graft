package com.arsenalgraft.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 改造数据变更后的统一同步出口:自己收全量包,追踪者收远程快照包。
 *
 * <p>{@link com.arsenalgraft.api.ModificationRegistry} 等底层 API 与
 * {@link com.arsenalgraft.events.PlayerDataSyncHandler} 事件层共用,保证命令、
 * C2S 包、平台 bot 装载等所有变更路径的旁观者视图一致。</p>
 */
public final class ModificationDataSync {

    private ModificationDataSync() {
    }

    public static void sync(ServerPlayer player, String reason) {
        com.arsenalgraft.realm.HomeCreatorRuntime.refreshHomeHover(player);
        PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
        PacketDistributor.sendToPlayersTrackingEntity(player, SyncTrackedModificationDataPacket.fromPlayer(player));
        WillWorldPacket.syncTo(player);
    }
}
