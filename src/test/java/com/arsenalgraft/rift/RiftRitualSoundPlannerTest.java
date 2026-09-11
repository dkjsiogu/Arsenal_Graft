package com.arsenalgraft.rift;

import com.arsenalgraft.client.rift.RiftRitualSoundPlanner;
import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Cue;
import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Layer;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRitualSoundPlannerTest {
    @Test
    void highExtractionUsesFasterRhythmThanLowExtraction() {
        int low = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.20F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.MECHANICAL);
        int high = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.92F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.MECHANICAL);

        assertTrue(high < low);
    }

    @Test
    void routeSidesKeepDistinctRhythmsAndPitches() {
        int mechanical = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.60F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.MECHANICAL);
        int magic = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.60F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.MAGIC);
        int bio = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.60F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.FLESH);
        int hybrid = RiftRitualSoundPlanner.extractionIntervalTicks(
                0.60F, RiftRitualPhase.RUNNING, RiftRitualRoute.VisualSide.MECHANICAL);

        assertNotEquals(mechanical, magic);
        assertNotEquals(mechanical, bio);
        assertNotEquals(magic, hybrid);

        RiftRitualSoundPlanner planner = new RiftRitualSoundPlanner();
        float mechanicalPitch = extractionPitch(planner.plan(0L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING, 0.60F, 0.20F, 0.90F, 0.90F, 3)));
        planner.reset();
        float magicPitch = extractionPitch(planner.plan(0L, state(RiftRitualRoute.MAGIC,
                RiftRitualPhase.RUNNING, 0.60F, 0.20F, 0.90F, 0.90F, 3)));

        assertNotEquals(mechanicalPitch, magicPitch);
    }

    @Test
    void runningStateProducesAmbientAndExtractionLayers() {
        RiftRitualSoundPlanner planner = new RiftRitualSoundPlanner();

        List<Cue> cues = planner.plan(0L, state(RiftRitualRoute.FLESH,
                RiftRitualPhase.RUNNING, 0.46F, 0.35F, 0.45F, 0.90F, 3));

        assertTrue(hasLayer(cues, Layer.AMBIENT));
        assertTrue(hasLayer(cues, Layer.EXTRACTION));
        assertEquals(RiftRitualRoute.VisualSide.FLESH, cues.getFirst().side());
    }

    @Test
    void openVesselLowersExtractionLayerVolume() {
        RiftRitualSoundPlanner planner = new RiftRitualSoundPlanner();
        float closed = extractionVolume(planner.plan(0L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING, 0.62F, 0.35F, 0.62F, 0.0F, 0.90F, 4)));
        planner.reset();
        float open = extractionVolume(planner.plan(0L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING, 0.62F, 0.35F, 0.62F, 1.0F, 0.90F, 12)));

        assertTrue(open < closed * 0.70F);
    }

    @Test
    void criticalDropTriggersAltarHitDangerAndSoftFullCue() {
        RiftRitualSoundPlanner planner = new RiftRitualSoundPlanner();
        planner.plan(0L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.RUNNING, 0.48F, 0.55F, 0.70F, 0.91F, 4));

        List<Cue> cues = planner.plan(12L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL, 0.94F, 0.90F, 0.94F, 0.38F, 12));

        assertTrue(hasLayer(cues, Layer.ALTAR_HIT));
        assertTrue(hasLayer(cues, Layer.CRITICAL));
        assertTrue(hasLayer(cues, Layer.VESSEL_FULL));
        assertTrue(cues.stream().filter(cue -> cue.layer() == Layer.CRITICAL).findFirst().orElseThrow().distorted());
        Cue fullCue = cues.stream().filter(cue -> cue.layer() == Layer.VESSEL_FULL).findFirst().orElseThrow();
        assertTrue(fullCue.volume() < 0.55F);
        assertFalse(fullCue.distorted());
    }

    @Test
    void interruptedPhaseTriggersEmergencyStopOnce() {
        RiftRitualSoundPlanner planner = new RiftRitualSoundPlanner();
        planner.plan(0L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL, 0.94F, 0.90F, 0.94F, 0.42F, 12));

        List<Cue> cues = planner.plan(12L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.INTERRUPTED, 0.0F, 0.48F, 0.35F, 0.14F, 5));

        assertTrue(hasLayer(cues, Layer.EMERGENCY_STOP));
        assertTrue(hasLayer(cues, Layer.ALTAR_HIT));
        Cue emergency = cues.stream()
                .filter(cue -> cue.layer() == Layer.EMERGENCY_STOP)
                .findFirst()
                .orElseThrow();
        assertTrue(emergency.distorted());
        assertTrue(emergency.pitch() < 0.55F);

        List<Cue> repeated = planner.plan(13L, state(RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.INTERRUPTED, 0.0F, 0.48F, 0.35F, 0.14F, 5));

        assertFalse(hasLayer(repeated, Layer.EMERGENCY_STOP));
        assertFalse(hasLayer(repeated, Layer.ALTAR_HIT));
    }

    private static RiftRitualVisualState state(RiftRitualRoute route, RiftRitualPhase phase,
                                               float extractionRate, float dimensionDepletion,
                                               float vesselFill, float altarIntegrity,
                                               int backlashThreat) {
        return state(route, phase, extractionRate, dimensionDepletion, vesselFill, 0.0F,
                altarIntegrity, backlashThreat);
    }

    private static RiftRitualVisualState state(RiftRitualRoute route, RiftRitualPhase phase,
                                               float extractionRate, float dimensionDepletion,
                                               float vesselFill, float vesselExposure,
                                               float altarIntegrity, int backlashThreat) {
        return new RiftRitualVisualState(
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                route,
                phase,
                extractionRate,
                dimensionDepletion,
                vesselFill,
                vesselExposure,
                0.0F,
                altarIntegrity,
                backlashThreat,
                2,
                route.primaryColor(),
                route.accentColor()
        );
    }

    private static boolean hasLayer(List<Cue> cues, Layer layer) {
        return cues.stream().anyMatch(cue -> cue.layer() == layer);
    }

    private static float extractionPitch(List<Cue> cues) {
        return cues.stream()
                .filter(cue -> cue.layer() == Layer.EXTRACTION)
                .findFirst()
                .orElseThrow()
                .pitch();
    }

    private static float extractionVolume(List<Cue> cues) {
        return cues.stream()
                .filter(cue -> cue.layer() == Layer.EXTRACTION)
                .findFirst()
                .orElseThrow()
                .volume();
    }
}
