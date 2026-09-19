package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/** 5.3 性能采样：记录真实集成服务端的完整 tick 耗时，与工作类型分开统计。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class PerformanceTiming {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.reserveAuditShot")
            || Boolean.getBoolean("arsenalgraft.realmMultiplayerShot");
    private static final List<Double> TICKS = new ArrayList<>();
    private static long began;

    private PerformanceTiming() {}

    @SubscribeEvent public static void before(ServerTickEvent.Pre event) {
        began = ENABLED ? System.nanoTime() : 0;
    }

    @SubscribeEvent public static synchronized void after(ServerTickEvent.Post event) {
        if (ENABLED && began != 0) TICKS.add((System.nanoTime() - began) / 1_000_000.0);
    }

    /** 把当前累积样本落成一行统计并清空。 */
    public static synchronized String sample(String name) {
        if (TICKS.isEmpty()) return name + "：无样本";
        var sorted = TICKS.stream().sorted().toList();
        double mean = sorted.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double p50 = sorted.get((int) Math.min(sorted.size() - 1, Math.ceil(sorted.size() * .50) - 1));
        double p95 = sorted.get((int) Math.min(sorted.size() - 1, Math.ceil(sorted.size() * .95) - 1));
        double p99 = sorted.get((int) Math.min(sorted.size() - 1, Math.ceil(sorted.size() * .99) - 1));
        // 持续低 TPS 区间：单 tick 超 50 ms 即低于 20 TPS；用未排序样本算最长连续段。
        int over = 0, run = 0, longest = 0;
        for (double value : TICKS) {
            if (value > 50.0) { over++; run++; longest = Math.max(longest, run); } else run = 0;
        }
        return name + "：样本 " + sorted.size() + "，均值 " + fmt(mean) + "，中位数 " + fmt(p50)
                + "，P95 " + fmt(p95) + "，P99 " + fmt(p99) + "，最大 " + fmt(sorted.getLast())
                + " ms，超 50ms 的 tick " + over + " 个，最长连续低 TPS " + longest + " tick";
    }

    public static synchronized void reset() { TICKS.clear(); }

    /** 并发/施工窗口的数值口径：超 50ms 的 tick 数（单 tick 超 50ms 即低于 20 TPS）。 */
    public static synchronized int overFiftyMillis() {
        int over = 0;
        for (double value : TICKS) if (value > 50.0) over++;
        return over;
    }

    /** 并发/施工窗口的数值口径：最长连续低 TPS 区间（tick）。 */
    public static synchronized int longestLowTpsRun() {
        int run = 0, longest = 0;
        for (double value : TICKS) {
            if (value > 50.0) { run++; longest = Math.max(longest, run); } else run = 0;
        }
        return longest;
    }

    /** 并发/施工窗口的数值口径：最慢的一个完整服务端 tick（ms）。 */
    public static synchronized double maxMillis() {
        double max = 0;
        for (double value : TICKS) max = Math.max(max, value);
        return max;
    }

    private static String fmt(double value) { return String.format(java.util.Locale.ROOT, "%.2f", value); }
}
