package com.arsenalgraft.realm;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/** 可选模组类型仅在已安装时解析；普通维度访问仍使用同一份世界。 */
public final class RealmPortalBridge {
    private RealmPortalBridge() {}

    public static boolean available() { return ModList.get().isLoaded("imm_ptl"); }
    /** 重生期间玩家暂时不在广播名单中，必须在重生包前单独同步新唤醒的维度。 */
    public static void syncPlayer(ServerPlayer player) {
        if (available()) ImmersiveRealmPortals.syncPlayer(player);
        player.connection.send(new com.arsenalgraft.network.SyncRealmDimensionsPacket(player.server.levelKeys().stream()
                .map(ResourceKey::location).toList()));
    }
    static void dimensionsChanged(MinecraftServer server) {
        if (available()) ImmersiveRealmPortals.dimensionsChanged(server);
        net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(
                new com.arsenalgraft.network.SyncRealmDimensionsPacket(server.levelKeys().stream()
                        .map(ResourceKey::location).toList()));
    }
    static void beforeRemoving(MinecraftServer server, ServerLevel level) {
        if (available()) ImmersiveRealmPortals.beforeRemoving(server, level);
    }
    static boolean observed(ResourceKey<Level> key) {
        return available() && ImmersiveRealmPortals.observed(key);
    }
}
