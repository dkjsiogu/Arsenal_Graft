package com.arsenalgraft.body;

import com.arsenalgraft.body.validation.ValidationActuatorOrgan;
import com.arsenalgraft.body.validation.ValidationReservoirOrgan;
import com.arsenalgraft.body.validation.ValidationSensorOrgan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodySignalNetworkTest {

    @Test
    void validationOrgansRunSignalChainWhenAllAreInstalled() {
        BodySignalNetwork network = new BodySignalNetwork();

        new ValidationSensorOrgan("dummy_target", 0.75).tick(network);
        new ValidationActuatorOrgan().tick(network);
        new ValidationReservoirOrgan(2.0).tick(network);

        assertEquals("dummy_target", network.read(BodySignal.TARGET_LOCK).orElseThrow().subject());
        assertEquals(0.75, network.read(BodySignal.THREAT_SCORE).orElseThrow().strength());
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(2.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
    }

    @Test
    void removingSensorOrActuatorNaturallyBreaksTheChain() {
        BodySignalNetwork noSensor = new BodySignalNetwork();
        new ValidationActuatorOrgan().tick(noSensor);
        new ValidationReservoirOrgan(1.0).tick(noSensor);

        assertFalse(noSensor.has(BodySignal.ATTACK_REQUEST));
        assertFalse(noSensor.has(BodySignal.STORED_IMPACT));

        BodySignalNetwork noActuator = new BodySignalNetwork();
        new ValidationSensorOrgan("dummy_target", 0.5).tick(noActuator);
        new ValidationReservoirOrgan(1.0).tick(noActuator);

        assertTrue(noActuator.has(BodySignal.TARGET_LOCK));
        assertFalse(noActuator.has(BodySignal.ATTACK_REQUEST));
        assertFalse(noActuator.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void pulsesClearAfterTickButStatePersistsAndDecayFallsOff() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodySignalRunner.tick(network, List.of(
                new ValidationSensorOrgan("dummy_target", 0.9),
                new ValidationActuatorOrgan(),
                new ValidationReservoirOrgan(3.0)
        ), 1.0);

        assertTrue(network.has(BodySignal.TARGET_LOCK));
        assertFalse(network.has(BodySignal.ATTACK_REQUEST));
        assertEquals(2.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());

        network.endTick(2.0);

        assertTrue(network.has(BodySignal.TARGET_LOCK));
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void lifecycleSpecificWritersRejectWrongSignalKinds() {
        BodySignalNetwork network = new BodySignalNetwork();

        assertThrows(IllegalArgumentException.class,
                () -> network.pulse(BodySignal.TARGET_LOCK, 1.0, "test", "target"));
        assertThrows(IllegalArgumentException.class,
                () -> network.setState(BodySignal.HEAT, 1.0, "test", null));
        assertThrows(IllegalArgumentException.class,
                () -> network.addDecayingState(BodySignal.CAST_REQUEST, 1.0, "test", null));
    }
}
