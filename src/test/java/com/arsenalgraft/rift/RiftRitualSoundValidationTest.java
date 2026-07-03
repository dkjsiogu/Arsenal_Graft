package com.arsenalgraft.rift;

import com.arsenalgraft.client.rift.RiftRitualSoundPlanner;
import com.arsenalgraft.client.rift.RiftRitualSoundValidation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRitualSoundValidationTest {
    @Test
    void missingLayersAndSidesAreReportedForAutoShotCoverage() {
        RiftRitualSoundValidation validation = new RiftRitualSoundValidation();
        validation.record(cue(RiftRitualSoundPlanner.Layer.AMBIENT, RiftRitualRoute.VisualSide.MECHANICAL));

        assertFalse(validation.hasRequiredAutoShotCoverage());
        assertTrue(validation.missingAutoShotCoverage().contains("layer=EXTRACTION"));
        assertTrue(validation.missingAutoShotCoverage().contains("side=MAGIC"));
        assertEquals(1, validation.layerCount(RiftRitualSoundPlanner.Layer.AMBIENT));
        assertEquals(1, validation.sideCount(RiftRitualRoute.VisualSide.MECHANICAL));
    }

    @Test
    void allSoundLayersAndVisualSidesSatisfyAutoShotCoverage() {
        RiftRitualSoundValidation validation = new RiftRitualSoundValidation();
        validation.record(cue(RiftRitualSoundPlanner.Layer.AMBIENT, RiftRitualRoute.VisualSide.MECHANICAL));
        validation.record(cue(RiftRitualSoundPlanner.Layer.EXTRACTION, RiftRitualRoute.VisualSide.MAGIC));
        validation.record(cue(RiftRitualSoundPlanner.Layer.ALTAR_HIT, RiftRitualRoute.VisualSide.BIO));
        validation.record(cue(RiftRitualSoundPlanner.Layer.EMERGENCY_STOP, RiftRitualRoute.VisualSide.HYBRID));
        validation.record(cue(RiftRitualSoundPlanner.Layer.CRITICAL, RiftRitualRoute.VisualSide.MECHANICAL));
        validation.record(cue(RiftRitualSoundPlanner.Layer.VESSEL_FULL, RiftRitualRoute.VisualSide.MAGIC));

        assertTrue(validation.hasRequiredAutoShotCoverage());
        assertEquals("none", validation.missingAutoShotCoverage());
        assertTrue(validation.summary().contains("VESSEL_FULL=1"));
        assertTrue(validation.summary().contains("HYBRID=1"));
    }

    private static RiftRitualSoundPlanner.Cue cue(RiftRitualSoundPlanner.Layer layer,
                                                 RiftRitualRoute.VisualSide side) {
        return new RiftRitualSoundPlanner.Cue(layer, side, 0L, 12, 0.50F, 1.0F, false);
    }
}
