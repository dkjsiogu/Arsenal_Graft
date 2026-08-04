package com.arsenalgraft.entity;

import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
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

class BodyHostCombatBrainTest {

    @Test
    void magicHostCombatStanceDrivesSensorAndVoidAspectCast() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), voidAspect()), BodyHostProfile.MAGIC_GOLEM, "entity:42", 0.8, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertTrue(result.targetLocked());
        assertEquals(1, result.castRequests());
        assertEquals("magic_golem", network.read(BodySignal.COMBAT_STANCE).orElseThrow().subject());
        assertEquals("body_host_sensor", network.read(BodySignal.TARGET_LOCK).orElseThrow().source());
        assertEquals("entity:42", network.read(BodySignal.TARGET_LOCK).orElseThrow().subject());
        assertEquals(0.8, network.read(BodySignal.THREAT_SCORE).orElseThrow().strength());
        assertEquals("body_host_ai", network.pulses(BodySignal.CAST_REQUEST).getFirst().source());
        assertEquals(1.0, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals(1.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void magicHostEchoChamberCopiesSignatureWithoutBecomingPrimaryCaster() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), voidAspect(), echoChamber()), BodyHostProfile.MAGIC_GOLEM, "entity:42", 0.8, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertTrue(result.targetLocked());
        assertEquals(1, result.castRequests());
        assertEquals(1, network.pulses(BodySignal.CAST_REQUEST).size());
        assertEquals(1.0, network.pulses(BodySignal.CAST_REQUEST).getFirst().strength());
        assertEquals(2.0, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals("spell_echo", network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().source());
        assertEquals(2.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void mechanicalHostCombatStanceChainsTargetLockIntoAttackIntent() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:77", 1.0, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertTrue(result.targetLocked());
        assertEquals(1, result.attackRequests());
        assertEquals(1, result.secondaryAttacks());
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(0, network.pulses(BodySignal.SECONDARY_ATTACK).size());
        assertFalse(network.has(BodySignal.HEAT));
    }

    @Test
    void boneStethoscopeMarksVibrationLockAndStillDrivesMechanicalAttack() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(boneStethoscope(), combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:91", 0.65, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertTrue(result.targetLocked());
        assertEquals("body_host_vibration", network.read(BodySignal.TARGET_LOCK).orElseThrow().source());
        assertEquals("entity:91", network.read(BodySignal.VIBRATION_MAP).orElseThrow().subject());
        assertEquals(0.65, network.read(BodySignal.VIBRATION_MAP).orElseThrow().strength());
        assertEquals(0.35, network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().strength(), 0.0001);
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(1, result.secondaryAttacks());
        assertEquals(0, network.pulses(BodySignal.SECONDARY_ATTACK).size());
        assertFalse(network.has(BodySignal.HEAT));
    }

    @Test
    void mechanicalHostDoesNotConsumeStoredImpactBeforeARealHit() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.25, "kinetic_reservoir", "entity:77");

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:77", 1.0, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertEquals(1, result.secondaryAttacks());
        assertEquals(2.25, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
        assertEquals(0, network.pulses(BodySignal.SECONDARY_ATTACK).size());
    }

    @Test
    void combatStanceWithoutSensorDoesNotInventTargetRequests() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:77", 1.0, HealthStage.NORMAL);

        assertFalse(result.acted());
        assertFalse(result.targetLocked());
        assertTrue(network.has(BodySignal.COMBAT_STANCE));
        assertFalse(network.has(BodySignal.TARGET_LOCK));
        assertEquals(0, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(0, network.pulses(BodySignal.SECONDARY_ATTACK).size());
    }

    @Test
    void linkedTargetCanDriveHostWithoutLocalSensor() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "neural_link:test", "entity:88");
        network.setState(BodySignal.THREAT_SCORE, 0.7, "neural_link:test", "entity:88");

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(neuralRelay(), voidAspect()), BodyHostProfile.MAGIC_GOLEM, null, 0.0, HealthStage.NORMAL);

        assertTrue(result.acted());
        assertTrue(result.targetLocked());
        assertEquals(1, result.castRequests());
        assertEquals("neural_link:test", network.read(BodySignal.TARGET_LOCK).orElseThrow().source());
        assertEquals("entity:88", network.pulses(BodySignal.CAST_REQUEST).getFirst().subject());
        assertEquals("entity:88", network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().subject());
    }

    @Test
    void linkedTargetRequiresRelayContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "neural_link:test", "entity:88");
        network.setState(BodySignal.THREAT_SCORE, 0.7, "neural_link:test", "entity:88");

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(voidAspect()), BodyHostProfile.MAGIC_GOLEM, null, 0.0, HealthStage.NORMAL);

        assertFalse(result.acted());
        assertFalse(result.targetLocked());
        assertEquals(0, network.pulses(BodySignal.CAST_REQUEST).size());
    }

    @Test
    void playerBodyProfileDoesNotUseCombatStanceAi() {
        BodySignalNetwork network = new BodySignalNetwork();

        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), voidAspect()), BodyHostProfile.PLAYER, "entity:42", 1.0, HealthStage.NORMAL);

        assertFalse(result.acted());
        assertFalse(network.has(BodySignal.COMBAT_STANCE));
        assertFalse(network.has(BodySignal.TARGET_LOCK));
    }

    /** 濒死阶段:攻击与施法通道都抬高,并施加额外 HEAT(多阶段战斗)。 */
    @Test
    void desperateStageIntensifiesEveryChannel() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), voidAspect(), combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:77", 1.0, HealthStage.DESPERATE);

        assertTrue(result.acted());
        assertEquals(2, result.attackRequests(), "濒死阶段攻击通道应 +1");
        assertEquals(2, result.secondaryAttacks(), "濒死阶段副攻击应 +1");
        assertTrue(network.has(BodySignal.HEAT), "濒死阶段应施加热压力");
    }

    /** 受压阶段:只加强进攻,不施加额外 HEAT。 */
    @Test
    void enragedStageAddsAttackButNotHeat() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(network,
                List.of(sensor(), combatIntelligence(), mechanicalArm()),
                BodyHostProfile.MECHANICAL_AUTOMATON, "entity:77", 1.0, HealthStage.ENRAGED);

        assertTrue(result.acted());
        assertEquals(2, result.attackRequests());
        assertFalse(network.has(BodySignal.HEAT), "受压阶段不应施加热压力");
    }

    private static ModificationBodyProfile sensor() {
        return profile(BodyOrganRole.SENSOR,
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE));
    }
    private static ModificationBodyProfile boneStethoscope() {
        return profile(BodyOrganRole.SENSOR,
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.VIBRATION_MAP, BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE,
                        BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE, BodySignal.NEURAL_OVERLOAD));
    }

    private static ModificationBodyProfile voidAspect() {
        return profile(BodyOrganRole.ACTUATOR,
                List.of(BodySignal.TARGET_LOCK, BodySignal.CAST_REQUEST, BodySignal.SPELL_CHANNEL_READY),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
    }

    private static ModificationBodyProfile echoChamber() {
        return profile(BodyOrganRole.RESERVOIR,
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
    }

    private static ModificationBodyProfile combatIntelligence() {
        return profile(BodyOrganRole.ACTUATOR,
                List.of(BodySignal.TARGET_LOCK, BodySignal.FREE_LIMB,
                        BodySignal.STORED_IMPACT, BodySignal.COMBAT_STANCE),
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));
    }

    private static ModificationBodyProfile mechanicalArm() {
        return profile(BodyOrganRole.ACTUATOR,
                List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST,
                        BodySignal.GRIP_STATE, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));
    }

    private static ModificationBodyProfile neuralRelay() {
        return profile(BodyOrganRole.SUPPORT,
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE),
                List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE));
    }

    private static ModificationBodyProfile profile(BodyOrganRole role, List<BodySignal> listens,
                                                   List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.GENERAL,
                BodyStage.MID,
                role,
                Map.of(BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                listens,
                outputs);
    }
}
