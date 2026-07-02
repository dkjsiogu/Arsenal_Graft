package com.arsenalgraft.client.renderer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class VoidAspectBookInertiaTest {
    @Test
    void forwardAccelerationTrailsBooksBackwardAndThenSettles() {
        VoidAspectBookInertia.BodyState previous = new VoidAspectBookInertia.BodyState();
        VoidAspectBookInertia.BodyState current = new VoidAspectBookInertia.BodyState();

        VoidAspectBookInertia.stepBody(current,
                new VoidAspectBookInertia.Driver(0.26f, 0.0f, 0.0f, 0.26f, 0.0f, 0.0f, 0.0f));
        VoidAspectBookInertia.Motion moving = VoidAspectBookInertia.sampleBody(previous, current, 1, 3, 1.0f);

        assertTrue(moving.offset().z > 0.02f);
        assertTrue(moving.pitchDegrees() > 1.0f);
        assertTrue(moving.energy() > 0.0f);

        for (int i = 0; i < 50; i++) {
            previous = current.copy();
            VoidAspectBookInertia.stepBody(current,
                    new VoidAspectBookInertia.Driver(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f));
        }
        VoidAspectBookInertia.Motion settled = VoidAspectBookInertia.sampleBody(previous, current, 1, 3, 1.0f);
        assertTrue(Math.abs(settled.offset().z) < Math.abs(moving.offset().z));
        assertTrue(settled.energy() < moving.energy());
    }

    @Test
    void sideBooksReceiveDifferentInertialRollFromBodyMotion() {
        VoidAspectBookInertia.BodyState previous = new VoidAspectBookInertia.BodyState();
        VoidAspectBookInertia.BodyState current = new VoidAspectBookInertia.BodyState();

        VoidAspectBookInertia.stepBody(current,
                new VoidAspectBookInertia.Driver(0.0f, 0.22f, 0.0f, 0.0f, 0.22f, 0.0f, 9.0f));

        VoidAspectBookInertia.Motion left = VoidAspectBookInertia.sampleBody(previous, current, 0, 3, 1.0f);
        VoidAspectBookInertia.Motion right = VoidAspectBookInertia.sampleBody(previous, current, 2, 3, 1.0f);

        assertTrue(left.offset().x < 0.0f);
        assertTrue(right.offset().x < 0.0f);
        assertTrue(Math.abs(left.rollDegrees() - right.rollDegrees()) > 0.2f);
    }

    @Test
    void aimTurnsTowardTargetInsteadOfSnapping() {
        VoidAspectBookInertia.AimState state = new VoidAspectBookInertia.AimState();
        state.init = true;

        VoidAspectBookInertia.stepAim(state, 90.0f, -24.0f, 1.0f);
        float firstYaw = state.yawDegrees;
        float firstStrength = state.strength;

        assertTrue(firstYaw > 0.0f && firstYaw < 90.0f);
        assertTrue(firstStrength > 0.0f && firstStrength < 1.0f);

        for (int i = 0; i < 12; i++) {
            VoidAspectBookInertia.stepAim(state, 90.0f, -24.0f, 1.0f);
        }

        assertTrue(state.yawDegrees > firstYaw);
        assertTrue(state.yawDegrees < 92.0f);
        assertTrue(state.strength > firstStrength);
    }
}
