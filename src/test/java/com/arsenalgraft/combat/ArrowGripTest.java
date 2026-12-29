package com.arsenalgraft.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArrowGripTest {
    private static final AABB PLAYER = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);

    private static boolean catchable(Vec3 from, Vec3 motion) {
        return ArrowGrip.approaching(PLAYER, FORWARD, from, motion, ArrowGrip.REACH);
    }

    @Test void frontConeAlsoCatchesFastArrowsCrossingTheBoundaryBetweenTicks() {
        assertTrue(catchable(new Vec3(0, 1.3, 1.8), new Vec3(0, 0, -1.2)));
        assertTrue(catchable(new Vec3(0, 0.5, 3.1), new Vec3(0, 0, -2.9)));
        assertTrue(catchable(new Vec3(1.3, 1, 1.2), new Vec3(-1.3, 0, -1.2)));
        assertFalse(catchable(new Vec3(0, 1, 6), new Vec3(0, 0, -2.9)));
    }

    @Test void aMissOrAnArrowMovingAwayIsNeverCollected() {
        assertFalse(catchable(new Vec3(0, 1, -1), FORWARD));
        assertFalse(catchable(new Vec3(0, 1, 1), FORWARD));
        assertFalse(catchable(new Vec3(1.9, 1.3, 0.45), new Vec3(-2, 0, -0.5)));
        assertFalse(catchable(new Vec3(1, 1, 2), new Vec3(0, 0, -1)));
        assertFalse(catchable(new Vec3(0, 3, 2), new Vec3(0, 0, -1)));
        assertFalse(catchable(new Vec3(0, 1, 1), Vec3.ZERO));
        assertFalse(catchable(new Vec3(0, 1, 1), new Vec3(0, 0, Double.NaN)));
    }
}
