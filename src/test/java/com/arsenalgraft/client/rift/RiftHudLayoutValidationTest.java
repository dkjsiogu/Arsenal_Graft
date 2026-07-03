package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftHudLayoutValidationTest {
    @Test
    void hudGeometryKeepsWarningPanelAwayFromVanillaAndArsenalHud() {
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(1600, 900));
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(480, 276));
    }

    @Test
    void narrowScreensFailBeforeAcceptanceScreenshotIsSaved() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftHudLayoutValidation.requireHudGeometry(320, 100));

        assertTrue(error.getMessage().contains("rift_hud"));
    }

    @Test
    void bilingualHudTextFitsKnownWarningRegions() {
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireTextFits(
                RiftHudLayoutValidation.estimatedBilingualTextFits()));
    }

    @Test
    void warningStateRequiresCriticalFullVesselAndDamagedAltar() {
        RiftRitualVisualState valid = warningState(0.94F, 0.42F, 12);
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireWarningState(valid));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftHudLayoutValidation.requireWarningState(warningState(0.68F, 0.42F, 12)));

        assertTrue(error.getMessage().contains("full vessel"));
    }

    private static RiftRitualVisualState warningState(float vesselFill, float altarIntegrity,
                                                      int backlashThreat) {
        return new RiftRitualVisualState(RiftRitualState.OVERWORLD, RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL, 0.95F, 0.90F, vesselFill, 0.0F, 0.0F,
                altarIntegrity, backlashThreat, 3, 0xFFD94A38, 0xFFD8B45A);
    }
}
