package com.arsenalgraft.client.renderer;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoidAspectCastingPoseTest {
    @Test
    void allTargetedBooksEnterCastingPose() {
        Vector3f base = new Vector3f(0.0f, 0.0f, 0.0f);

        VoidAspectCastingPose.Pose primary = VoidAspectCastingPose.resolve(0, 3, base, 1.0f, true, 40.0f);
        VoidAspectCastingPose.Pose center = VoidAspectCastingPose.resolve(1, 3, base, 1.0f, false, 40.0f);
        VoidAspectCastingPose.Pose right = VoidAspectCastingPose.resolve(2, 3, base, 1.0f, false, 40.0f);

        assertCastingPose(primary, base);
        assertCastingPose(center, base);
        assertCastingPose(right, base);
        assertTrue(primary.beamAlpha() > center.beamAlpha());
        assertTrue(primary.bookScale() > center.bookScale());
        assertTrue(primary.activeWeight() > center.activeWeight());
    }

    @Test
    void sideBooksPushOutwardFromHarnessWhenCasting() {
        Vector3f base = new Vector3f(0.0f, 0.0f, 0.0f);

        VoidAspectCastingPose.Pose left = VoidAspectCastingPose.resolve(0, 3, base, 1.0f, false, 0.0f);
        VoidAspectCastingPose.Pose right = VoidAspectCastingPose.resolve(2, 3, base, 1.0f, false, 0.0f);

        assertTrue(left.anchor().x > base.x);
        assertTrue(right.anchor().x < base.x);
        assertEquals(0.0f, VoidAspectCastingPose.resolve(1, 3, base, 1.0f, false, 0.0f).anchor().x, 0.0001f);
    }

    @Test
    void idleNonSelectedBookStaysQuiet() {
        Vector3f base = new Vector3f(0.2f, -0.3f, 0.4f);

        VoidAspectCastingPose.Pose idle = VoidAspectCastingPose.resolve(1, 3, base, 0.0f, false, 20.0f);

        assertEquals(base.x, idle.anchor().x, 0.0001f);
        assertEquals(base.y, idle.anchor().y, 0.0001f);
        assertEquals(base.z, idle.anchor().z, 0.0001f);
        assertEquals(0.0f, idle.moteAlpha(), 0.0001f);
        assertTrue(idle.beamAlpha() < 0.30f);
        assertTrue(idle.bookScale() <= 0.50f);
    }

    private static void assertCastingPose(VoidAspectCastingPose.Pose pose, Vector3f base) {
        assertTrue(pose.anchor().y < base.y - 0.08f);
        assertTrue(pose.anchor().z > base.z + 0.13f);
        assertTrue(pose.beamAlpha() >= 0.50f);
        assertTrue(pose.beamWidth() >= 0.013f);
        assertTrue(pose.moteAlpha() >= 0.42f);
        assertTrue(pose.glyphAlpha() >= 0.60f);
        assertTrue(pose.bookScale() >= 0.57f);
        assertTrue(pose.activeWeight() > 0.70f);
    }
}
