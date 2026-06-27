package com.arsenalgraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SlotType 纯逻辑测试 —— 不依赖 Minecraft Bootstrap。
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
}
