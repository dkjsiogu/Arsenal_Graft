package com.arsenalgraft.client;

import com.arsenalgraft.network.SyncBodyPressurePacket;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端身体压力信号缓存。
 *
 * <p>服务端广播 {@link SyncBodyPressurePacket},这里按 playerId 保存每个在场玩家的
 * 四个压力强度,供玩家身体特效层({@code BodySignalVfxLayer})每帧读取。压力值随
 * 快照直接更新,不做平滑——服务端已按量化节流,抖动在可接受范围。</p>
 */
public final class ClientBodyPressureState {

    private static final Map<Integer, SyncBodyPressurePacket> BY_PLAYER = new ConcurrentHashMap<>();

    private ClientBodyPressureState() {
    }

    /** 接收一份服务端快照,更新某玩家的四个压力值。 */
    public static void accept(SyncBodyPressurePacket packet) {
        if (packet.isEmpty()) {
            BY_PLAYER.remove(packet.playerId());
        } else {
            BY_PLAYER.put(packet.playerId(), packet);
        }
    }

    /** 读取某玩家的四个压力快照;无记录时返回零值。 */
    public static SyncBodyPressurePacket of(int playerId) {
        return BY_PLAYER.getOrDefault(playerId, EMPTY);
    }

    /** 丢弃某玩家的压力记录(登出/失效)。 */
    public static void clear(int playerId) {
        BY_PLAYER.remove(playerId);
    }

    public static void clearAll() {
        BY_PLAYER.clear();
    }

    /** 只保留仍在场的玩家,清理离场/卸载玩家的残留记录。 */
    public static void retainOnly(java.util.Set<Integer> activePlayerIds) {
        BY_PLAYER.keySet().removeIf(id -> !activePlayerIds.contains(id));
    }

    private static final SyncBodyPressurePacket EMPTY =
            new SyncBodyPressurePacket(-1, 0.0f, 0.0f, 0.0f, 0.0f);
}
