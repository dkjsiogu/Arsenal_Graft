package com.arsenalgraft.body.organ;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BodyMovementPrimitiveTest {
    @Test
    void grantIsIdempotentAndCanBeRevoked() {
        AttributeInstance flight = new AttributeInstance(NeoForgeMod.CREATIVE_FLIGHT, ignored -> {});
        ArcaneWingsBehavior.updateGrant(flight, true);
        ArcaneWingsBehavior.updateGrant(flight, true);
        assertEquals(1, flight.getModifiers().size());
        assertEquals(1, flight.getValue());
        ArcaneWingsBehavior.updateGrant(flight, false);
        assertEquals(0, flight.getValue());
    }

    @Test
    void removingWingsPreservesOtherModsGrantAndRespectsTheirVeto() {
        AttributeInstance flight = new AttributeInstance(NeoForgeMod.CREATIVE_FLIGHT, ignored -> {});
        ResourceLocation other = ResourceLocation.fromNamespaceAndPath("test", "flight");
        flight.addTransientModifier(new AttributeModifier(other, 1, AttributeModifier.Operation.ADD_VALUE));
        ArcaneWingsBehavior.updateGrant(flight, true);
        ArcaneWingsBehavior.updateGrant(flight, false);
        assertTrue(flight.hasModifier(other));
        assertEquals(1, flight.getValue());
        flight.addTransientModifier(new AttributeModifier(ResourceLocation.fromNamespaceAndPath("test", "veto"),
                -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        ArcaneWingsBehavior.updateGrant(flight, true);
        assertEquals(0, flight.getValue());
    }

    @Test
    void inactiveDeadAndExhaustedBodiesCannotKeepTheGrant() {
        assertTrue(ArcaneWingsBehavior.canGrant(true, true, 10, false));
        assertFalse(ArcaneWingsBehavior.canGrant(true, true, 9.99, false));
        assertTrue(ArcaneWingsBehavior.canGrant(true, true, 0.5, true));
        assertFalse(ArcaneWingsBehavior.canGrant(true, true, 0.49, true));
        assertFalse(ArcaneWingsBehavior.canGrant(false, true, 100, true));
        assertFalse(ArcaneWingsBehavior.canGrant(true, false, 100, true));
    }

    @Test
    void sustainedSprintNeverCompoundsTheBaseSpeed() {
        var speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
        speed.setBaseValue(0.1);
        for (int tick = 0; tick < 1000; tick++) ArcaneSprintBehavior.updateBoost(speed, true);
        assertEquals(0.1, speed.getBaseValue(), 0.000001);
        assertEquals(0.14, speed.getValue(), 0.000001);
        assertEquals(1, speed.getModifiers().size());
        ArcaneSprintBehavior.updateBoost(speed, false);
        assertEquals(0.1, speed.getValue(), 0.000001);
    }

    @Test
    void stoppingPreservesOtherSpeedSources() {
        var speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
        speed.setBaseValue(0.1);
        var other = ResourceLocation.fromNamespaceAndPath("test", "speed");
        speed.addTransientModifier(new AttributeModifier(other, 0.02, AttributeModifier.Operation.ADD_VALUE));
        ArcaneSprintBehavior.updateBoost(speed, true);
        ArcaneSprintBehavior.updateBoost(speed, false);
        assertTrue(speed.hasModifier(other));
        assertEquals(0.12, speed.getValue(), 0.000001);
    }

    @Test
    void activeAliveSprintingAndSufficientEnergyAreAllRequired() {
        assertTrue(ArcaneSprintBehavior.canSprint(true, true, true, 0.2));
        assertFalse(ArcaneSprintBehavior.canSprint(true, true, true, 0.19));
        assertFalse(ArcaneSprintBehavior.canSprint(false, true, true, 100));
        assertFalse(ArcaneSprintBehavior.canSprint(true, false, true, 100));
        assertFalse(ArcaneSprintBehavior.canSprint(true, true, false, 100));
    }
}
