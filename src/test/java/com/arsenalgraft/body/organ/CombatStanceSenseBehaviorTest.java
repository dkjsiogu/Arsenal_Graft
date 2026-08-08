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

class CombatStanceSenseBehaviorTest {

    @Test
    void idleWithoutTargetOrThreat() {
        BodySignalNetwork network = new BodySignalNetwork();

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.1, stance, 0.0001);
    }

    @Test
    void guardWhenTargetLocked() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 0.0, "magic_targeting", "entity:7");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.7, stance, 0.0001);
    }

    @Test
    void stanceRisesWithThreatScore() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 1.0, "magic_targeting", "entity:7");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(1.0, stance, 0.0001);
    }

    @Test
    void threatenedWhenIncomingAttackPulse() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.INCOMING_ATTACK, 2.5, "magic_targeting", "entity:husk");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.9, stance, 0.0001);
    }

    @Test
    void contractGateRequiresDeclaredStanceOutput() {
        ModificationBodyProfile stance = profile(List.of(BodySignal.NEURAL_OVERLOAD), List.of(BodySignal.COMBAT_STANCE));
        ModificationBodyProfile noStance = profile(List.of(BodySignal.NEURAL_OVERLOAD), List.of(BodySignal.HEAT));

        assertTrue(CombatStanceSenseBehavior.matchesContract(List.of(stance)));
        assertFalse(CombatStanceSenseBehavior.matchesContract(List.of(noStance)));
    }

    @Test
    void producedStanceFeedsCopperLampGuardLatch() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 0.5, "magic_targeting", "entity:7");

        CombatStanceSenseBehavior.record(network);

        assertEquals("player_combat_state", network.read(BodySignal.COMBAT_STANCE).orElseThrow().source());
        assertEquals(0.85, network.read(BodySignal.COMBAT_STANCE).orElseThrow().strength(), 0.0001);
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.HYBRID,
                BodyStage.MID,
                BodyOrganRole.GOVERNOR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
