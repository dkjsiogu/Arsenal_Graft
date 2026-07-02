package com.arsenalgraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SlotFilter 纯逻辑测试(id 往返 / 回退 / 翻译键)。
 *
 * accepts(ItemStack) 的判定依赖真实物品,见 ComponentItemRoundTripTest。
 */
class SlotFilterTest {

    @Test
    void fromIdRoundTrip() {
        for (SlotFilter filter : SlotFilter.values()) {
            assertEquals(filter, SlotFilter.fromId(filter.getId()),
                    "fromId(getId()) 应还原同一枚举: " + filter);
        }
    }

    @Test
    void nullOrEmptyFallsBackToAny() {
        assertEquals(SlotFilter.ANY, SlotFilter.fromId(null));
        assertEquals(SlotFilter.ANY, SlotFilter.fromId(""));
    }

    @Test
    void unknownIdFallsBackToAny() {
        assertEquals(SlotFilter.ANY, SlotFilter.fromId("bogus"));
    }

    @Test
    void translationKeyFormat() {
        assertEquals("slot_filter.arsenalgraft.weapon", SlotFilter.WEAPON.getTranslationKey());
        assertEquals("slot_filter.arsenalgraft.shield", SlotFilter.SHIELD.getTranslationKey());
        assertEquals("slot_filter.arsenalgraft.spell_book", SlotFilter.SPELL_BOOK.getTranslationKey());
    }
}
