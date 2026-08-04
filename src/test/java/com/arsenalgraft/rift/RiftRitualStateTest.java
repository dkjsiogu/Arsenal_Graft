package com.arsenalgraft.rift;

import com.arsenalgraft.client.rift.RiftRitualVisualState;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRitualStateTest {
    @Test
    void stateClampsUntrustedSyncValues() {
        RiftRitualState state = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"),
                RiftRitualRoute.HYBRID,
                RiftRitualPhase.CRITICAL,
                50000,
                1.5F,
                -0.25F,
                Float.NaN,
                1.4F,
                2.0F,
                2.0F,
                120,
                120,
                120,
                -3,
                new RiftRitualStructure(200, 99, 99, 99, 99, 99, 99, 99)
        );

        assertEquals(1.0F, state.extractionRate());
        assertEquals(24000, state.phaseTicks());
        assertEquals(0.0F, state.dimensionDepletion());
        assertEquals(0.0F, state.vesselFill());
        assertEquals(1.0F, state.vesselExposure());
        assertEquals(1.0F, state.governorStability());
        assertEquals(1.0F, state.altarIntegrity());
        assertEquals(80, state.altarHitTicks());
        assertEquals(80, state.maintenanceTicks());
        assertEquals(99, state.backlashThreat());
        assertEquals(0, state.deployedHosts());
        assertEquals(81, state.structure().footprintBlocks());
        assertEquals(32, state.structure().connectedNodes());
        assertEquals(8, state.structure().pipelineNodes());
        assertTrue(state.visible());
    }

    @Test
    void inactiveStateIsNotVisible() {
        RiftRitualState state = RiftRitualState.inactive(RiftRitualState.OVERWORLD);

        assertFalse(state.visible());
        assertEquals(RiftRitualPhase.INACTIVE, state.phase());
    }

    @Test
    void routeMappingKeepsSurvivalAndHeterograftOnBioSide() {
        assertEquals(RiftRitualRoute.VisualSide.BIO, RiftRitualRoute.SURVIVAL.visualSide());
        assertEquals(RiftRitualRoute.VisualSide.BIO, RiftRitualRoute.HETEROGRAFT.visualSide());
        assertEquals(RiftRitualRoute.MECHANICAL, RiftRitualRoute.fromId("unknown"));
    }

    @Test
    void depletionBandsMatchHudLanguageBoundaries() {
        assertEquals(RiftRitualVisualState.DepletionBand.LOW,
                RiftRitualVisualState.depletionBand(0.24F));
        assertEquals(RiftRitualVisualState.DepletionBand.MEDIUM,
                RiftRitualVisualState.depletionBand(0.25F));
        assertEquals(RiftRitualVisualState.DepletionBand.HIGH,
                RiftRitualVisualState.depletionBand(0.55F));
        assertEquals(RiftRitualVisualState.DepletionBand.BARREN,
                RiftRitualVisualState.depletionBand(0.85F));
    }

    @Test
    void phaseChangesUseHalfToOneAndHalfSecondVisualTransition() {
        RiftRitualState inactive = RiftRitualState.inactive(RiftRitualState.OVERWORLD);
        RiftRitualState running = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.RUNNING,
                0.48F, 0.25F, 0.40F, 0.88F, 4, 2);

        int duration = RiftRitualVisualState.transitionDurationTicks(inactive, running);
        assertTrue(duration >= 10 && duration <= 30);

        RiftRitualVisualState firstFrame = RiftRitualVisualState.interpolate(inactive, running, 0.0F, duration);
        assertEquals(0.0F, firstFrame.transitionProgress());
        assertEquals(RiftRitualPhase.INACTIVE, firstFrame.previousPhase());
        assertEquals(RiftRitualPhase.RUNNING, firstFrame.phase());
        assertTrue(firstFrame.extractionRate() < running.extractionRate());
        assertTrue(firstFrame.activityLevel() < 0.05F);

        RiftRitualVisualState middle = RiftRitualVisualState.interpolate(inactive, running,
                duration * 0.5F, duration);
        assertTrue(middle.extractionRate() > inactive.extractionRate());
        assertTrue(middle.extractionRate() < running.extractionRate());
        assertTrue(middle.activityLevel() > 0.45F && middle.activityLevel() < 0.55F);

        RiftRitualVisualState settled = RiftRitualVisualState.interpolate(inactive, running,
                duration + 2.0F, duration);
        assertEquals(1.0F, settled.transitionProgress());
        assertEquals(running.extractionRate(), settled.extractionRate());
        assertEquals(running.vesselFill(), settled.vesselFill());
        assertEquals(1.0F, settled.activityLevel());
    }

    @Test
    void numericSyncsAreSmoothedWithoutRestartingLongPhaseTransition() {
        RiftRitualState oldRunning = state(RiftRitualRoute.MAGIC, RiftRitualPhase.RUNNING,
                0.42F, 0.20F, 0.30F, 0.90F, 3, 1);
        RiftRitualState newRunning = state(RiftRitualRoute.MAGIC, RiftRitualPhase.RUNNING,
                0.58F, 0.34F, 0.52F, 0.86F, 5, 1);

        int duration = RiftRitualVisualState.transitionDurationTicks(oldRunning, newRunning);
        assertEquals(10, duration);

        RiftRitualVisualState halfway = RiftRitualVisualState.interpolate(oldRunning, newRunning, 5.0F, duration);
        assertEquals(RiftRitualPhase.RUNNING, halfway.phase());
        assertEquals(RiftRitualPhase.RUNNING, halfway.previousPhase());
        assertTrue(halfway.extractionRate() > oldRunning.extractionRate());
        assertTrue(halfway.extractionRate() < newRunning.extractionRate());
        assertEquals(1.0F, halfway.activityLevel());
    }

    @Test
    void interruptedPhaseKeepsAllowedHardCut() {
        RiftRitualState critical = state(RiftRitualRoute.HYBRID, RiftRitualPhase.CRITICAL,
                0.96F, 0.91F, 0.94F, 0.36F, 12, 3);
        RiftRitualState interrupted = state(RiftRitualRoute.HYBRID, RiftRitualPhase.INTERRUPTED,
                0.0F, 0.48F, 0.35F, 0.14F, 5, 0);

        int duration = RiftRitualVisualState.transitionDurationTicks(critical, interrupted);
        assertEquals(0, duration);

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(critical, interrupted, 0.0F, duration);
        assertEquals(1.0F, visual.transitionProgress());
        assertEquals(RiftRitualPhase.INTERRUPTED, visual.phase());
        assertEquals(interrupted.extractionRate(), visual.extractionRate());
        assertEquals(interrupted.altarIntegrity(), visual.altarIntegrity());
    }

    @Test
    void routeChangesCarryPreviousRouteForBridgeRendering() {
        RiftRitualState mechanical = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.RUNNING,
                0.48F, 0.25F, 0.42F, 0.88F, 3, 2);
        RiftRitualState magic = state(RiftRitualRoute.MAGIC, RiftRitualPhase.RUNNING,
                0.48F, 0.25F, 0.42F, 0.88F, 3, 1);

        int duration = RiftRitualVisualState.transitionDurationTicks(mechanical, magic);
        assertTrue(duration >= 10 && duration <= 30);

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(mechanical, magic,
                duration * 0.25F, duration);
        assertEquals(RiftRitualRoute.MECHANICAL, visual.previousRoute());
        assertEquals(RiftRitualRoute.MAGIC, visual.route());
        assertTrue(visual.transitioning());
        assertNotEquals(mechanical.routeColor(), visual.primaryColor());
        assertNotEquals(magic.routeColor(), visual.primaryColor());
    }

    @Test
    void backlashPressureInterruptsAfterRepeatedCriticalAltarHits() {
        float damage = 0.0F;

        damage = RiftRitualRuntime.applyBacklashDamage(damage, RiftRitualPhase.CRITICAL, 4);
        assertFalse(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.CRITICAL, damage));

        damage = RiftRitualRuntime.applyBacklashDamage(damage, RiftRitualPhase.CRITICAL, 4);
        assertFalse(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.CRITICAL, damage));

        damage = RiftRitualRuntime.applyBacklashDamage(damage, RiftRitualPhase.CRITICAL, 4);
        assertTrue(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.CRITICAL, damage));
    }

    @Test
    void interruptedBacklashKeepsCollapsePressureForScreenshotWindow() {
        assertTrue(RiftRitualRuntime.preservesInterruptedCollapsePressure(RiftRitualPhase.INTERRUPTED, 12));
        assertFalse(RiftRitualRuntime.preservesInterruptedCollapsePressure(RiftRitualPhase.INTERRUPTED, 0));
        assertFalse(RiftRitualRuntime.preservesInterruptedCollapsePressure(RiftRitualPhase.RETURNING, 12));
        assertEquals(19, RiftRitualRuntime.boostedThreat(5, 4, 12));
    }

    @Test
    void altarHitPulseStaysAuthoritativeDuringVisualSync() {
        RiftRitualState oldState = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.CRITICAL,
                0.91F, 0.82F, 0.94F, 0.42F, 12, 0);
        RiftRitualState hitState = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL,
                0.91F,
                0.82F,
                0.94F,
                0.0F,
                0.0F,
                0.32F,
                34,
                24,
                0
        );

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(oldState, hitState, 1.0F,
                RiftRitualVisualState.transitionDurationTicks(oldState, hitState));

        assertEquals(34, visual.altarHitTicks());
        assertEquals(34, visual.asRitualState().altarHitTicks());
        assertTrue(visual.visible());
    }

    @Test
    void maintenancePulseStaysAuthoritativeDuringVisualSync() {
        RiftRitualState oldState = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.INTERRUPTED,
                0.0F, 0.48F, 0.35F, 0.12F, 20, 0);
        RiftRitualState maintained = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING,
                0.46F,
                0.22F,
                0.25F,
                0.0F,
                0.0F,
                0.82F,
                0,
                44,
                3,
                0
        );

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(oldState, maintained, 1.0F,
                RiftRitualVisualState.transitionDurationTicks(oldState, maintained));

        assertEquals(44, visual.maintenanceTicks());
        assertEquals(44, visual.asRitualState().maintenanceTicks());
        assertTrue(visual.visible());
    }

    @Test
    void phaseTicksStayAuthoritativeDuringVisualSync() {
        RiftRitualState oldState = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.RUNNING,
                0.42F, 0.20F, 0.30F, 0.90F, 3, 0);
        RiftRitualState nextState = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING,
                37,
                0.48F,
                0.24F,
                0.36F,
                0.0F,
                0.0F,
                0.88F,
                0,
                0,
                4,
                0
        );

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(oldState, nextState, 1.0F,
                RiftRitualVisualState.transitionDurationTicks(oldState, nextState));

        assertEquals(37, visual.phaseTicks());
        assertEquals(37, visual.asRitualState().phaseTicks());
    }

    @Test
    void structureSnapshotDefinesCompleteStronghold() {
        RiftRitualStructure complete = new RiftRitualStructure(25, 13, 1, 4, 4, 2, 1, 1);
        RiftRitualStructure missingBoundary = new RiftRitualStructure(25, 12, 1, 4, 3, 2, 1, 1);

        assertTrue(complete.completeStronghold());
        assertFalse(missingBoundary.completeStronghold());
        assertTrue(complete.hasAnyNodes());
    }

    @Test
    void structureSnapshotStaysAuthoritativeDuringVisualSync() {
        RiftRitualState oldState = state(RiftRitualRoute.MECHANICAL, RiftRitualPhase.RUNNING,
                0.42F, 0.20F, 0.30F, 0.90F, 3, 0);
        RiftRitualStructure structure = new RiftRitualStructure(25, 13, 1, 4, 4, 2, 1, 1);
        RiftRitualState structured = new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING,
                42,
                0.48F,
                0.24F,
                0.36F,
                0.0F,
                0.0F,
                0.88F,
                0,
                0,
                4,
                0,
                structure
        );

        RiftRitualVisualState visual = RiftRitualVisualState.interpolate(oldState, structured, 1.0F,
                RiftRitualVisualState.transitionDurationTicks(oldState, structured));

        assertEquals(structure, visual.structure());
        assertEquals(structure, visual.asRitualState().structure());
    }

    @Test
    void maintenanceRepairsBacklashDamageBelowInterruptThreshold() {
        float damaged = RiftRitualRuntime.applyBacklashDamage(0.55F, RiftRitualPhase.CRITICAL, 4);
        assertTrue(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.CRITICAL, damaged));

        float repaired = RiftRitualRuntime.maintainedDamage(damaged);

        assertFalse(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.RUNNING, repaired));
        assertTrue(repaired < damaged);
    }

    @Test
    void stabilizerRepairReducesDamageButKeepsExistingMaintenanceSeparate() {
        float damaged = RiftRitualRuntime.applyBacklashDamage(0.50F, RiftRitualPhase.CRITICAL, 4);

        float stabilized = RiftRitualRuntime.stabilizedDamage(damaged);

        assertTrue(stabilized < damaged);
        assertTrue(stabilized > RiftRitualRuntime.maintainedDamage(damaged));
    }

    @Test
    void deployedHostsReflectScannedWorldBodiesInsteadOfRouteDefaults() {
        int ample = 32;
        assertEquals(0, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.INACTIVE, 3, ample));
        assertEquals(0, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.RUNNING, -2, ample));
        assertEquals(0, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.CRITICAL, 0, ample));
        assertEquals(3, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.CRITICAL, 3, ample));
        assertEquals(3, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.INTERRUPTED, 3, ample));
        assertEquals(32, RiftRitualRuntime.effectiveDeployedHosts(RiftRitualPhase.RETURNING, 40, ample));
    }

    /**
     * 部署点容量:标准两座(容量 4)不该卡住验收场景的 3 名宿主,
     * 一座不够时多出来的宿主不计入据点,完全没有部署点则宿主不接入链路。
     */
    @Test
    void hostCapacityGatesIntegratedBodies() {
        assertEquals(3, RiftRitualRuntime.effectiveDeployedHosts(
                RiftRitualPhase.RUNNING, 3, structure(2).hostCapacity()));
        assertEquals(2, RiftRitualRuntime.effectiveDeployedHosts(
                RiftRitualPhase.RUNNING, 5, structure(1).hostCapacity()));
        assertEquals(0, RiftRitualRuntime.effectiveDeployedHosts(
                RiftRitualPhase.RUNNING, 5, structure(0).hostCapacity()));
    }

    private static RiftRitualStructure structure(int hostNodes) {
        return new RiftRitualStructure(25, 13, 1, 4, 4, hostNodes, 1, 1);
    }

    @Test
    void backlashDamageIgnoresNonExtractingPhases() {
        assertFalse(RiftRitualRuntime.acceptsBacklashDamage(RiftRitualPhase.INTERRUPTED));
        assertFalse(RiftRitualRuntime.acceptsBacklashDamage(RiftRitualPhase.RETURNING));
        assertEquals(0.24F,
                RiftRitualRuntime.applyBacklashDamage(0.24F, RiftRitualPhase.RETURNING, 4),
                0.0001F);
    }

    @Test
    void blockExtractionTargetsScaleWithRitualPressure() {
        assertFalse(RiftRitualBlockExtraction.extractsBlocks(RiftRitualPhase.PRIMING));
        assertEquals(4, RiftRitualBlockExtraction.targetCount(RiftRitualPhase.RUNNING));
        assertEquals(5, RiftRitualBlockExtraction.targetCount(RiftRitualPhase.STRAINED));
        assertEquals(6, RiftRitualBlockExtraction.targetCount(RiftRitualPhase.CRITICAL));
    }

    @Test
    void blockExtractionUsesStaggeredMarkStripDepleteStages() {
        assertEquals(0, RiftRitualBlockExtraction.startTick(0));
        assertTrue(RiftRitualBlockExtraction.startTick(2) > RiftRitualBlockExtraction.startTick(1));
        assertEquals(RiftRitualBlockExtraction.ExtractionStage.MARKED,
                RiftRitualBlockExtraction.stageAt(RiftRitualBlockExtraction.MARK_TICKS - 1, false));
        assertEquals(RiftRitualBlockExtraction.ExtractionStage.STRIPPING,
                RiftRitualBlockExtraction.stageAt(RiftRitualBlockExtraction.MARK_TICKS, false));
        assertEquals(RiftRitualBlockExtraction.ExtractionStage.DEPLETED,
                RiftRitualBlockExtraction.stageAt(RiftRitualBlockExtraction.STRIP_TICKS, true));
    }

    private static RiftRitualState state(RiftRitualRoute route, RiftRitualPhase phase,
                                         float extractionRate, float dimensionDepletion,
                                         float vesselFill, float altarIntegrity,
                                         int backlashThreat, int deployedHosts) {
        return new RiftRitualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                route,
                phase,
                extractionRate,
                dimensionDepletion,
                vesselFill,
                0.0F,
                0.0F,
                altarIntegrity,
                backlashThreat,
                deployedHosts
        );
    }
}
