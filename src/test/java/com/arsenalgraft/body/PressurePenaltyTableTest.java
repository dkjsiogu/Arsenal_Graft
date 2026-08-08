package com.arsenalgraft.body;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 压力惩罚映射表的结构断言:阈值顺序/档位边界/软档进度单调。 */
class PressurePenaltyTableTest {

    @Test
    void allPressuresHavePenaltyDefinitions() {
        for (BodyPressure pressure : BodyPressure.values()) {
            assertTrue(PressurePenaltyTable.handles(pressure),
                    pressure.id() + " 缺惩罚定义");
            assertTrue(PressurePenaltyTable.penalty(pressure) != null,
                    pressure.id() + " penalty() 返回 null");
        }
    }

    @Test
    void softThresholdStrictlyBelowHardThreshold() {
        for (BodyPressure pressure : BodyPressure.values()) {
            PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(pressure);
            assertTrue(penalty.softThreshold() > 0.0,
                    pressure.id() + " 软阈值必须为正");
            assertTrue(penalty.softThreshold() < penalty.hardThreshold(),
                    pressure.id() + " 软阈值必须小于硬阈值");
        }
    }

    @Test
    void tierBoundariesFollowThresholds() {
        PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(BodyPressure.HEAT);
        double soft = penalty.softThreshold();
        double hard = penalty.hardThreshold();
        assertEquals(PressurePenaltyTable.Tier.NONE, penalty.tier(soft - 0.01));
        assertEquals(PressurePenaltyTable.Tier.SOFT, penalty.tier(soft));
        assertEquals(PressurePenaltyTable.Tier.SOFT, penalty.tier(hard - 0.01));
        assertEquals(PressurePenaltyTable.Tier.HARD, penalty.tier(hard));
    }

    @Test
    void softnessRampsMonotonically() {
        for (BodyPressure pressure : BodyPressure.values()) {
            PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(pressure);
            assertEquals(0.0, penalty.softness(penalty.softThreshold() - 0.01), 1e-9);
            assertEquals(1.0, penalty.softness(penalty.hardThreshold()), 1e-9);
            double previous = -1.0;
            for (double s = penalty.softThreshold(); s <= penalty.hardThreshold(); s += 0.05) {
                double softness = penalty.softness(s);
                assertTrue(softness + 1e-9 >= previous,
                        pressure.id() + " softness 在 " + s + " 处回退");
                previous = softness;
            }
        }
    }

    @Test
    void handledPressureSignalsMatchesAllPressures() {
        assertEquals(4, PressurePenaltyTable.handledPressureSignals().size());
        for (BodyPressure pressure : BodyPressure.values()) {
            assertTrue(PressurePenaltyTable.handledPressureSignals().contains(pressure.signal()),
                    pressure.id() + " 信号未纳入 handledPressureSignals");
        }
    }
}
