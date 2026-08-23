package com.arsenalgraft.energy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 以太相功率总线的回归测试。
 *
 * <p>守住两条:输出功率随引擎等级单调增长,以及成长曲线的标定点——
 * Lv3 带不动全部三支转化器、Lv4 能带动。这条标定一旦漂移,
 * "前期要在转化器之间取舍"这个玩法就悄悄消失了,而实机上极难察觉。</p>
 */
class AetherPhaseEngineOutputTest {

    @Test
    void outputGrowsWithEngineLevelAndIsZeroWithoutEngine() {
        assertEquals(0.0, AetherPhaseEngineOutput.outputFor(0), 1e-9);
        assertEquals(0.0, AetherPhaseEngineOutput.outputFor(-3), 1e-9);
        assertEquals(AetherPhaseEngineOutput.BASE_OUTPUT, AetherPhaseEngineOutput.outputFor(1), 1e-9);
        double prev = 0.0;
        for (int level = 1; level <= 5; level++) {
            double out = AetherPhaseEngineOutput.outputFor(level);
            assertTrue(out > prev, "Lv" + level + " 输出未超过上一级");
            prev = out;
        }
    }

    @Test
    void levelThreeCannotRunEveryConverterButLevelFourCan() {
        // 前期必须在转化器之间取舍,Lv4 之后才能全开——这就是"提高输出功率"的玩法内容。
        assertTrue(AetherPhaseEngineOutput.outputFor(3) < AetherPhaseEngineOutput.ALL_CONVERTERS_DEMAND,
                "Lv3 不该带得动全部三支转化器");
        assertTrue(AetherPhaseEngineOutput.outputFor(4) >= AetherPhaseEngineOutput.ALL_CONVERTERS_DEMAND,
                "Lv4 该带得动全部三支转化器");
    }
}
