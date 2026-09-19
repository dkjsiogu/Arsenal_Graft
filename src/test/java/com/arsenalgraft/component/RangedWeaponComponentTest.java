package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.support.McBootstrap;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 兵器收束、真实资源门槛与实例恢复的行为回归。 */
class RangedWeaponComponentTest {
    @Test
    void heldBeamHasWarmupAndReleaseCancelsTheCycle() {
        var weapon = weapon("laser", 12, 4);
        int shots = 0;
        for (int i = 0; i < 32; i++) if (weapon.advance(true, -1, 20, 0, 0)) shots++;
        assertEquals(6, shots);
        assertFalse(weapon.advance(false, -1, 20, 0, 0));
        assertEquals(RangedWeaponComponent.State.IDLE, weapon.state());
        assertEquals(0, weapon.charge());
        for (int i = 0; i < 3; i++) assertFalse(weapon.advance(false, -1, 20, 0, 0));
        for (int i = 0; i < 11; i++) assertFalse(weapon.advance(true, -1, 20, 0, 0));
        assertTrue(weapon.advance(true, -1, 20, 0, 0));
    }

    @Test
    void missileNeedsStableVisibleTargetAmmunitionAndCoolPower() {
        var weapon = weapon("missile", 24, 120);
        assertFalse(weapon.advance(true, -1, 40, 3, 0));
        assertEquals(RangedWeaponComponent.State.TARGET, weapon.state());
        assertFalse(weapon.advance(true, 10, 40, 2, 0));
        assertEquals(RangedWeaponComponent.State.AMMO, weapon.state());
        assertFalse(weapon.advance(true, 10, 1, 3, 0));
        assertEquals(RangedWeaponComponent.State.POWER, weapon.state());
        for (int i = 0; i < 23; i++) assertFalse(weapon.advance(true, 10, 40, 3, 0));
        assertFalse(weapon.advance(true, 11, 40, 3, 0), "切换目标必须重新锁定");
        for (int i = 0; i < 22; i++) assertFalse(weapon.advance(true, 11, 40, 3, 0));
        assertTrue(weapon.advance(true, 11, 40, 3, 0));
        assertFalse(weapon.advance(true, 11, 40, 3, 80));
        assertEquals(RangedWeaponComponent.State.OVERHEATED, weapon.state());
        assertFalse(weapon.advance(true, 11, 40, 3, 46));
        assertEquals(RangedWeaponComponent.State.OVERHEATED, weapon.state());
        assertFalse(weapon.advance(true, 11, 40, 3, 45));
        assertEquals(RangedWeaponComponent.State.COOLDOWN, weapon.state());
    }

    @Test
    void factoryAndInstanceSaveKeepCooldownWithoutRestoringAChargeOrSharingNewInstances() {
        var weapon = weapon("missile", 1, 120);
        assertTrue(weapon.advance(true, 4, 40, 3, 0));
        var restored = (RangedWeaponComponent) ComponentFactory.create(RangedWeaponComponent.TYPE);
        restored.deserializeNBT(McBootstrap.provider(), weapon.serializeNBT(McBootstrap.provider()));
        assertEquals(120, restored.cooldown());
        assertEquals(0, restored.charge());
        assertFalse(restored.advance(true, 4, 40, 3, 0), "重开不会移除已发射的冷却");
        var separate = (RangedWeaponComponent) weapon.copy();
        assertEquals(0, separate.cooldown());
        assertTrue(separate.advance(true, 5, 40, 3, 0));
        assertEquals(119, restored.cooldown());
        assertThrows(IllegalArgumentException.class, () -> weapon("unknown", 1, 2));
    }

    private static RangedWeaponComponent weapon(String kind, int charge, int interval) {
        McBootstrap.ensureBootstrap();
        var json = JsonParser.parseString("""
                {"kind":"%s","chargeTicks":%d,"intervalTicks":%d,"range":40,
                 "damage":26,"powerCost":2,"heat":6}
                """.formatted(kind, charge, interval)).getAsJsonObject();
        return (RangedWeaponComponent) ComponentFactory.createFromJson(RangedWeaponComponent.TYPE, json);
    }
}
