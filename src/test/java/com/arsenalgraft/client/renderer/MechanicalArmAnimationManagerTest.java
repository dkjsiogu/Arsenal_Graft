package com.arsenalgraft.client.renderer;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MechanicalArmAnimationManagerTest {

    private static final int PLAYER_ID = 42;

    @AfterEach
    void clearState() {
        MechanicalArmAnimationManager.clearAnimation(PLAYER_ID);
    }

    @Test
    void smoothDeployReturnsZeroWithoutState() {
        MechanicalArmAnimationManager.clearAnimation(PLAYER_ID);

        assertEquals(0.0f, MechanicalArmAnimationManager.getDeployProgressSmooth(PLAYER_ID, 0.5f));
    }

    @Test
    void smoothDeployTracksAttackDeployState() {
        MechanicalArmAnimationManager.updateTick(10);
        MechanicalArmAnimationManager.playSwingAnimation(PLAYER_ID, 7, Vec3.ZERO, List.of());

        float first = MechanicalArmAnimationManager.getDeployProgressSmooth(PLAYER_ID, 0.0f);
        MechanicalArmAnimationManager.updateTick(11);
        MechanicalArmAnimationManager.tick();
        float next = MechanicalArmAnimationManager.getDeployProgressSmooth(PLAYER_ID, 0.5f);

        assertTrue(first > 0.0f);
        assertTrue(next > first);
    }
}
