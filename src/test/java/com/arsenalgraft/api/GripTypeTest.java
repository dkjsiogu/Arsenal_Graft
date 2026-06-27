package com.arsenalgraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GripType 纯逻辑测试 —— 不依赖 Minecraft Bootstrap。
 */
class GripTypeTest {

    @Test
    void fromIdRoundTrip() {
        for (GripType type : GripType.values()) {
            assertEquals(type, GripType.fromId(type.getId()),
                    "fromId(getId()) 应还原同一枚举: " + type);
        }
    }

    @Test
    void unknownIdFallsBackToWeaponActive() {
        assertEquals(GripType.WEAPON_ACTIVE, GripType.fromId("nonexistent"));
        assertEquals(GripType.WEAPON_ACTIVE, GripType.fromId(""));
    }

    @Test
    void capabilityFlagsAreConsistent() {
        // 主动武器:仅参与攻击
        assertTrue(GripType.WEAPON_ACTIVE.canAttack());
        assertFalse(GripType.WEAPON_ACTIVE.triggersPassive());
        assertFalse(GripType.WEAPON_ACTIVE.canCast());

        // 虚握:仅触发被动
        assertFalse(GripType.PHANTOM_GRIP.canAttack());
        assertTrue(GripType.PHANTOM_GRIP.triggersPassive());
        assertFalse(GripType.PHANTOM_GRIP.canCast());

        // 施法聚焦:仅施法
        assertTrue(GripType.CASTING_FOCUS.canCast());
        assertFalse(GripType.CASTING_FOCUS.canAttack());
        assertFalse(GripType.CASTING_FOCUS.triggersPassive());

        // 混合:攻击 + 被动
        assertTrue(GripType.HYBRID.canAttack());
        assertTrue(GripType.HYBRID.triggersPassive());
    }

    @Test
    void translationKeyFormat() {
        assertEquals("grip_type.arsenalgraft.weapon_active", GripType.WEAPON_ACTIVE.getTranslationKey());
    }
}
