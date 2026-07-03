package com.arsenalgraft.rift;

import com.arsenalgraft.client.rift.RiftBacklashVisualValidation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftBacklashVisualValidationTest {
    @Test
    void freshCriticalCoverageRequiresExpectedPhaseAndMobCount() {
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
    void freshCoverageExpiresByGameTimeAge() {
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
    void requiredAutoShotModifierCoverageNeedsThreeRouteModifiers() {
        RiftBacklashVisualValidation validation = new RiftBacklashVisualValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.CRITICAL, 4, 300L);
        validation.record(RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.CRITICAL, 4, 301L);

        assertFalse(validation.hasRequiredAutoShotModifierCoverage(302L, 20, 4));
        assertTrue(validation.missingRequiredAutoShotModifierCoverage(302L, 20, 4)
                .contains("side=BIO missing"));

        validation.record(RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.CRITICAL, 4, 302L);
        assertTrue(validation.hasRequiredAutoShotModifierCoverage(303L, 20, 4));
        assertEquals("none", validation.missingRequiredAutoShotModifierCoverage(303L, 20, 4));
        assertTrue(validation.summary(303L).contains("BIO=CRITICAL/4"));
    }
}
