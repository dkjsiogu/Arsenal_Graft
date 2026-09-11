package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AutoShot 验收账本验证的**共享主场**。
 *
 * <p>取代七个结构同构的专属测试类(RiftEnvironmentVisualValidationTest /
 * RiftExtractionStageVisualValidationTest / RiftHostRelayVisualValidationTest /
 * RiftHostTacticalVisualValidationTest / RiftVisualCoverageValidationTest /
 * RiftRitualSoundValidationTest / RiftBacklashVisualValidationTest):
 * 每个生产验证类配一个 50 行专属测试类的模式,样板重复且随 AutoShot 场景增长线性膨胀。
 * 新验收账本类的测试默认加在这里(见 TestGrowthPolicyTest)。</p>
 *
 * <p>合并时把"精确格式字符串镜像"断言(如 {@code summary.contains("MECHANICAL{RETURNING ...}")})
 * 放宽为字段片段断言——hasFresh 已覆盖行为,summary 的精确格式不是契约。</p>
 */
class RiftAutoShotValidationTest {

    // =====================================================================
    // RiftEnvironmentVisualValidation:阶段/计数/时效门控
    // =====================================================================

    @Test
    void environmentFreshCoverageRequiresPhaseCountsAndAge() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 100L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RETURNING,
                4, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL,
                5, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 113L, 12));
    }

    @Test
    void environmentReturningCoverageTracksSeedsAndRestorationBands() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RETURNING,
                0, 0, 9, 4, 200L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RETURNING,
                0, 0, 8, 3, 204L, 10));

        String summary = validation.summary(204L);
        assertTrue(summary.contains("MECHANICAL"), "summary 应列出已记录侧");
        assertTrue(summary.contains("seeds=9"), "summary 应含恢复种子计数");
        assertTrue(summary.contains("restore=4"), "summary 应含恢复带计数");
        assertTrue(summary.contains("MAGIC=missing"), "未记录侧应标 missing");
    }

    @Test
    void environmentDescriptionReportsMissingMetrics() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.FLESH, RiftRitualPhase.CRITICAL,
                3, 4, 0, 0, 40L);

        String description = validation.describeFresh(RiftRitualRoute.VisualSide.FLESH,
                RiftRitualPhase.CRITICAL, 4, 8, 0, 0, 45L, 20);

        assertTrue(description.contains("tintBands=3"));
        assertTrue(description.contains("minTintBands=4"));
        assertTrue(description.contains("farGlints=4"));
        assertTrue(description.contains("minFarGlints=8"));
    }

    // =====================================================================
    // RiftExtractionStageVisualValidation:近抽取四阶段全量门控
    // =====================================================================

    @Test
    void extractionFreshCoverageRequiresAllNearExtractionStages() {
        RiftExtractionStageVisualValidation validation = new RiftExtractionStageVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING,
                2, 0, 1, 6, 100L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 1, 1, 1, 6, 101L, 10));

        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING,
                2, 2, 1, 6, 105L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 1, 1, 1, 6, 115L, 10));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 1, 1, 1, 6, 116L, 10));
    }

    @Test
    void extractionDescriptionReportsMissingStageCounts() {
        RiftExtractionStageVisualValidation validation = new RiftExtractionStageVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING,
                1, 0, 0, 4, 40L);

        String description = validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 1, 1, 1, 6, 44L, 20);

        assertTrue(description.contains("stripping=0"));
        assertTrue(description.contains("minStripping=1"));
        assertTrue(description.contains("depleted=0"));
        assertTrue(description.contains("flowFeatures=4"));
    }

    @Test
    void extractionSummaryListsEachVisualSide() {
        RiftExtractionStageVisualValidation validation = new RiftExtractionStageVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.FLESH, RiftRitualPhase.CRITICAL,
                1, 2, 3, 8, 60L);

        String summary = validation.summary(63L);

        assertTrue(summary.contains("FLESH"), "summary 应列出已记录侧");
        assertTrue(summary.contains("marked=1"), "summary 应含各阶段计数");
        assertTrue(summary.contains("flow=8"));
        assertTrue(summary.contains("MECHANICAL=missing"), "未记录侧应标 missing");
    }

    // =====================================================================
    // RiftHostRelayVisualValidation:中继脉冲计数与时效
    // =====================================================================

    @Test
    void relayFreshCoverageRequiresPulseFeatureCountAndAge() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(1, 10, 100L);

        assertFalse(validation.hasFresh(2, 10, 101L, 8));
        assertFalse(validation.hasFresh(1, 12, 101L, 8));
        assertTrue(validation.hasFresh(1, 10, 108L, 8));
        assertFalse(validation.hasFresh(1, 10, 109L, 8));
    }

    @Test
    void relaySameFrameRecordsAccumulateMultipleHostRelays() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(1, 8, 200L);
        validation.record(1, 7, 200L);

        assertTrue(validation.hasFresh(2, 15, 201L, 8));
        assertTrue(validation.summary(201L).contains("pulses=2"));
        assertTrue(validation.summary(201L).contains("features=15"));
    }

    @Test
    void relayNewerFrameReplacesOlderCoverage() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(2, 20, 300L);
        validation.record(1, 6, 301L);

        assertFalse(validation.hasFresh(2, 12, 302L, 8));
        assertTrue(validation.hasFresh(1, 6, 302L, 8));
        assertTrue(validation.describeFresh(2, 12, 302L, 8).contains("features=6"));
    }

    @Test
    void relayDescriptionNamesMissingCoverage() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();

        assertTrue(validation.describeFresh(1, 12, 10L, 8).contains("missing"));
        assertTrue(validation.summary(10L).contains("missing"));
    }

    // =====================================================================
    // RiftHostTacticalVisualValidation:宿主四维门控
    // =====================================================================

    @Test
    void tacticalFreshCoverageRequiresDeployedEngagedDamagedFeaturesAndAge() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(3, 1, 1, 0, 27, 100L);

        assertFalse(validation.hasFresh(3, 2, 1, 0, 27, 101L, 8));
        assertFalse(validation.hasFresh(3, 1, 1, 0, 28, 101L, 8));
        assertTrue(validation.hasFresh(3, 1, 1, 0, 27, 108L, 8));
        assertFalse(validation.hasFresh(3, 1, 1, 0, 27, 109L, 8));
    }

    @Test
    void tacticalSameFrameRecordsAccumulateMultipleHosts() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(1, 1, 0, 0, 10, 200L);
        validation.record(1, 1, 1, 0, 12, 200L);
        validation.record(1, 0, 0, 0, 8, 200L);

        assertTrue(validation.hasFresh(3, 2, 1, 0, 30, 201L, 8));
        assertTrue(validation.summary(201L).contains("deployed=3"));
        assertTrue(validation.summary(201L).contains("engaged=2"));
        assertTrue(validation.summary(201L).contains("damaged=1"));
    }

    @Test
    void tacticalMaintenanceCanBeRequiredWhenASceneProvidesIt() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(1, 1, 1, 1, 14, 300L);

        assertTrue(validation.hasFresh(1, 1, 1, 1, 14, 301L, 8));
        assertFalse(validation.hasFresh(1, 1, 1, 2, 14, 301L, 8));
        assertTrue(validation.describeFresh(1, 1, 1, 2, 14, 301L, 8).contains("maintenance=1"));
    }

    @Test
    void tacticalNewerFrameReplacesOlderCoverage() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(3, 3, 1, 0, 40, 400L);
        validation.record(1, 0, 0, 0, 8, 401L);

        assertFalse(validation.hasFresh(3, 2, 1, 0, 28, 402L, 8));
        assertTrue(validation.hasFresh(1, 0, 0, 0, 8, 402L, 8));
        assertTrue(validation.describeFresh(3, 2, 1, 0, 28, 402L, 8).contains("deployed=1"));
    }

    @Test
    void tacticalDescriptionNamesMissingCoverage() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();

        assertTrue(validation.describeFresh(3, 2, 1, 0, 28, 10L, 8).contains("missing"));
        assertTrue(validation.summary(10L).contains("missing"));
    }

    // =====================================================================
    // RiftVisualCoverageValidation:Layer×side×phase 三维门控
    // =====================================================================

    @Test
    void coverageFreshRequiresLayerSidePhaseFeatureCountAndAge() {
        RiftVisualCoverageValidation validation = new RiftVisualCoverageValidation();
        validation.record(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 4, 100L);

        assertFalse(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 4, 101L, 20));
        assertFalse(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 5, 101L, 20));
        assertFalse(validation.hasFresh(RiftVisualCoverageValidation.Layer.VESSEL,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 4, 101L, 20));

        validation.record(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 5, 110L);
        assertTrue(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 5, 130L, 20));
        assertFalse(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING, 5, 131L, 20));
    }

    @Test
    void coverageDescriptionNamesMissingAndStaleCoverage() {
        RiftVisualCoverageValidation validation = new RiftVisualCoverageValidation();

        assertTrue(validation.describeFresh(RiftVisualCoverageValidation.Layer.EXTRACTION_NEAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 6, 20L, 10)
                .contains("missing"));

        validation.record(RiftVisualCoverageValidation.Layer.EXTRACTION_NEAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 6, 20L);

        String description = validation.describeFresh(RiftVisualCoverageValidation.Layer.EXTRACTION_NEAR,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 6, 36L, 10);
        assertTrue(description.contains("age=16"));
        assertTrue(description.contains("features=6"));
    }

    @Test
    void coverageSummaryKeepsSeparateLayersAndSides() {
        RiftVisualCoverageValidation validation = new RiftVisualCoverageValidation();
        validation.record(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 5, 200L);
        validation.record(RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, 208L);
        validation.record(RiftVisualCoverageValidation.Layer.VESSEL,
                RiftRitualRoute.VisualSide.FLESH, RiftRitualPhase.CRITICAL, 4, 205L);
        validation.record(RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, 209L);

        String summary = validation.summary(210L);

        // 精确格式字符串改为字段片段:hasFresh 已覆盖门控行为,summary 格式不是契约。
        assertTrue(summary.contains("ALTAR") && summary.contains("RUNNING/5"), "summary 应含层/侧/阶段与计数");
        assertTrue(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, 210L, 20));
        assertTrue(summary.contains("VESSEL") && summary.contains("CRITICAL/4"));
        assertTrue(summary.contains("MAINTENANCE_RECONNECT"));
        assertTrue(validation.hasFresh(RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, 210L, 20));
        assertTrue(summary.contains("EXTRACTION_MEDIUM=missing"));
    }

    // =====================================================================
    // RiftRitualSoundValidation:声音层×视觉侧覆盖账本
    // =====================================================================

    @Test
    void soundMissingLayersAndSidesAreReportedForAutoShotCoverage() {
        RiftRitualSoundValidation validation = new RiftRitualSoundValidation();
        validation.record(cue(RiftRitualSoundPlanner.Layer.AMBIENT, RiftRitualRoute.VisualSide.MECHANICAL));

        assertFalse(validation.hasRequiredAutoShotCoverage());
        assertTrue(validation.missingAutoShotCoverage().contains("layer=EXTRACTION"));
        assertTrue(validation.missingAutoShotCoverage().contains("side=MAGIC"));
        assertEquals(1, validation.layerCount(RiftRitualSoundPlanner.Layer.AMBIENT));
        assertEquals(1, validation.sideCount(RiftRitualRoute.VisualSide.MECHANICAL));
    }

    @Test
    void soundAllLayersAndVisualSidesSatisfyAutoShotCoverage() {
        RiftRitualSoundValidation validation = new RiftRitualSoundValidation();
        validation.record(cue(RiftRitualSoundPlanner.Layer.AMBIENT, RiftRitualRoute.VisualSide.MECHANICAL));
        validation.record(cue(RiftRitualSoundPlanner.Layer.EXTRACTION, RiftRitualRoute.VisualSide.MAGIC));
        validation.record(cue(RiftRitualSoundPlanner.Layer.ALTAR_HIT, RiftRitualRoute.VisualSide.FLESH));
        validation.record(cue(RiftRitualSoundPlanner.Layer.EMERGENCY_STOP, RiftRitualRoute.VisualSide.MECHANICAL));
        validation.record(cue(RiftRitualSoundPlanner.Layer.CRITICAL, RiftRitualRoute.VisualSide.MECHANICAL));
        validation.record(cue(RiftRitualSoundPlanner.Layer.VESSEL_FULL, RiftRitualRoute.VisualSide.MAGIC));

        assertTrue(validation.hasRequiredAutoShotCoverage());
        assertEquals("none", validation.missingAutoShotCoverage());
        assertTrue(validation.summary().contains("VESSEL_FULL=1"));
        assertEquals(3, validation.sideCount(RiftRitualRoute.VisualSide.MECHANICAL));
    }

    // =====================================================================
    // RiftBacklashVisualValidation:反击阶段×怪物数覆盖账本
    // =====================================================================

    @Test
    void backlashFreshCriticalCoverageRequiresExpectedPhaseAndMobCount() {
        RiftBacklashVisualValidation validation = new RiftBacklashVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 4, 100L);

        assertFalse(validation.hasFreshCoverage(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.CRITICAL, 4, 104L, 20));
        assertTrue(validation.describeFreshCoverage(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.CRITICAL, 4, 104L, 20).contains("actualPhase=RUNNING"));

        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 3, 105L);
        assertFalse(validation.hasFreshCoverage(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.CRITICAL, 4, 106L, 20));

        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 4, 107L);
        assertTrue(validation.hasFreshCoverage(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.CRITICAL, 4, 108L, 20));
        assertEquals(4, validation.mobCount(RiftRitualRoute.VisualSide.MECHANICAL));
    }

    @Test
    void backlashFreshCoverageExpiresByGameTimeAge() {
        RiftBacklashVisualValidation validation = new RiftBacklashVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 4, 200L);

        assertTrue(validation.hasFreshCoverage(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.CRITICAL, 4, 220L, 20));
        assertFalse(validation.hasFreshCoverage(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.CRITICAL, 4, 221L, 20));
        assertTrue(validation.describeFreshCoverage(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.CRITICAL, 4, 221L, 20).contains("age=21"));
    }

    @Test
    void backlashRequiredAutoShotModifierCoverageNeedsThreeRouteModifiers() {
        RiftBacklashVisualValidation validation = new RiftBacklashVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 4, 300L);
        validation.record(RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 4, 301L);

        assertFalse(validation.hasRequiredAutoShotModifierCoverage(302L, 20, 4));
        assertTrue(validation.missingRequiredAutoShotModifierCoverage(302L, 20, 4)
                .contains("side=FLESH missing"));

        validation.record(RiftRitualRoute.VisualSide.FLESH, RiftRitualPhase.CRITICAL, 4, 302L);
        assertTrue(validation.hasRequiredAutoShotModifierCoverage(303L, 20, 4));
        assertEquals("none", validation.missingRequiredAutoShotModifierCoverage(303L, 20, 4));
        assertTrue(validation.summary(303L).contains("FLESH=CRITICAL/4"));
    }

    private static RiftRitualSoundPlanner.Cue cue(RiftRitualSoundPlanner.Layer layer,
                                                 RiftRitualRoute.VisualSide side) {
        return new RiftRitualSoundPlanner.Cue(layer, side, 0L, 12, 0.50F, 1.0F, false);
    }
}
