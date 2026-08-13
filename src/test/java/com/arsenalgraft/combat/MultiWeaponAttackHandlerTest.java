package com.arsenalgraft.combat;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.event.BodyEventOrgans;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.combat.MechanicalArmWeaponCache.WeaponSlotInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiWeaponAttackHandlerTest {

    private static ModificationBodyProfile mechanicalArmProfile() {
        return new ModificationBodyProfile(
                BodyRoute.MECHANICAL, BodyStage.MID, BodyOrganRole.ACTUATOR,
                Map.<BodyResource, Integer>of(), Map.<BodyPressure, Integer>of(),
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));
    }

    @Test
    void mainHandSlotIsNotMechanicalArmSwingSlot() {
        assertFalse(MultiWeaponAttackHandler.isMechanicalArmSwingSlot(-1000));
    }

    @Test
    void heterograftSlotsAreMechanicalArmSwingSlots() {
        assertTrue(MultiWeaponAttackHandler.isMechanicalArmSwingSlot(0));
        assertTrue(MultiWeaponAttackHandler.isMechanicalArmSwingSlot(3));
    }

    @Test
    void cooldownKeyIsStableAndIndependentFromAnimationSlot() {
        WeaponSlotInfo first = new WeaponSlotInfo(null, 0, "mod-a", GripType.WEAPON_ACTIVE,
                MechanicalArmWeaponCache.inventoryCooldownKey("mod-a", 3));
        WeaponSlotInfo shifted = new WeaponSlotInfo(null, 0, "mod-b", GripType.WEAPON_ACTIVE,
                MechanicalArmWeaponCache.inventoryCooldownKey("mod-b", 3));

        assertEquals("mod-a:inventory:3", MultiWeaponAttackHandler.cooldownSlotId(first));
        assertEquals("mod-b:inventory:3", MultiWeaponAttackHandler.cooldownSlotId(shifted));
    }

    @Test
    void heldItemCooldownKeyUsesComponentSlotIndex() {
        assertEquals("mod-a:held:2", MechanicalArmWeaponCache.heldItemCooldownKey("mod-a", 2));
    }

    @Test
    void mechanicalBurstWritesBodySignalsAndConsumesStoredImpact() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.5, "kinetic_reservoir", "entity:12");
        BodyContext context = BodyContext.detached(network, List.of(mechanicalArmProfile()));

        double consumed = MultiWeaponAttackHandler.dispatchAttackBurst(context, 2, "entity:12", true);

        assertEquals(2.5, consumed);
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(1, network.pulses(BodySignal.SECONDARY_ATTACK).size());
        assertEquals(4.5, network.pulses(BodySignal.SECONDARY_ATTACK).getFirst().strength());
        assertEquals(1.625, network.read(BodySignal.HEAT).orElseThrow().strength());
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void burstWithoutActuatorContractIsLoadBearingNoOp() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.5, "kinetic_reservoir", "entity:12");
        // No installed profile sources an ATTACK (no secondary_attack output) -> event no-ops.
        BodyContext context = BodyContext.detached(network, List.of());

        double consumed = MultiWeaponAttackHandler.dispatchAttackBurst(context, 2, "entity:12", true);

        assertEquals(0.0, consumed);
        assertTrue(network.pulses(BodySignal.SECONDARY_ATTACK).isEmpty());
        assertFalse(network.has(BodySignal.HEAT));
        // Stored impact is untouched because no source authorised the event.
        assertTrue(network.has(BodySignal.STORED_IMPACT));
    }
}

