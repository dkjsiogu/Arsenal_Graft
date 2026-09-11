package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftEnvironmentVisualsTest {
    @Test
    void seamTapersAtBothEndsAndPreservesBlackInterior() {
        assertEquals(0.10F, RiftMechanicalCoreEffects.seamHeight(0));
        assertEquals(0.10F, RiftMechanicalCoreEffects.seamHeight(16));
        for (int i = 2; i < 15; i++) {
            assertTrue(RiftMechanicalCoreEffects.seamHeight(i) >= 0.59F);
            assertTrue(RiftMechanicalCoreEffects.seamHeight(i) < 0.90F);
            assertEquals(RiftMechanicalCoreEffects.seamHeight(i),
                    RiftMechanicalCoreEffects.seamHeight(16 - i));
        }
    }

    @Test
    void primingBuildsUpAndReturningRemainsSlowerThanRunning() {
        assertEquals(0, RiftMechanicalCoreEffects.activity(RiftRitualPhase.PRIMING, 0));
        assertEquals(1, RiftMechanicalCoreEffects.activity(RiftRitualPhase.PRIMING, 120));
        assertTrue(RiftMechanicalCoreEffects.activity(RiftRitualPhase.RETURNING, 100)
                < RiftMechanicalCoreEffects.activity(RiftRitualPhase.RUNNING, 100));
    }

    @Test
    void interruptedPowerDecaysAndCannotWrapBackToRunning() {
        assertEquals(0, RiftMechanicalCoreEffects.activity(RiftRitualPhase.INTERRUPTED, 80));
        assertEquals(0, RiftMechanicalCoreEffects.activity(RiftRitualPhase.INACTIVE, 24000));
    }

    @Test
    void additiveGlowUsesSourceAlphaInsteadOfUnweightedOnePlusOne() {
        for (var type : List.of(RiftVfxRenderTypes.VORTEX_GLOW, RiftVfxRenderTypes.VORTEX_LENS_GLOW,
                RiftVfxRenderTypes.VORTEX_STAR_GLOW)) {
            assertTrue(type.toString().contains("lightning_transparency"), type::toString);
        }
    }

    @Test
    void creationStarStillTestsWorldDepth() {
        assertTrue(RiftVfxRenderTypes.VORTEX_STAR_GLOW.toString().contains("<=")
                || RiftVfxRenderTypes.VORTEX_STAR_GLOW.toString().contains("lequal"));
    }

    @Test
    void highDepletionFrameShowsDesaturatedEnvironmentAndFarGlints() {
        RiftRitualVisualState state = state(RiftRitualPhase.CRITICAL, 0.92F);

        RiftEnvironmentVisuals.EnvironmentFrame frame =
                RiftEnvironmentVisuals.frame(state, 854, 480, 120.0F);

        assertTrue(frame.visible());
        assertTrue(frame.depletionTintBands() >= 4);
        assertTrue(frame.farGlints() >= 8);
        assertTrue(frame.desaturationAlpha() > 0.16F);
        assertEquals(0, frame.returningSeeds());
        assertEquals(0, frame.restorationBands());
    }

    @Test
    void lowDepletionFrameStaysQuiet() {
        RiftRitualVisualState state = state(RiftRitualPhase.RUNNING, 0.12F);

        RiftEnvironmentVisuals.EnvironmentFrame frame =
                RiftEnvironmentVisuals.frame(state, 854, 480, 40.0F);

        assertFalse(frame.visible());
    }

    @Test
    void returningFrameShowsRecoverySeedsInsteadOfDepletionGlints() {
        RiftRitualVisualState state = state(RiftRitualPhase.RETURNING, 0.78F);

        RiftEnvironmentVisuals.EnvironmentFrame frame =
                RiftEnvironmentVisuals.frame(state, 854, 480, 160.0F);

        assertTrue(frame.visible());
        assertTrue(frame.returningSeeds() >= 8);
        assertTrue(frame.restorationBands() >= 3);
        assertEquals(0, frame.depletionTintBands());
        assertEquals(0, frame.farGlints());
    }

    private static RiftRitualVisualState state(RiftRitualPhase phase, float depletion) {
        return new RiftRitualVisualState(null, RiftRitualRoute.MECHANICAL, phase,
                0.90F, depletion, 0.80F, 0.0F, 0.15F, 0.95F,
                12, 0, 0xFFD36B2F, 0xFF76B06A);
    }
}
