package com.arsenalgraft.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeaponCooldownManagerTest {

    @Test
    void weaponReadinessAndProgressUseGameTicks() {
        WeaponCooldownManager manager = new WeaponCooldownManager();

        manager.useWeaponWithTicks("slot_0", 5, 10);

        assertFalse(manager.isWeaponReady("slot_0", 12));
        assertEquals(0.4f, manager.getCooldownProgress("slot_0", 12), 0.0001f);
        assertTrue(manager.isWeaponReady("slot_0", 15));
        assertEquals(1.0f, manager.getCooldownProgress("slot_0", 15), 0.0001f);
    }
}
