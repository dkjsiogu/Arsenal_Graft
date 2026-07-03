package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreScaleValidationTest {
    @Test
    void rejectsSmallCoreEvenWithManyFeatures() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                5.0F, 5.0F, 4.5F, layers(), 40, 1, 0.55F, 6, 0.10F, 100L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 101L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 101L, 20).contains("size=5.00x5.00x4.50"));
    }

    @Test
    void rejectsCoreWithoutUpperMiddleAndLowerPresence() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING,
                9.2F, 9.1F, 9.4F, 1, 40, 2, 0.40F, 8, 0.10F, 200L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 201L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 201L, 20).contains("requiredLayers=7"));
    }

    @Test
    void acceptsLargeLayeredEndgameCore() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING,
                9.3F, 9.0F, 9.2F, layers(), 18, 3, 0.48F, 8, 0.18F, 300L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 319L, 20));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 321L, 20));
    }

    @Test
    void globalDistinctSilhouetteCheckRejectsSameSignature() {
        RiftCoreScaleValidation.resetGlobal();
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), 18, 4,
                0.48F, 6, 0.18F, 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), 18, 4,
                0.40F, 8, 0.12F, 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), 18, 5,
                0.50F, 8, 0.20F, 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.HYBRID,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), 18, 6,
                0.42F, 6, 0.22F, 400L);

        assertThrows(IllegalStateException.class,
                () -> RiftCoreScaleValidation.requireDistinctGlobalSilhouettes(401L, 20));
    }

    @Test
    void rejectsLargeCoreWhenVesselIsHidden() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                9.2F, 9.2F, 9.2F, layers(), 24, 1, 0.12F, 6, 0.18F, 500L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 501L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 501L, 20).contains("minVessel=0.3"));
    }

    @Test
    void rejectsLargeCoreWhenSingleTowerDominates() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                9.2F, 9.2F, 9.2F, layers(), 24, 1, 0.46F, 6, 0.72F, 600L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 601L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 601L, 20).contains("maxMonolithRisk=0.44"));
    }

    private static int layers() {
        return (1 << 0) | (1 << 1) | (1 << 2);
    }
}
