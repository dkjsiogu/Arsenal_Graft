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
}
