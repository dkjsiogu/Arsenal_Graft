package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftVisualCoverageValidationTest {
    @Test
    void freshCoverageRequiresLayerSidePhaseFeatureCountAndAge() {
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
    void descriptionNamesMissingAndStaleCoverage() {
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
    void summaryKeepsSeparateLayersAndSides() {
        RiftVisualCoverageValidation validation = new RiftVisualCoverageValidation();
        validation.record(RiftVisualCoverageValidation.Layer.ALTAR,
                RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING, 5, 200L);
        validation.record(RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, 208L);
        validation.record(RiftVisualCoverageValidation.Layer.VESSEL,
                RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.CRITICAL, 4, 205L);
        validation.record(RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, 209L);

        String summary = validation.summary(210L);

        assertTrue(summary.contains("ALTAR{MAGIC=RUNNING/5@10}"));
        assertTrue(summary.contains("ALTAR_IMPACT{MECHANICAL=CRITICAL/10@2}"));
        assertTrue(validation.hasFresh(RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 10, 210L, 20));
        assertTrue(summary.contains("VESSEL{BIO=CRITICAL/4@5}"));
        assertTrue(summary.contains("MAINTENANCE_RECONNECT{MECHANICAL=RUNNING/10@1}"));
        assertTrue(validation.hasFresh(RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT,
                RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.RUNNING, 10, 210L, 20));
        assertTrue(summary.contains("EXTRACTION_MEDIUM=missing"));
    }
}
