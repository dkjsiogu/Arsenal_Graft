package com.arsenalgraft.body;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 槽位容量表:基准值/容量授予(三头六臂)合成/卸载预演的纯数据断言。 */
class SlotCapacityTest {

    @Test
    void headHoldsSingleGraft() {
        assertEquals(1, SlotCapacity.baseCapacity(SlotType.HEAD));
        assertEquals(1, SlotCapacity.effectiveCapacity(SlotType.HEAD, List.of()));
    }

    @Test
    void handsHoldTwoByDefault() {
        assertEquals(2, SlotCapacity.baseCapacity(SlotType.HAND));
    }

    @Test
    void sixArmsGrantsExtraHandCapacity() {
        ModificationTemplate sixArms = template("heterograft_six_arms",
                Map.of(SlotType.HAND, 4));

        assertEquals(6, SlotCapacity.effectiveCapacity(SlotType.HAND, List.of(sixArms)));
        assertEquals(2, SlotCapacity.effectiveCapacity(SlotType.CHEST, List.of(sixArms)));
    }

    @Test
    void universalIsUnbounded() {
        assertEquals(Integer.MAX_VALUE, SlotCapacity.effectiveCapacity(SlotType.UNIVERSAL, List.of()));
    }

    @Test
    void grantsAccumulateAcrossTemplates() {
        ModificationTemplate sixArms = template("a", Map.of(SlotType.HAND, 4));
        ModificationTemplate phantomGrip = template("b", Map.of(SlotType.HAND, 2));

        assertEquals(8, SlotCapacity.effectiveCapacity(SlotType.HAND, List.of(sixArms, phantomGrip)));
    }

    private static ModificationTemplate template(String path, Map<SlotType, Integer> expands) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", path))
                .expandsSlotAll(expands)
                .build();
    }
}
