package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** 记录清场和施工期间的实际服务器 tick，不把软件渲染帧率视为硬件性能。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestInvasionTiming {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestInvasionShot");
    private static final Map<String, ArrayList<Double>> TIMES = new LinkedHashMap<>();
    private static long began;
    private static String label;

    private ConquestInvasionTiming() {}

    @SubscribeEvent public static void before(ServerTickEvent.Pre event) {
        began = 0;
        if (!ENABLED || ConquestInvasionScenario.coreId == null || event.getServer().overworld() == null) return;
        var core = ConquestSavedData.get(event.getServer()).cores().stream()
                .filter(value -> value.id().equals(ConquestInvasionScenario.coreId)).findFirst().orElse(null);
        if (core == null || core.status() != CoreRecord.Status.CLEARING && core.status() != CoreRecord.Status.BUILDING
                && core.status() != CoreRecord.Status.REMOVING) return;
        label = "s" + core.requested().stage() + "_" + core.status().name().toLowerCase(java.util.Locale.ROOT);
        began = System.nanoTime();
    }

    @SubscribeEvent public static synchronized void after(ServerTickEvent.Post event) {
        if (ENABLED && began != 0) TIMES.computeIfAbsent(label, ignored -> new ArrayList<>())
                .add((System.nanoTime() - began) / 1_000_000.0);
    }

    static synchronized void report() {
        TIMES.forEach((name, samples) -> {
            var sorted = samples.stream().sorted().toList();
            double mean = sorted.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
            double p95 = sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * .95) - 1));
            ConquestInvasionAutoShot.check("tick_" + name, p95 < 50,
                    "服务端 tick 样本 " + sorted.size() + "，均值 " + mean + " ms，P95 " + p95 + " ms，最大 " + sorted.getLast() + " ms");
        });
    }
}
