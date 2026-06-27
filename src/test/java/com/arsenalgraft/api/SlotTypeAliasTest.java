package com.arsenalgraft.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlotTypeAliasTest {

    @Test
    void torsoAliasMapsToChest() {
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
