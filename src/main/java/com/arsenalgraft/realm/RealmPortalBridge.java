package com.arsenalgraft.realm;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 本模组自己的维度同步：动态界域要靠它才被客户端认识；门外看到什么由沙盘负责，与本文件无关。 */
public final class RealmPortalBridge {
    private RealmPortalBridge() {}

    /** 重生期间玩家暂时不在广播名单中，必须在重生包前单独同步新唤醒的维度。 */
    public static void syncPlayer(ServerPlayer player) {
        player.connection.send(new com.arsenalgraft.network.SyncRealmDimensionsPacket(player.server.levelKeys().stream()
                .map(ResourceKey::location).toList()));
    }

    static void dimensionsChanged(MinecraftServer server) {
        net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(
                new com.arsenalgraft.network.SyncRealmDimensionsPacket(server.levelKeys().stream()
                        .map(ResourceKey::location).toList()));
    }
}
