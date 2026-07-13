package com.arsenalgraft.body;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyInertiaSignalsTest {

    @Test
    void movementImpulseIgnoresNoiseAndClampsLargeMotion() {
        assertEquals(0.0D, BodyInertiaSignals.movementImpulse(0.05D, 5.0D));
        assertEquals(1.5D, BodyInertiaSignals.movementImpulse(10.0D, 180.0D));
    }

    @Test
    void resolvedMoveStoresFlywheelImpactAndHeat() {
        BodySignalNetwork network = new BodySignalNetwork();
        double magnitude = BodyInertiaSignals.movementImpulse(0.5D, 45.0D);

        double stored = BodyInertiaSignals.recordResolvedImpulse(network, magnitude, "motion");

        assertTrue(stored > 0.0D);
        BodySignalValue impact = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        BodySignalValue heat = network.read(BodySignal.HEAT).orElseThrow();
        assertEquals("inertial_flywheel", impact.source());
        assertEquals("motion", impact.subject());
        assertEquals(stored, impact.strength());
        assertEquals("inertial_flywheel", heat.source());
    }
}
