package com.arsenalgraft.chrono;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 以太相时间场纯数学测试:场强公式、边界、确定性跳 tick。
 *
 * <p>新 Java 原语(时间缓滞核心)的独立测试,按测试登记制登记在
 * {@code TestGrowthPolicyTest.REGISTERED_CLASSES}。</p>
 */
class AetherPhaseTimeFieldTest {

    @Test
    void movingAndRemovingOverlappingFieldsUpdatesChunkAndDimensionLookups() {
        UUID weak = UUID.randomUUID(), strong = UUID.randomUUID();
        try {
            AetherPhaseTimeFieldRuntime.updateField(weak, Level.OVERWORLD, new Vec3(-17, 0, 0), 0.4);
            AetherPhaseTimeFieldRuntime.updateField(strong, Level.OVERWORLD, new Vec3(-15, 0, 0), 1);
            double both = AetherPhaseTimeFieldRuntime.timeScaleAt(Level.OVERWORLD, -17, 0, 0, null);
            double excludingStrong = AetherPhaseTimeFieldRuntime.timeScaleAt(Level.OVERWORLD, -17, 0, 0, strong);
            assertTrue(both < excludingStrong && excludingStrong < 1);
            AetherPhaseTimeFieldRuntime.updateField(strong, Level.NETHER, new Vec3(65, 0, 0), 1);
            assertEquals(excludingStrong, AetherPhaseTimeFieldRuntime.timeScaleAt(Level.OVERWORLD, -17, 0, 0, null));
            assertEquals(1, AetherPhaseTimeFieldRuntime.timeScaleAt(Level.NETHER, -17, 0, 0, null));
            assertTrue(AetherPhaseTimeFieldRuntime.timeScaleAt(Level.NETHER, 63, 0, 0, null) < 1);
            AetherPhaseTimeFieldRuntime.remove(strong);
            assertEquals(1, AetherPhaseTimeFieldRuntime.timeScaleAt(Level.NETHER, 63, 0, 0, null));
        } finally {
            AetherPhaseTimeFieldRuntime.remove(weak);
            AetherPhaseTimeFieldRuntime.remove(strong);
        }
    }

    @Test
    void centerIsSlowestButNotZero() {
        AetherPhaseTimeField field = new AetherPhaseTimeField(8.0, 0.05);
        double center = field.scaleAt(0, 0, 0, 0, 0, 0);
        assertEquals(0.05, center, 1e-9);
        assertTrue(center > 0.0);
    }

    @Test
    void boundaryReturnsFullSpeed() {
        AetherPhaseTimeField field = new AetherPhaseTimeField(8.0, 0.05);
        double edge = field.scaleAt(0, 0, 0, 8.0, 0, 0);
        assertEquals(1.0, edge, 1e-9);
        assertTrue(field.contains(0, 0, 0, 7.99, 0, 0));
        assertFalse(field.contains(0, 0, 0, 8.01, 0, 0));
    }

    @Test
    void closerIsSlower() {
        AetherPhaseTimeField field = new AetherPhaseTimeField(8.0, 0.05);
        double near = field.scaleAt(0, 0, 0, 1, 0, 0);
        double far = field.scaleAt(0, 0, 0, 6, 0, 0);
        assertTrue(near < far, "越靠近中心应该越慢");
    }

    @Test
    void suppressionChanceIsComplementOfScale() {
        AetherPhaseTimeField field = new AetherPhaseTimeField(8.0, 0.05);
        assertEquals(0.0, field.suppressionChance(1.0), 1e-9);
        assertEquals(0.5, field.suppressionChance(0.5), 1e-9);
        assertEquals(0.95, field.suppressionChance(0.05), 1e-9);
    }

    @Test
    void shortWindowsAdvanceAtTheRequestedRateInsteadOfFreezingForMinutes() {
        for (long identity : new long[]{0, 1009, 941357, Long.MIN_VALUE}) {
            for (double scale : new double[]{0.05, 0.25, 0.5, 0.9}) {
                int advanced = 0;
                for (int tick = 1234; tick < 1434; tick++) {
                    if (!AetherPhaseTimeField.shouldSuppressTick(identity, tick, scale)) advanced++;
                }
                assertEquals(200 * scale, advanced, 3, "identity=" + identity + ", scale=" + scale);
            }
        }
    }

    @Test
    void fullSpeedAndZeroSpeedAreExactAtEveryPhase() {
        for (long tick : new long[]{0, -1, 9999, 10000, Long.MAX_VALUE}) {
            assertFalse(AetherPhaseTimeField.shouldSuppressTick(37, tick, 1));
            assertTrue(AetherPhaseTimeField.shouldSuppressTick(37, tick, 0));
        }
    }

    @Test
    void slowestFieldStillMakesProgressInEveryShortWindow() {
        int gap = 0;
        for (int tick = 0; tick < 10000; tick++) {
            if (AetherPhaseTimeField.shouldSuppressTick(617, tick, 0.05)) gap++;
            else gap = 0;
            assertTrue(gap < 40, "不能连续冻结两秒以上");
        }
    }
}
