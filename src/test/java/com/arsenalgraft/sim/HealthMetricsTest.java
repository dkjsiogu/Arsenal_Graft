package com.arsenalgraft.sim;

import com.arsenalgraft.sim.BuildDpsModel.AmplifierStats;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;
import com.arsenalgraft.sim.HealthMetrics.BuildEntry;
import com.arsenalgraft.sim.HealthMetrics.Report;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 健康度报告的放大器垄断指标:顶层依赖度 + 非放大器构筑强度比。
 * 这两个数字回答玩家的问题——"不堆放大器,我的构筑还有没有立足之地"。
 */
class HealthMetricsTest {

    @Test
    void amplifierDependenceCountsTopBuildsWithBigMultipliers() {
        Report report = compute(
                ampBuild(1000, 3.0, 1.0),   // 放大器堆
                ampBuild(900, 1.0, 3.0),    // 施法放大器堆
                plainBuild(200));           // 无放大器

        assertEquals(2.0 / 3.0, report.topAmplifierDependence(), 1e-9);
    }

    @Test
    void nonAmplifierDpsRatioShowsTheMonopolyGap() {
        Report report = compute(
                ampBuild(1000, 3.0, 1.0),
                plainBuild(200));

        assertEquals(0.2, report.nonAmplifierDpsRatio(), 1e-9,
                "非放大器构筑只有放大器堆 20% 的 DPS——垄断信号");
    }

    @Test
    void allPlainTopMeansNoDependenceAndFullRatio() {
        Report report = compute(
                plainBuild(300),
                plainBuild(250));

        assertEquals(0.0, report.topAmplifierDependence(), 1e-9);
        assertEquals(1.0, report.nonAmplifierDpsRatio(), 1e-9);
    }

    @Test
    void emptyTopKeepsNeutralValues() {
        Report report = HealthMetrics.compute(100,
                List.of(), List.of(), List.of(), List.of(), List.of(1.0),
                HealthMetrics.AmplifierAggregates.NONE);

        assertEquals(0.0, report.topAmplifierDependence(), 1e-9);
        assertEquals(1.0, report.nonAmplifierDpsRatio(), 1e-9);
    }

    // ==================== 工具 ====================

    private static Report compute(BuildEntry... entries) {
        // totalBuilds 传大值:topCount = min(entries, TOP_BUILDS),否则 ×TOP_PERCENT 会把
        // 3 个构筑的 topCount 压成 1。
        return HealthMetrics.compute(100000,
                java.util.Arrays.asList(entries), java.util.Arrays.asList(entries),
                List.of(), List.of(), List.of(1.0),
                HealthMetrics.AmplifierAggregates.NONE);
    }

    private static BuildEntry ampBuild(double dps, double attackMult, double castMult) {
        return new BuildEntry(List.of(), new BuildStats(dps, 0, 0, dps, dps, 1,
                30, 0, 0, 0, false, 1, Set.of(), "sig",
                new AmplifierStats(attackMult, castMult, 3, false), 1.0, 1.0));
    }

    private static BuildEntry plainBuild(double dps) {
        return new BuildEntry(List.of(), new BuildStats(dps, 0, 0, dps, dps, 1,
                30, 0, 0, 0, false, 1, Set.of(), "sig",
                AmplifierStats.NONE, 1.0, 1.0));
    }
}
