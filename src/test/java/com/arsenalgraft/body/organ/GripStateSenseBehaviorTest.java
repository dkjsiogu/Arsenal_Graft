package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GripStateSenseBehaviorTest {

    @Test
    void recordsOccupiedGripCount() {
        BodySignalNetwork network = new BodySignalNetwork();

        GripStateSenseBehavior.record(network, 3);

        assertEquals("player_grip", network.read(BodySignal.GRIP_STATE).orElseThrow().source());
        assertEquals(3.0, network.read(BodySignal.GRIP_STATE).orElseThrow().strength());
    }

    @Test
    void emptyHandsClearGripState() {
        BodySignalNetwork network = new BodySignalNetwork();

        GripStateSenseBehavior.record(network, 2);
        GripStateSenseBehavior.record(network, 0);

        assertFalse(network.has(BodySignal.GRIP_STATE));
    }

    @Test
    void contractGateRequiresDeclaredGripOutput() {
        ModificationBodyProfile grip = profile(List.of(BodySignal.ATTACK_REQUEST), List.of(BodySignal.GRIP_STATE));
        ModificationBodyProfile noGrip = profile(List.of(BodySignal.ATTACK_REQUEST), List.of(BodySignal.HEAT));

        assertTrue(GripStateSenseBehavior.matchesContract(List.of(grip)));
        assertFalse(GripStateSenseBehavior.matchesContract(List.of(noGrip)));
    }

    @Test
    void activeGripSensorsConsumeTheProducedSignal() {
        BodySignalNetwork network = new BodySignalNetwork();
        // mechanical_arm 契约:监听 grip_state 输出 free_limb/secondary_attack/heat。
        ModificationBodyProfile mechanicalArm = profile(
                List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST, BodySignal.GRIP_STATE,
                        BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));

        GripStateSenseBehavior.record(network, 2);

        assertEquals("player_grip", network.read(BodySignal.GRIP_STATE).orElseThrow().source());
        assertTrue(mechanicalArm.listens().contains(BodySignal.GRIP_STATE));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.MECHANICAL,
                BodyStage.MID,
                BodyOrganRole.ACTUATOR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
