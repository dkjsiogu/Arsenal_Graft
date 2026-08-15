package com.arsenalgraft.combat;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 怪物侧后期压力的纯函数面:威胁度合成、指数成长曲线、精英概率与词缀抽签。
 *
 * <p>需要 {@code ServerLevel} / 活的 {@code Monster} 的路径(属性修饰符、发光、反伤投递)
 * 由实机验证;这里锁住所有可以在 JUnit 里锁住的数值契约。</p>
 */
class MonsterPressureScalingTest {

    @AfterEach
    void resetTuning() {
        MonsterPressureTuning.reset();
    }

    @Test
    void pressureCombinesTimeAndDistanceWithSoftCaps() {
        // 开局出生点:威胁度 0。
        assertEquals(0.0D, MonsterPressureScaling.pressureFromFactors(0.0D, 0.0D));
        // 双因子各到软上限:威胁度封顶 1。
        assertEquals(1.0D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays(), MonsterPressureTuning.softCapDistance()));
        // 超软上限不再涨。
        assertEquals(1.0D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays() * 3.0D,
                MonsterPressureTuning.softCapDistance() * 3.0D));
        // 时间占 60%:满时间、零距离 = 0.6。
        assertEquals(0.6D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays(), 0.0D), 1e-9);
        // 距离占 40%:零时间、满距离 = 0.4。
        assertEquals(0.4D, MonsterPressureScaling.pressureFromFactors(
                0.0D, MonsterPressureTuning.softCapDistance()), 1e-9);
    }

    @Test
    void growthCurveIsExponentialAndBounded() {
        assertEquals(0.0D, MonsterPressureScaling.growth(0.0D), 1e-9);
        assertEquals(1.0D, MonsterPressureScaling.growth(1.0D), 1e-9);
        // 指数曲线:中点低于线性 0.5,后段加速。
        assertTrue(MonsterPressureScaling.growth(0.5D) > 0.3D, "中点不该塌下去");
        assertTrue(MonsterPressureScaling.growth(0.5D) < 0.45D, "指数曲线中点低于线性");
        assertTrue(MonsterPressureScaling.growth(0.75D) > 0.55D);
        // 输入越界被夹回 0..1。
        assertEquals(1.0D, MonsterPressureScaling.growth(2.0D), 1e-9);
        assertEquals(0.0D, MonsterPressureScaling.growth(-1.0D), 1e-9);
    }

    @Test
    void eliteChanceStartsLowAndCapsAtTuningCeiling() {
        assertEquals(0.02D, MonsterPressureScaling.eliteChance(0.0D, 0.0D), 1e-9);
        double capped = MonsterPressureScaling.eliteChance(5000.0D, 1.0D);
        assertEquals(MonsterPressureTuning.eliteChanceMax(), capped, 1e-9);
        // 同威胁度下天数越多,精英越多。
        assertTrue(MonsterPressureScaling.eliteChance(10.0D, 0.5D)
                < MonsterPressureScaling.eliteChance(30.0D, 0.5D));
    }

    @Test
    void affixRollIsDistinctAndCountMatchesTier() {
        for (int count = 1; count <= 3; count++) {
            RandomSource random = RandomSource.create(1234L + count);
            List<MonsterPressureScaling.MonsterEliteAffix> rolled =
                    MonsterPressureScaling.MonsterEliteAffix.roll(random, count);
            assertEquals(count, rolled.size());
            Set<MonsterPressureScaling.MonsterEliteAffix> distinct = new HashSet<>(rolled);
            assertEquals(count, distinct.size(), "同一精英不应重复抽到同一词缀");
        }
        // 阶数封顶:给 99 阶也只抽满词缀池。
        assertEquals(MonsterPressureScaling.MonsterEliteAffix.values().length,
                MonsterPressureScaling.MonsterEliteAffix.roll(RandomSource.create(9L), 99).size());
    }

    @Test
    void tuningSanitizesInvalidValuesPerField() {
        MonsterPressureTuning.accept(new MonsterPressureTuning.Values(
                false, -1.0D, 0.0D, 0.5D, 3.0D, 2.0D));

        assertFalse(MonsterPressureTuning.enabled(), "enabled 原样接受");
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDays(),
                MonsterPressureTuning.softCapDays(), "负天数回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDistance(),
                MonsterPressureTuning.softCapDistance(), "零距离回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.healthScaleMax(),
                MonsterPressureTuning.healthScaleMax(), "<1 的生命乘数回退默认");
        assertEquals(3.0D, MonsterPressureTuning.damageScaleMax(), "合法伤害乘数保留");
        assertEquals(MonsterPressureTuning.DEFAULTS.eliteChanceMax(),
                MonsterPressureTuning.eliteChanceMax(), ">1 的概率回退默认");
    }
}
