package com.arsenalgraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SlotType 纯逻辑测试 —— 不依赖 Minecraft Bootstrap。
 * 含旧数据迁移别名兼容(TORSO/body → CHEST)。
 */
class SlotTypeTest {

    @Test
    void fromIdRoundTrip() {
        for (SlotType type : SlotType.values()) {
            assertEquals(type, SlotType.fromId(type.getId()),
                    "fromId(getId()) 应还原同一枚举: " + type);
        }
    }

    @Test
    void unknownIdFallsBackToUniversal() {
        assertEquals(SlotType.UNIVERSAL, SlotType.fromId("bogus"));
    }

    @Test
    void translationKeyFormat() {
        assertEquals("slot_type.arsenalgraft.hand", SlotType.HAND.getTranslationKey());
    }

    @Test
    void legacyAliasesMapToCurrentSlots() {
        assertEquals(SlotType.CHEST, SlotType.fromId("TORSO"));
        assertEquals(SlotType.CHEST, SlotType.fromId("body"));
    }

    @Test
    void enumNamesAndIdsRoundTrip() {
        for (SlotType type : SlotType.values()) {
            assertEquals(type, SlotType.fromId(type.getId()));
            assertEquals(type, SlotType.fromId(type.name()));
        }
    }
}
