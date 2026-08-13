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
        // 30 件大构筑目标:HEAD 基础 3(原 1)。
        assertEquals(3, SlotCapacity.baseCapacity(SlotType.HEAD));
        assertEquals(3, SlotCapacity.effectiveCapacity(SlotType.HEAD, List.of()));
    }

    @Test
    void handsHoldTwoByDefault() {
        // 30 件大构筑目标:HAND 基础 6(原 2)。
        assertEquals(6, SlotCapacity.baseCapacity(SlotType.HAND));
    }

    @Test
    void sixArmsGrantsExtraHandCapacity() {
        ModificationTemplate sixArms = template("heterograft_six_arms",
                Map.of(SlotType.HAND, 4));

        // 30 件大构筑目标:HAND 基础 6 + 六臂 4 = 10(原 2+4=6)。
        assertEquals(10, SlotCapacity.effectiveCapacity(SlotType.HAND, List.of(sixArms)));
        assertEquals(5, SlotCapacity.effectiveCapacity(SlotType.CHEST, List.of(sixArms)));
    }

    @Test
    void universalIsUnbounded() {
        assertEquals(Integer.MAX_VALUE, SlotCapacity.effectiveCapacity(SlotType.UNIVERSAL, List.of()));
    }

    @Test
    void grantsAccumulateAcrossTemplates() {
        ModificationTemplate sixArms = template("a", Map.of(SlotType.HAND, 4));
        ModificationTemplate phantomGrip = template("b", Map.of(SlotType.HAND, 2));

        assertEquals(12, SlotCapacity.effectiveCapacity(SlotType.HAND, List.of(sixArms, phantomGrip)));
    }

    private static ModificationTemplate template(String path, Map<SlotType, Integer> expands) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", path))
                .expandsSlotAll(expands)
                .build();
    }
}
