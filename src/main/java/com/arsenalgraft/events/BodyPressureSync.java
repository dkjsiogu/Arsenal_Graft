package com.arsenalgraft.events;

import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.network.SyncBodyPressurePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 身体压力快照的节流广播。
 *
 * <p>压力信号黑板在服务端,客户端身体特效层需要周期拿到每个在场玩家的压力强度。
 * 这里在每个服务端 tick 末尾扫描在线玩家,对压力值相对上次广播有「量化变化」的玩家
 * 广播一份快照给追踪该玩家实体的所有客户端(含本人),避免 DECAYING_STATE 每 tick
 * 衰减导致的刷屏。量化到 0.5,归零必然触发一次广播让客户端特效正确熄灭。</p>
 */
public final class BodyPressureSync {

    private static final float QUANTUM = 0.5f;
    private static final Map<java.util.UUID, SyncBodyPressurePacket> LAST_SENT = new ConcurrentHashMap<>();

    private BodyPressureSync() {
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            SyncBodyPressurePacket current = SyncBodyPressurePacket.fromNetwork(
                    player.getId(), PlayerBodySignalRuntime.network(player));
            SyncBodyPressurePacket previous = LAST_SENT.get(player.getUUID());
            if (previous == null) {
                // 首次:初始就无压力不广播;有压力则广播一份作为基线。
                LAST_SENT.put(player.getUUID(), current);
                if (!current.isEmpty()) {
                    SyncBodyPressurePacket.broadcast(player, PlayerBodySignalRuntime.network(player));
                }
                continue;
            }
            if (sameQuantum(current, previous)) {
                continue;
            }
            if (current.heat() >= 6.0F && previous.heat() < 6.0F) {
                com.arsenalgraft.network.BodySignalEventPacket.send(player,
                        com.arsenalgraft.network.BodySignalEventPacket.EventKind.AMPLIFIER_OVERHEAT, current.heat());
            }
            LAST_SENT.put(player.getUUID(), current);
            SyncBodyPressurePacket.broadcast(player, PlayerBodySignalRuntime.network(player));
        }
    }

    public static void cleanupPlayer(java.util.UUID playerId) {
        LAST_SENT.remove(playerId);
    }

    private static boolean sameQuantum(SyncBodyPressurePacket a, SyncBodyPressurePacket b) {
        return quantum(a.heat()) == quantum(b.heat())
                && quantum(a.rejection()) == quantum(b.rejection())
                && quantum(a.arcanePressure()) == quantum(b.arcanePressure())
                && quantum(a.neuralOverload()) == quantum(b.neuralOverload());
    }

    private static float quantum(float value) {
        return Math.round(value / QUANTUM) * QUANTUM;
    }
}
