package com.arsenalgraft.combat;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.combat.MechanicalArmWeaponCache.WeaponSlotInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiWeaponAttackHandlerTest {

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
}
