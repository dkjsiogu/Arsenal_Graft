package com.arsenalgraft.body;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerBodySignalRuntimeTest {

    @Test
    void targetingSignalsRemainWhenExecutorIsMissing() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(network, "entity:42", 0.75);
        PlayerBodySignalRuntime.recordCastRequest(network, "entity:42");

        assertEquals("entity:42", network.read(BodySignal.TARGET_LOCK).orElseThrow().subject());
        assertEquals(0.75, network.read(BodySignal.THREAT_SCORE).orElseThrow().strength());
        assertEquals(1, network.pulses(BodySignal.CAST_REQUEST).size());
        assertFalse(network.has(BodySignal.SPELL_SIGNATURE));
        assertFalse(network.has(BodySignal.ARCANE_PRESSURE));
    }

    @Test
    void voidAspectCastWritesSignatureAndArcanePressure() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(network, "entity:7", 0.9);
        PlayerBodySignalRuntime.recordCastRequest(network, "entity:7");
        PlayerBodySignalRuntime.recordSpellChannels(network, 3);
        PlayerBodySignalRuntime.recordVoidAspectCast(network, 3, "entity:7");

        assertEquals(3.0, network.read(BodySignal.SPELL_CHANNEL_READY).orElseThrow().strength());
        assertEquals("entity:7", network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().subject());
        assertEquals(3.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void hexCoreOvercastAddsArcanePressureOnTopOfVoidAspect() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(network, "entity:7", 0.9);
        PlayerBodySignalRuntime.recordCastRequest(network, "entity:7");
        PlayerBodySignalRuntime.recordHexCoreOvercast(network, 2, "irons_spellbooks:firebolt");
        PlayerBodySignalRuntime.recordVoidAspectCast(network, 3, "entity:7");

        assertEquals(5.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals("entity:7", network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().subject());
    }

    @Test
    void hexCoreWithoutOvercastDoesNotAddPressure() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordHexCoreOvercast(network, 0, "irons_spellbooks:firebolt");

        assertFalse(network.has(BodySignal.ARCANE_PRESSURE));
    }

    @Test
    void spellSignatureEchoRequiresMatchingContract() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordVoidAspectCast(network, 3, "entity:7");
        int echoed = PlayerBodySignalRuntime.recordSpellSignatureEchoes(network, List.of());

        assertEquals(0, echoed);
        assertEquals(3.0, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals(3.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void echoChamberCopiesSpellSignatureThroughBodyContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile echoChamber = profile(
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE)
        );

        PlayerBodySignalRuntime.recordVoidAspectCast(network, 3, "entity:7");
        int echoed = PlayerBodySignalRuntime.recordSpellSignatureEchoes(network, List.of(echoChamber));

        assertEquals(1, echoed);
        assertEquals(4.0, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals("spell_echo", network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().source());
        assertEquals("entity:7", network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().subject());
        assertEquals(4.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals("spell_echo", network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().source());
    }

    @Test
    void spellSignatureEchoRequiresSignatureOutput() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile pressureOnlyConduit = profile(
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.ARCANE_PRESSURE)
        );

        PlayerBodySignalRuntime.recordVoidAspectCast(network, 3, "entity:7");
        int echoed = PlayerBodySignalRuntime.recordSpellSignatureEchoes(network, List.of(pressureOnlyConduit));

        assertEquals(0, echoed);
        assertEquals(3.0, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals(3.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void autoAttackCanUseTargetLockAsPreferredTarget() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(network, "entity:99", 1.0);
        PlayerBodySignalRuntime.recordAttackRequest(network, 2, "entity:99");
        PlayerBodySignalRuntime.recordSecondaryAttack(network, 2, "entity:99");

        assertEquals(OptionalInt.of(99), PlayerBodySignalRuntime.targetEntityId(network));
        assertEquals(99, PlayerBodySignalRuntime.preferredTargetId(network, -1));
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(1, network.pulses(BodySignal.SECONDARY_ATTACK).size());
        assertEquals(1.0, network.read(BodySignal.HEAT).orElseThrow().strength());
    }

    @Test
    void shieldArmAndKineticReservoirConvertProjectileImpactIntoStoredImpact() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile shieldArm = profile(
                List.of(BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED)
        );
        ModificationBodyProfile kineticReservoir = profile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT)
        );

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_PROJECTILE,
                4.0, "entity:arrow");
        double absorbed = PlayerBodySignalRuntime.recordReactiveParry(network,
                List.of(shieldArm, kineticReservoir), BodySignal.INCOMING_PROJECTILE, 4.0, "entity:arrow");
        double stored = PlayerBodySignalRuntime.storeAbsorbedImpact(network, List.of(kineticReservoir));

        assertEquals(4.0, absorbed);
        assertEquals(4.0, stored);
        assertEquals(1, network.pulses(BodySignal.INCOMING_PROJECTILE).size());
        assertEquals(1, network.pulses(BodySignal.PARRY_REQUEST).size());
        assertEquals(1, network.pulses(BodySignal.IMPACT_ABSORBED).size());
        assertEquals(4.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
    }

    @Test
    void predictedProjectileChainRequiresSensorOutput() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile sensor = profile(
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.INCOMING_PROJECTILE)
        );
        ModificationBodyProfile shieldArm = profile(
                List.of(BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED)
        );
        ModificationBodyProfile kineticReservoir = profile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT)
        );

        assertFalse(PlayerBodySignalRuntime.hasActiveSignalOutput(
                List.of(shieldArm, kineticReservoir), BodySignal.INCOMING_PROJECTILE));
        assertTrue(PlayerBodySignalRuntime.hasActiveSignalOutput(
                List.of(sensor, shieldArm, kineticReservoir), BodySignal.INCOMING_PROJECTILE));

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_PROJECTILE,
                3.0, "magic_targeting", "entity:arrow");
        PlayerBodySignalRuntime.recordReactiveParry(network,
                List.of(sensor, shieldArm, kineticReservoir), BodySignal.INCOMING_PROJECTILE,
                3.0, "entity:arrow");
        PlayerBodySignalRuntime.storeAbsorbedImpact(network, List.of(sensor, shieldArm, kineticReservoir));

        assertEquals(3.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
    }

    @Test
    void predictedMeleeAttackChainRequiresSensorOutput() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile sensor = profile(
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.INCOMING_ATTACK)
        );
        ModificationBodyProfile shieldArm = profile(
                List.of(BodySignal.INCOMING_ATTACK),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED)
        );
        ModificationBodyProfile kineticReservoir = profile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT)
        );

        assertFalse(PlayerBodySignalRuntime.hasActiveSignalOutput(
                List.of(shieldArm, kineticReservoir), BodySignal.INCOMING_ATTACK));
        assertTrue(PlayerBodySignalRuntime.hasActiveSignalOutput(
                List.of(sensor, shieldArm, kineticReservoir), BodySignal.INCOMING_ATTACK));

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                2.5, "magic_targeting", "entity:husk");
        PlayerBodySignalRuntime.recordReactiveParry(network,
                List.of(sensor, shieldArm, kineticReservoir), BodySignal.INCOMING_ATTACK,
                2.5, "entity:husk");
        PlayerBodySignalRuntime.storeAbsorbedImpact(network, List.of(sensor, shieldArm, kineticReservoir));

        assertEquals(2.5, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
    }

    @Test
    void missingShieldArmLeavesIncomingProjectileAsSensorOnly() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_PROJECTILE,
                3.0, "entity:arrow");
        double absorbed = PlayerBodySignalRuntime.recordReactiveParry(network,
                List.of(), BodySignal.INCOMING_PROJECTILE, 3.0, "entity:arrow");

        assertEquals(0.0, absorbed);
        assertEquals(1, network.pulses(BodySignal.INCOMING_PROJECTILE).size());
        assertEquals(0, network.pulses(BodySignal.PARRY_REQUEST).size());
        assertEquals(0, network.pulses(BodySignal.IMPACT_ABSORBED).size());
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void missingKineticReservoirLeavesAbsorbedImpactUnstored() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile shieldArm = profile(
                List.of(BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED)
        );

        PlayerBodySignalRuntime.recordReactiveParry(network,
                List.of(shieldArm), BodySignal.INCOMING_PROJECTILE, 2.0, "entity:arrow");
        double stored = PlayerBodySignalRuntime.storeAbsorbedImpact(network, List.of());

        assertEquals(0.0, stored);
        assertEquals(1, network.pulses(BodySignal.IMPACT_ABSORBED).size());
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void mechanicalSecondaryAttackConsumesStoredImpactOnlyWhenEnabled() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 3.0, "kinetic_reservoir", "entity:12");

        double skipped = PlayerBodySignalRuntime.recordSecondaryAttack(network, 1, "entity:12", false);
        assertEquals(0.0, skipped);
        assertEquals(3.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength());

        double consumed = PlayerBodySignalRuntime.recordSecondaryAttack(network, 1, "entity:12", true);

        assertEquals(3.0, consumed);
        assertFalse(network.has(BodySignal.STORED_IMPACT));
        assertEquals(4.0, network.pulses(BodySignal.SECONDARY_ATTACK).getLast().strength());
    }

    @Test
    void inertialFlywheelStoresMotionAsImpactAndHeat() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile flywheel = profile(
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.PARRY_REQUEST, BodySignal.FREE_LIMB),
                List.of(BodySignal.STORED_IMPACT, BodySignal.HEAT)
        );

        double stored = BodyInertiaSignals.recordImpulse(network, List.of(flywheel),
                0.4, 35.0, "motion");

        assertEquals(0.535, stored, 0.0001);
        assertEquals("inertial_flywheel", network.read(BodySignal.STORED_IMPACT).orElseThrow().source());
        assertEquals(0.535, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength(), 0.0001);
        assertEquals(0.13375, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);

        double consumed = PlayerBodySignalRuntime.recordSecondaryAttack(network, 1, "entity:12", true);

        assertEquals(0.535, consumed, 0.0001);
        assertFalse(network.has(BodySignal.STORED_IMPACT));
        assertEquals(1.535, network.pulses(BodySignal.SECONDARY_ATTACK).getFirst().strength(), 0.0001);
    }

    @Test
    void inertialFlywheelRequiresFullContractAndMeaningfulMotion() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile storedOnlyReservoir = profile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT)
        );
        ModificationBodyProfile flywheel = profile(
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.PARRY_REQUEST, BodySignal.FREE_LIMB),
                List.of(BodySignal.STORED_IMPACT, BodySignal.HEAT)
        );

        double withoutContract = BodyInertiaSignals.recordImpulse(network, List.of(storedOnlyReservoir),
                0.6, 45.0, "motion");
        double tooSmall = BodyInertiaSignals.recordImpulse(network, List.of(flywheel),
                0.05, 5.0, "motion");

        assertEquals(0.0, withoutContract);
        assertEquals(0.0, tooSmall);
        assertFalse(network.has(BodySignal.STORED_IMPACT));
        assertFalse(network.has(BodySignal.HEAT));
    }

    @Test
    void installedLoadRefreshReplacesPreviousPressureSignals() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile heavyMagic = new ModificationBodyProfile(
                BodyRoute.MAGIC,
                BodyStage.LATE,
                BodyOrganRole.ACTUATOR,
                Map.of(BodyResource.ARCANE_STABILITY, 16),
                Map.of(),
                List.of(BodySignal.CAST_REQUEST),
                List.of(BodySignal.ARCANE_PRESSURE)
        );

        PlayerBodySignalRuntime.refreshInstalledLoad(network, List.of(heavyMagic));
        assertEquals(6.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());

        PlayerBodySignalRuntime.refreshInstalledLoad(network, List.of());
        assertFalse(network.has(BodySignal.ARCANE_PRESSURE));
    }

    @Test
    void installedLoadRefreshDoesNotEraseStrongerActionPressure() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 8.0, "void_aspect", "entity:7");
        ModificationBodyProfile lightMagic = new ModificationBodyProfile(
                BodyRoute.MAGIC,
                BodyStage.MID,
                BodyOrganRole.ACTUATOR,
                Map.of(BodyResource.ARCANE_STABILITY, 12),
                Map.of(),
                List.of(BodySignal.CAST_REQUEST),
                List.of(BodySignal.ARCANE_PRESSURE)
        );

        PlayerBodySignalRuntime.refreshInstalledLoad(network, List.of(lightMagic));

        assertEquals(8.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals("void_aspect", network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().source());
    }

    @Test
    void runtimeGovernorReducesActionPressureAndEmitsPulse() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 6.0, "void_aspect", "entity:7");
        ModificationBodyProfile stabilizer = governorProfile(BodyPressure.ARCANE_PRESSURE, 4,
                BodySignal.STABILIZING);

        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(network, List.of(stabilizer));

        assertEquals(1, regulated);
        assertEquals(2.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals("void_aspect", network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().source());
        assertEquals(1, network.pulses(BodySignal.STABILIZING).size());
        assertEquals(4.0, network.pulses(BodySignal.STABILIZING).getFirst().strength());
    }

    @Test
    void runtimeGovernorClearsActionPressureWhenReliefCoversIt() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.HEAT, 1.5, "combat_intelligence", "entity:8");
        ModificationBodyProfile cooling = governorProfile(BodyPressure.HEAT, 4, BodySignal.COOLING);

        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(network, List.of(cooling));

        assertEquals(1, regulated);
        assertFalse(network.has(BodySignal.HEAT));
        assertEquals(1.5, network.pulses(BodySignal.COOLING).getFirst().strength());
    }

    @Test
    void runtimeGovernorDoesNotEraseBodyLoadPressure() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setDecayingState(BodySignal.ARCANE_PRESSURE, 6.0, "body_load", "arcane_pressure");
        ModificationBodyProfile stabilizer = governorProfile(BodyPressure.ARCANE_PRESSURE, 4,
                BodySignal.STABILIZING);

        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(network, List.of(stabilizer));

        assertEquals(0, regulated);
        assertEquals(6.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals(0, network.pulses(BodySignal.STABILIZING).size());
    }

    @Test
    void runtimeGovernorRequiresMatchingOutputContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 6.0, "void_aspect", "entity:7");
        ModificationBodyProfile malformed = governorProfile(BodyPressure.ARCANE_PRESSURE, 4, BodySignal.COOLING);

        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(network, List.of(malformed));

        assertEquals(0, regulated);
        assertEquals(6.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals(0, network.pulses(BodySignal.COOLING).size());
        assertEquals(0, network.pulses(BodySignal.STABILIZING).size());
    }

    @Test
    void copperLampMemoryLatchesCombatStanceIntoReadableTrace() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("copper_lamp_memory", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().source());
        assertEquals("guard", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().source());
        assertEquals("oxidation:fresh", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.STABILIZING).size());
        assertEquals("guard", network.pulses(BodySignal.STABILIZING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);

        PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(copperLamp));

        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void copperLampMemoryOverloadCreatesFlareSideEffect() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                4.0, "validation", "entity:husk");
        int emitted = PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.COOLING).size());
        assertEquals("flare", network.pulses(BodySignal.COOLING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().source());
        assertEquals("flare", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().subject());
    }

    @Test
    void copperLampMemoryDoesNotOverwriteExternalHeatPressure() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.addDecayingState(BodySignal.HEAT, 6.0, "body_load", "heat");
        PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(copperLamp));
        PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(copperLamp));

        assertEquals("body_load", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(6.0, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(2, network.pulses(BodySignal.COOLING).size());
    }

    @Test
    void copperLampMemoryRequiresFullBodyContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile traceOnly = profile(
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.DIAGNOSTIC_TRACE, BodySignal.STABILIZING)
        );

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = PlayerBodySignalRuntime.recordCopperLampMemory(network, List.of(traceOnly));

        assertEquals(0, emitted);
        assertFalse(network.has(BodySignal.SIGNAL_VARIABLE));
        assertFalse(network.has(BodySignal.DIAGNOSTIC_TRACE));
        assertEquals(0, network.pulses(BodySignal.STABILIZING).size());
    }

    @Test
    void invalidEntitySubjectsDoNotOverrideFallbackTargets() {
        BodySignalNetwork network = new BodySignalNetwork();

        PlayerBodySignalRuntime.recordTargetLock(network, "not-an-entity", 1.0);

        assertTrue(PlayerBodySignalRuntime.targetEntityId(network).isEmpty());
        assertEquals(5, PlayerBodySignalRuntime.preferredTargetId(network, 5));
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

    private static ModificationBodyProfile copperLampProfile() {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.RESERVOIR,
                Map.of(BodyResource.STRUCTURAL_LOAD, 2, BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK,
                        BodySignal.HEAT, BodySignal.REJECTION, BodySignal.ARCANE_PRESSURE,
                        BodySignal.NEURAL_OVERLOAD),
                List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE,
                        BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING,
                        BodySignal.HEAT, BodySignal.NEURAL_OVERLOAD)
        );
    }

    private static ModificationBodyProfile governorProfile(BodyPressure pressure, int relief,
                                                           BodySignal output) {
        return new ModificationBodyProfile(
                BodyRoute.GENERAL,
                BodyStage.MID,
                BodyOrganRole.GOVERNOR,
                Map.of(),
                Map.of(pressure, relief),
                List.of(pressure.signal()),
                List.of(output)
        );
    }
}
