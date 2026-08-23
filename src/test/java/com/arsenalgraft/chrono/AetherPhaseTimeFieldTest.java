package com.arsenalgraft.chrono;

import org.junit.jupiter.api.Test;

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
}