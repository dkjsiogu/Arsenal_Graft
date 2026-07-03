package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftExtractionStageVisualValidationTest {
    @Test
    void freshCoverageRequiresAllNearExtractionStages() {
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
    void descriptionReportsMissingStageCounts() {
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
    void summaryListsEachVisualSide() {
        RiftExtractionStageVisualValidation validation = new RiftExtractionStageVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.CRITICAL,
                1, 2, 3, 8, 60L);

        String summary = validation.summary(63L);

        assertTrue(summary.contains("BIO{CRITICAL marked=1 stripping=2 depleted=3 flow=8@3}"));
        assertTrue(summary.contains("MECHANICAL=missing"));
    }
}
