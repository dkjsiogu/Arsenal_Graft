package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreScaleValidationTest {
    @Test
    void acceptsCompactCoreWhenEffectFidelityMetricsPass() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        record(validation, RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                5.0F, 5.0F, 4.5F, layers(), 1, 0.55F, 6, 0.10F, 100L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 101L, 20));
        String description = validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 101L, 20);
        assertTrue(description.contains("size=5.00x5.00x4.50"));
    }

    @Test
    void rejectsCoreWithoutUpperMiddleAndLowerPresence() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        record(validation, RiftRitualRoute.VisualSide.MAGIC, RiftRitualPhase.RUNNING,
                8.8F, 8.6F, 6.6F, 1, 2, 0.40F, 8, 0.10F, 200L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 201L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 201L, 20).contains("requiredLayers=7"));
    }

    @Test
    void acceptsLayeredEffectCompleteCore() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        record(validation, RiftRitualRoute.VisualSide.BIO, RiftRitualPhase.RUNNING,
                4.7F, 4.5F, 3.4F, layers(), 3, 0.48F, 8, 0.18F, 300L);

        assertTrue(validation.hasFresh(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 319L, 20));
        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 321L, 20));
    }

    @Test
    void globalDistinctSilhouetteCheckRejectsSameSignature() {
        RiftCoreScaleValidation.resetGlobal();
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), features(), 4,
                0.48F, 6, 0.18F, groups(), materials(), textures(),
                detailRatio(), rotatedRatio(), glowRatio(), dominantTextureRatio(), 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.MAGIC,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), features(), 4,
                0.40F, 8, 0.12F, groups(), materials(), textures(),
                detailRatio(), rotatedRatio(), glowRatio(), dominantTextureRatio(), 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.BIO,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), features(), 5,
                0.50F, 8, 0.20F, groups(), materials(), textures(),
                detailRatio(), rotatedRatio(), glowRatio(), dominantTextureRatio(), 400L);
        RiftCoreScaleValidation.recordGlobal(RiftRitualRoute.VisualSide.HYBRID,
                RiftRitualPhase.RUNNING, 9.2F, 9.2F, 9.2F, layers(), features(), 6,
                0.42F, 6, 0.22F, groups(), materials(), textures(),
                detailRatio(), rotatedRatio(), glowRatio(), dominantTextureRatio(), 400L);

        assertThrows(IllegalStateException.class,
                () -> RiftCoreScaleValidation.requireDistinctGlobalSilhouettes(401L, 20));
    }

    @Test
    void rejectsLargeCoreWhenVesselIsHidden() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        record(validation, RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                9.2F, 9.2F, 9.2F, layers(), 1, 0.12F, 6, 0.18F, 500L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 501L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 501L, 20).contains("minVessel=0.3"));
    }

    @Test
    void rejectsLargeCoreWhenSingleTowerDominates() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        record(validation, RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                9.2F, 9.2F, 9.2F, layers(), 1, 0.46F, 6, 0.72F, 600L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 601L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 601L, 20).contains("maxMonolithRisk=0.44"));
    }

    @Test
    void rejectsLargeCoreWhenFineDetailIsTooLow() {
        RiftCoreScaleValidation validation = new RiftCoreScaleValidation();
        validation.record(RiftRitualRoute.VisualSide.MECHANICAL, RiftRitualPhase.PRIMING,
                9.2F, 9.2F, 9.2F, layers(), features(), 1,
                0.46F, 6, 0.18F, groups(), materials(),
                textures(), 0.20F, rotatedRatio(), glowRatio(), dominantTextureRatio(), 700L);

        assertFalse(validation.hasFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 701L, 20));
        assertTrue(validation.describeFresh(RiftRitualRoute.VisualSide.MECHANICAL,
                RiftRitualPhase.PRIMING, 701L, 20).contains("minDetail=0.55"));
    }

    private static void record(RiftCoreScaleValidation validation, RiftRitualRoute.VisualSide side,
                               RiftRitualPhase phase, float width, float depth, float height,
                               int layerMask, int signature, float vesselVisibility,
                               int ports, float monolithRisk, long gameTime) {
        validation.record(side, phase, width, depth, height, layerMask, features(), signature,
                vesselVisibility, ports, monolithRisk, groups(), materials(),
                textures(), detailRatio(), rotatedRatio(), glowRatio(), dominantTextureRatio(), gameTime);
    }

    private static int features() {
        return RiftCoreModelValidation.MIN_PARTS_PER_CORE + 8;
    }

    private static int groups() {
        return RiftCoreModelValidation.MIN_GROUPS_PER_CORE + 1;
    }

    private static int materials() {
        return RiftCoreModelValidation.MIN_MATERIALS_PER_CORE + 1;
    }

    private static int textures() {
        return RiftCoreModelValidation.MIN_TEXTURES_PER_CORE + 1;
    }

    private static float detailRatio() {
        return RiftCoreModelValidation.MIN_FINE_DETAIL_RATIO + 0.05F;
    }

    private static float rotatedRatio() {
        return RiftCoreModelValidation.MIN_ROTATED_DETAIL_RATIO + 0.05F;
    }

    private static float glowRatio() {
        return RiftCoreModelValidation.MAX_FULL_BRIGHT_RATIO - 0.05F;
    }

    private static float dominantTextureRatio() {
        return RiftCoreModelValidation.MAX_DOMINANT_TEXTURE_RATIO - 0.05F;
    }

    private static int layers() {
        return (1 << 0) | (1 << 1) | (1 << 2);
    }
}
