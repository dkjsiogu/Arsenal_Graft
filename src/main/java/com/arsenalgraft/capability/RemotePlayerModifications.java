package com.arsenalgraft.capability;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端侧远程玩家改造数据存储。
 *
 * <p>网络层只把改造数据发给玩家自己,导致其他客户端上远程玩家的
 * {@code PlayerModificationData} capability 永远为空,机械臂/虚相书等
 * 实时计算的第三人称渲染全部丢失。本存储按 UUID 接收
 * {@link com.arsenalgraft.network.SyncTrackedModificationDataPacket} 的数据快照,
 * 整体替换实例(读侧拿到的是稳定快照,不会读到半更新的组件列表)。</p>
 *
 * <p>本地玩家的数据永远不进本存储(仍走 capability 真源),因此
 * {@link #view} 对"自己/服务端玩家"回落 capability、"其他玩家"返回同步副本,
 * 单机集成服的两侧实例也不会串数据(view 以 {@code level().isClientSide} 分流)。</p>
 */
public final class RemotePlayerModifications {

    private static final Map<UUID, PlayerModificationData> DATA = new ConcurrentHashMap<>();

    private RemotePlayerModifications() {
    }

    /** 客户端接收远程玩家数据快照,整体替换。 */
    public static void accept(UUID playerId, HolderLookup.Provider provider, CompoundTag tag) {
        PlayerModificationData data = new PlayerModificationData();
        data.deserializeNBT(provider, tag);
        DATA.put(playerId, data);
    }

    public static void remove(UUID playerId) {
        DATA.remove(playerId);
    }

    public static void clear() {
        DATA.clear();
    }

    /** 只保留仍在场的玩家(配合客户端 tick 的在场 UUID 集合,防表膨胀)。 */
    public static void retain(Collection<UUID> playerIds) {
        DATA.keySet().retainAll(playerIds);
    }

    /**
     * 渲染/查询统一入口:客户端远程玩家用同步副本,其余(自己、服务端玩家)走 capability。
     */
    public static PlayerModificationData view(Player player) {
        if (player.level().isClientSide) {
            PlayerModificationData remote = DATA.get(player.getUUID());
            if (remote != null) {
                return remote;
            }
        }
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
    }
}
