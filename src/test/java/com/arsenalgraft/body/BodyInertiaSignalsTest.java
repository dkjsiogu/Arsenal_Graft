package com.arsenalgraft.body;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyInertiaSignalsTest {

    @Test
    void motionImpulseRequiresInertialFlywheelContract() {
        BodySignalNetwork network = new BodySignalNetwork();

        double stored = BodyInertiaSignals.recordImpulse(network, List.of(ModificationBodyProfile.EMPTY),
                0.5D, 45.0D, "motion");

        assertEquals(0.0D, stored);
        assertTrue(network.read(BodySignal.STORED_IMPACT).isEmpty());
    }

    @Test
    void motionImpulseStoresFlywheelImpactAndHeat() {
        BodySignalNetwork network = new BodySignalNetwork();

        double stored = BodyInertiaSignals.recordImpulse(network, List.of(inertialFlywheelProfile()),
                0.5D, 45.0D, "motion");

        assertTrue(stored > 0.0D);
        BodySignalValue impact = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        BodySignalValue heat = network.read(BodySignal.HEAT).orElseThrow();
        assertEquals("inertial_flywheel", impact.source());
        assertEquals("motion", impact.subject());
        assertEquals(stored, impact.strength());
        assertEquals("inertial_flywheel", heat.source());
    }

    private static ModificationBodyProfile inertialFlywheelProfile() {
        return new ModificationBodyProfile(
                BodyRoute.MECHANICAL,
                BodyStage.LATE,
                BodyOrganRole.RESERVOIR,
                Map.of(BodyResource.STRUCTURAL_LOAD, 3, BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.PARRY_REQUEST, BodySignal.FREE_LIMB),
                List.of(BodySignal.STORED_IMPACT, BodySignal.HEAT)
        );
    }
}
