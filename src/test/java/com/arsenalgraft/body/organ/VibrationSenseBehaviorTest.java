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

class VibrationSenseBehaviorTest {

    @Test
    void nearbyThreatAggregatesAboveMinimum() {
        double strength = VibrationSenseBehavior.aggregateThreats(List.of(1.0D));

        assertEquals(0.2 * (1.0D - 1.0D / 10.0D), strength, 0.0001);
    }

    @Test
    void overlappingThreatsStackTowardMaximum() {
        double strength = VibrationSenseBehavior.aggregateThreats(List.of(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D));

        assertEquals(1.0D, strength, 0.0001);
    }

    @Test
    void noThreatsClearsVibration() {
        assertEquals(0.0D, VibrationSenseBehavior.aggregateThreats(List.of()));
    }

    @Test
    void recordClearsOnZeroStrength() {
        BodySignalNetwork network = new BodySignalNetwork();
        VibrationSenseBehavior.record(network, 0.0D);

        assertFalse(network.has(BodySignal.VIBRATION_MAP));
    }

    @Test
    void recordWritesSourceAndStrength() {
        BodySignalNetwork network = new BodySignalNetwork();

        VibrationSenseBehavior.record(network, 0.6D);

        assertEquals("player_vibration", network.read(BodySignal.VIBRATION_MAP).orElseThrow().source());
        assertEquals(0.6D, network.read(BodySignal.VIBRATION_MAP).orElseThrow().strength());
    }

    @Test
    void contractGateRequiresDeclaredVibrationOutput() {
        ModificationBodyProfile stethoscope = profile(
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.VIBRATION_MAP, BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE,
                        BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE, BodySignal.NEURAL_OVERLOAD));
        ModificationBodyProfile noVibration = profile(
                List.of(BodySignal.TARGET_LOCK), List.of(BodySignal.THREAT_SCORE));

        assertTrue(VibrationSenseBehavior.matchesContract(List.of(stethoscope)));
        assertFalse(VibrationSenseBehavior.matchesContract(List.of(noVibration)));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.SENSOR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
