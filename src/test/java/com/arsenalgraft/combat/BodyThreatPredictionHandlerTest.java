package com.arsenalgraft.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyThreatPredictionHandlerTest {

    @Test
    void projectilePathThroughPlayerBoxIsThreatening() {
        AABB playerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);

        assertTrue(BodyThreatPredictionHandler.isProjectilePathThreatening(
                playerBox,
                new Vec3(-6.0, 1.0, 0.0),
                new Vec3(0.8, 0.0, 0.0)
        ));
    }

    @Test
    void projectileMovingAwayFromPlayerIsIgnored() {
        AABB playerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);

        assertFalse(BodyThreatPredictionHandler.isProjectilePathThreatening(
                playerBox,
                new Vec3(-2.0, 1.0, 0.0),
                new Vec3(-0.8, 0.0, 0.0)
        ));
    }

    @Test
    void nearlyStationaryProjectileIsIgnored() {
        AABB playerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);

        assertFalse(BodyThreatPredictionHandler.isProjectilePathThreatening(
                playerBox,
                new Vec3(-0.5, 1.0, 0.0),
                new Vec3(0.01, 0.0, 0.0)
        ));
    }

    @Test
    void meleeAttackerInsideReactionReachIsThreatening() {
        AABB playerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
        AABB attackerBox = new AABB(1.8, 0.0, -0.3, 2.4, 1.8, 0.3);

        assertTrue(BodyThreatPredictionHandler.isMeleeThreatening(playerBox, attackerBox, 2.0));
    }

    @Test
    void meleeAttackerOutsideReactionReachIsIgnored() {
        AABB playerBox = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
        AABB attackerBox = new AABB(4.8, 0.0, -0.3, 5.4, 1.8, 0.3);

        assertFalse(BodyThreatPredictionHandler.isMeleeThreatening(playerBox, attackerBox, 2.0));
    }
}
