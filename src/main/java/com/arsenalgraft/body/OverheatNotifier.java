package com.arsenalgraft.body;

import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 过热/排异/奥术压力阈值的服务端检测器,跨过阈值发一次战斗事件浮字。
 *
 * <p>客户端需要"过热了"这种关键时刻反馈,但信号黑板在服务端。这里每 tick 读玩家
 * 压力,从"未过热"变"过热"时发一次 {@code BodySignalEventPacket.OVERHEAT}。
 * 只发一次,降回阈值以下才允许再次触发,避免刷屏。
 */
public final class OverheatNotifier {
    private static final float OVERHEAT_THRESHOLD = 0.6F;
    private static final Map<UUID, Boolean> OVERHEATED = new ConcurrentHashMap<>();

    private OverheatNotifier() {
    }

    public static void tick(ServerPlayer player) {
        // 不重复刷新负载:BodyTickPipeline 的 SENSE 相位已每 tick 刷新压力信号,这里只读。
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        double heat = network.read(BodySignal.HEAT)
                .map(value -> value.strength()).orElse(0.0D);
        boolean overheated = heat >= OVERHEAT_THRESHOLD;
        Boolean was = OVERHEATED.get(player.getUUID());
        if (overheated && (was == null || !was)) {
            com.arsenalgraft.network.BodySignalEventPacket.send(player,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.OVERHEAT, (float) heat);
        }
        OVERHEATED.put(player.getUUID(), overheated);
    }

    public static void cleanup(UUID playerId) {
        OVERHEATED.remove(playerId);
    }
}
