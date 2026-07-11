package com.arsenalgraft.body;

import com.arsenalgraft.api.SlotType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyHostProfileTest {

    @Test
    void hostCapacitiesChangePressureWithoutChangingOrganProfiles() {
        ModificationBodyProfile heavyVoidFrame = profile(
                Map.of(BodyResource.ARCANE_STABILITY, 14, BodyResource.STRUCTURAL_LOAD, 12));

        BodyLoadSnapshot player = BodyLoadAnalyzer.summarize(List.of(heavyVoidFrame), BodyHostProfile.PLAYER);
        BodyLoadSnapshot magicGolem = BodyLoadAnalyzer.summarize(List.of(heavyVoidFrame),
                BodyHostProfile.MAGIC_GOLEM);
        BodyLoadSnapshot automaton = BodyLoadAnalyzer.summarize(List.of(heavyVoidFrame),
                BodyHostProfile.MECHANICAL_AUTOMATON);

        assertEquals(4, player.pressure(BodyPressure.ARCANE_PRESSURE));
        assertEquals(2, player.pressure(BodyPressure.HEAT));
        assertEquals(0, magicGolem.pressure(BodyPressure.ARCANE_PRESSURE));
        assertEquals(6, magicGolem.pressure(BodyPressure.HEAT));
        assertEquals(8, automaton.pressure(BodyPressure.ARCANE_PRESSURE));
        assertEquals(0, automaton.pressure(BodyPressure.HEAT));
    }

    @Test
    void compatibleSlotsAreHostSpecific() {
        assertTrue(BodyHostProfile.PLAYER.accepts(SlotType.HAND));
        assertTrue(BodyHostProfile.MAGIC_GOLEM.accepts(SlotType.BACK));
        assertTrue(BodyHostProfile.MAGIC_GOLEM.accepts(SlotType.UNIVERSAL));
        assertFalse(BodyHostProfile.MAGIC_GOLEM.accepts(SlotType.HAND));
        assertFalse(BodyHostProfile.FLESH_GOLEM.accepts(SlotType.BACK));
    }

    @Test
    void nonPlayerBodiesUseCombatStanceControl() {
        assertEquals(BodyControlMode.PLAYER_INPUT, BodyHostProfile.PLAYER.controlMode());
        assertEquals(BodyControlMode.COMBAT_STANCE_AI, BodyHostProfile.MAGIC_GOLEM.controlMode());
        assertEquals(BodyControlMode.COMBAT_STANCE_AI, BodyHostProfile.MECHANICAL_AUTOMATON.controlMode());
        assertEquals(BodyControlMode.COMBAT_STANCE_AI, BodyHostProfile.FLESH_GOLEM.controlMode());
    }

    @Test
    void signalLinkSharesStableSignalsBetweenBodiesOnlyThroughTheNetwork() {
        BodySignalNetwork scoutBody = new BodySignalNetwork();
        BodySignalNetwork casterBody = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(scoutBody, "entity:42", 0.8);
        PlayerBodySignalRuntime.recordCastRequest(scoutBody, "entity:42");
        int copied = BodySignalLink.relayStates(scoutBody, casterBody,
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE, BodySignal.CAST_REQUEST),
                "neural_link");

        assertEquals(2, copied);
        assertEquals("entity:42", casterBody.read(BodySignal.TARGET_LOCK).orElseThrow().subject());
        assertEquals("neural_link", casterBody.read(BodySignal.TARGET_LOCK).orElseThrow().source());
        assertEquals(0.8, casterBody.read(BodySignal.THREAT_SCORE).orElseThrow().strength());
        assertTrue(casterBody.pulses(BodySignal.CAST_REQUEST).isEmpty());
    }

    @Test
    void signalLinkOwnsRelayEndpointContract() {
        ModificationBodyProfile relay = profile(
                List.of(BodySignal.TARGET_LOCK),
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE));
        ModificationBodyProfile incomplete = profile(
                List.of(BodySignal.TARGET_LOCK),
                List.of(BodySignal.TARGET_LOCK));

        assertTrue(BodySignalLink.supportsStableRelay(List.of(relay), BodySignal.TARGET_LOCK,
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE)));
        assertFalse(BodySignalLink.supportsStableRelay(List.of(incomplete), BodySignal.TARGET_LOCK,
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE)));
        assertFalse(BodySignalLink.supportsStableRelay(List.of(relay), BodySignal.TARGET_LOCK,
                List.of(BodySignal.TARGET_LOCK, BodySignal.CAST_REQUEST)));
    }

    @Test
    void hostRelayCallersUseSharedRelayContractGate() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String host = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/entity/BodyHostEntity.java"), StandardCharsets.UTF_8);
        String brain = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/entity/BodyHostCombatBrain.java"), StandardCharsets.UTF_8);

        assertTrue(host.contains("BodySignalLink.supportsStableRelay"));
        assertTrue(brain.contains("BodySignalLink.supportsStableRelay"));
        assertFalse(host.contains("supportsNeuralRelay"));
        assertFalse(brain.contains("hasActiveSignalContract(profiles, BodySignal.TARGET_LOCK"));
    }

    @Test
    void installedLoadRefreshCanUseNonPlayerHostCapacity() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile heavyArcane = profile(Map.of(BodyResource.ARCANE_STABILITY, 14));

        PlayerBodySignalRuntime.refreshInstalledLoad(network, List.of(heavyArcane), BodyHostProfile.MAGIC_GOLEM);

        assertFalse(network.has(BodySignal.ARCANE_PRESSURE));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.GENERAL,
                BodyStage.MID,
                BodyOrganRole.SUPPORT,
                Map.of(BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                listens,
                outputs
        );
    }

    private static ModificationBodyProfile profile(Map<BodyResource, Integer> resources) {
        return new ModificationBodyProfile(
                BodyRoute.MAGIC,
                BodyStage.LATE,
                BodyOrganRole.ACTUATOR,
                resources,
                Map.of(),
                List.of(BodySignal.TARGET_LOCK, BodySignal.CAST_REQUEST),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE)
        );
    }
}
