package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftEnvironmentVisualValidationTest {
    @Test
    void freshCoverageRequiresPhaseCountsAndAge() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 100L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.RETURNING,
                4, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL,
                5, 8, 0, 0, 110L, 12));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.CRITICAL,
                4, 8, 0, 0, 113L, 12));
    }

    @Test
    void returningCoverageTracksSeedsAndRestorationBands() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.RETURNING,
                0, 0, 9, 4, 200L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.HYBRID, RiftRitualPhase.RETURNING,
                0, 0, 8, 3, 204L, 10));

        String summary = validation.summary(204L);
        assertTrue(summary.contains("HYBRID{RETURNING tint=0 far=0 seeds=9 restore=4@4}"));
        assertTrue(summary.contains("MECHANICAL=missing"));
    }

    @Test
    void descriptionReportsMissingMetrics() {
        RiftEnvironmentVisualValidation validation = new RiftEnvironmentVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.CRITICAL,
                3, 4, 0, 0, 40L);

        String description = validation.describeFresh(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.CRITICAL, 4, 8, 0, 0, 45L, 20);

        assertTrue(description.contains("tintBands=3"));
        assertTrue(description.contains("minTintBands=4"));
        assertTrue(description.contains("farGlints=4"));
        assertTrue(description.contains("minFarGlints=8"));
    }
}
