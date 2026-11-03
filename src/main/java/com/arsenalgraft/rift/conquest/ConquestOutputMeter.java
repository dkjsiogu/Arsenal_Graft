package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.capability.ArsenalCapabilities;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 当前构筑的实测输出：任意 5 秒内对生物造成的原始伤害（含过量、规则与机械臂）折成每秒峰值，换构筑后清零。 */
public final class ConquestOutputMeter {
    static final int WINDOW_TICKS = 100;
    private static final Map<UUID, Meter> METERS = new ConcurrentHashMap<>();

    private ConquestOutputMeter() {}

    public static void record(ServerPlayer player, double amount) {
        if (!(amount > 0)) return;
        String build = buildKey(player);
        METERS.compute(player.getUUID(), (id, meter) -> meter == null || !meter.build.equals(build) ? new Meter(build) : meter)
                .add(player.serverLevel().getGameTime(), amount);
    }

    /** 每秒峰值；当前构筑还没出过手返回 -1。 */
    public static int peak(ServerPlayer player) {
        Meter meter = METERS.get(player.getUUID());
        return meter == null || !meter.build.equals(buildKey(player)) ? -1 : (int) Math.round(meter.peak());
    }

    public static void forget(UUID player) { METERS.remove(player); }

    private static String buildKey(ServerPlayer player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().stream()
                .filter(mod -> mod.isActive()).map(mod -> mod.getTemplateId() + ":" + mod.getLevel()).sorted()
                .reduce("", (a, b) -> a + "," + b);
    }

    static final class Meter {
        final String build;
        private final ArrayDeque<double[]> recent = new ArrayDeque<>();
        private double sum, peak;

        Meter(String build) { this.build = build; }

        void add(long tick, double amount) {
            recent.addLast(new double[]{tick, amount});
            sum += amount;
            while (recent.peekFirst()[0] <= tick - WINDOW_TICKS) sum -= recent.removeFirst()[1];
            peak = Math.max(peak, sum * 20 / WINDOW_TICKS);
        }

        double peak() { return peak; }
    }
}
