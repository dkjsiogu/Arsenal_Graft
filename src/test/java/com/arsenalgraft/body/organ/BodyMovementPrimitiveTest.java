package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.genetic.GeneticMovement;
import com.arsenalgraft.component.ComponentFactory;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.support.McBootstrap;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BodyMovementPrimitiveTest {
    @Test
    void flightGrantIsIdempotentAndPreservesExternalSourcesAndVetoes() {
        AttributeInstance flight = new AttributeInstance(NeoForgeMod.CREATIVE_FLIGHT, ignored -> {});
        ArcaneWingsBehavior.updateGrant(flight, true);
        ArcaneWingsBehavior.updateGrant(flight, true);
        assertEquals(1, flight.getModifiers().size());
        assertEquals(1, flight.getValue());
        ArcaneWingsBehavior.updateGrant(flight, false);
        assertEquals(0, flight.getValue());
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
        GeneticMovement.update(flight, GeneticMovement.FLIGHT, 1, AttributeModifier.Operation.ADD_VALUE);
        GeneticMovement.update(flight, GeneticMovement.FLIGHT, 1, AttributeModifier.Operation.ADD_VALUE);
        assertEquals(0, flight.getValue());
        GeneticMovement.update(flight, GeneticMovement.FLIGHT, 0, AttributeModifier.Operation.ADD_VALUE);
        assertTrue(flight.hasModifier(other));
        assertFalse(flight.hasModifier(GeneticMovement.FLIGHT));
    }

    @Test
    void flightAndSprintRequireLiveActiveBodiesAndTheirOwnEnergyThresholds() {
        assertTrue(ArcaneWingsBehavior.canGrant(true, true, 10, false));
        assertFalse(ArcaneWingsBehavior.canGrant(true, true, 9.99, false));
        assertTrue(ArcaneWingsBehavior.canGrant(true, true, 0.5, true));
        assertFalse(ArcaneWingsBehavior.canGrant(true, true, 0.49, true));
        assertFalse(ArcaneWingsBehavior.canGrant(false, true, 100, true));
        assertFalse(ArcaneWingsBehavior.canGrant(true, false, 100, true));
        assertTrue(ArcaneSprintBehavior.canSprint(true, true, true, 0.2));
        assertFalse(ArcaneSprintBehavior.canSprint(true, true, true, 0.19));
        assertFalse(ArcaneSprintBehavior.canSprint(false, true, true, 100));
        assertFalse(ArcaneSprintBehavior.canSprint(true, false, true, 100));
        assertFalse(ArcaneSprintBehavior.canSprint(true, true, false, 100));
    }

    @Test
    void sustainedSprintNeverCompoundsTheBaseSpeedOrErasesExternalSources() {
        var speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
        speed.setBaseValue(0.1);
        for (int tick = 0; tick < 1000; tick++) ArcaneSprintBehavior.updateBoost(speed, true);
        assertEquals(0.1, speed.getBaseValue(), 0.000001);
        assertEquals(0.14, speed.getValue(), 0.000001);
        assertEquals(1, speed.getModifiers().size());
        ArcaneSprintBehavior.updateBoost(speed, false);
        assertEquals(0.1, speed.getValue(), 0.000001);
        var other = ResourceLocation.fromNamespaceAndPath("test", "speed");
        speed.addTransientModifier(new AttributeModifier(other, 0.02, AttributeModifier.Operation.ADD_VALUE));
        ArcaneSprintBehavior.updateBoost(speed, true);
        ArcaneSprintBehavior.updateBoost(speed, false);
        assertTrue(speed.hasModifier(other));
        assertEquals(0.12, speed.getValue(), 0.000001);
    }

    @Test
    void geneticFlightAcceleratesAndTurnsGraduallyAndCanBrakeToHover() {
        Vec3 forward = new Vec3(0, 0, 1), east = new Vec3(1, 0, 0);
        Vec3 first = GeneticMovement.nextVelocity(Vec3.ZERO, forward, forward, 0, 1, true, false, false, 2);
        assertTrue(first.z > 0 && first.z < 0.1, "加速必须经过真实过程");
        Vec3 speed = Vec3.ZERO;
        for (int tick = 0; tick < 100; tick++) speed = GeneticMovement.nextVelocity(speed, forward, forward, 0, 1, true, false, false, 2);
        assertEquals(GeneticMovement.maxSpeed(2), speed.length(), 0.000001);
        Vec3 turn = GeneticMovement.nextVelocity(speed, east, east, 0, 1, true, false, false, 2);
        assertTrue(turn.x > 0 && turn.z > 0.8, "转向保留原惯性");
        assertTrue(turn.subtract(speed).length() < 0.1);
        for (int tick = 0; tick < 20; tick++) turn = GeneticMovement.nextVelocity(turn, east, east, 0, 1, true, true, true, 2);
        assertEquals(0, turn.length(), 0.000001, "潜行与跳跃急停悬浮");
        Vec3 down = GeneticMovement.nextVelocity(Vec3.ZERO, forward, forward, 0, 0, false, true, false, 2);
        assertEquals(-0.16, down.y, 0.000001);
        Vec3 diagonal = Vec3.ZERO;
        for (int tick = 0; tick < 100; tick++) diagonal = GeneticMovement.nextVelocity(diagonal, forward, forward, 1, 1, true, false, true, 5);
        assertEquals(1.8, diagonal.length(), 0.000001, "斜向和攀升不能绕过终端速度");
        Vec3 left = GeneticMovement.nextVelocity(Vec3.ZERO, forward, forward, 1, 0, false, false, false, 2);
        assertTrue(left.x > 0 && left.z == 0);
    }

    @Test
    void metabolicFatigueRequiresFoodAndRealRecoveryAndInjuryLimitsHealing() {
        var gene = gene("reconstruction");
        assertTrue(gene.ready(7));
        assertFalse(gene.ready(6));
        float rested = gene.healingFraction(1);
        gene.injured(0.5f);
        assertTrue(gene.healingFraction(1) < rested / 5);
        gene.spend(100, 20);
        assertTrue(gene.fatigued());
        assertFalse(gene.ready(20));
        for (int tick = 0; tick < 100; tick++) gene.advance(true, false);
        assertEquals(100, gene.debt());
        assertEquals(0, gene.cooldown());
        assertEquals(rested, gene.healingFraction(1));
        for (int tick = 0; tick < 259; tick++) gene.advance(true, true);
        assertTrue(gene.fatigued(), "尚未达到恢复阈值");
        gene.advance(true, true);
        assertEquals(35, gene.debt(), 0.000001);
        assertTrue(gene.ready(20));
        gene.spend(4, 12);
        assertFalse(gene.ready(20));
        for (int tick = 0; tick < 12; tick++) gene.advance(false, true);
        assertTrue(gene.ready(20));
    }

    @Test
    void geneInstancesPreserveFatigueAndInjuryWithoutSharingNewManufactures() {
        var original = gene("muscle");
        original.spend(100, 12);
        original.injured(0.4f);
        original.setActive(false);
        var restored = (GeneticComponent) ComponentFactory.create(GeneticComponent.TYPE);
        restored.deserializeNBT(McBootstrap.provider(), original.serializeNBT(McBootstrap.provider()));
        assertEquals(GeneticComponent.Kind.MUSCLE, restored.kind());
        assertEquals(36, restored.damage());
        assertEquals(100, restored.debt());
        assertEquals(12, restored.cooldown());
        assertEquals(100, restored.injuryTicks());
        assertTrue(restored.fatigued());
        assertFalse(restored.isActive());
        var separate = (GeneticComponent) original.copy();
        assertEquals(0, separate.debt());
        assertEquals(0, separate.cooldown());
        assertEquals(0, separate.injuryTicks());
        assertFalse(separate.fatigued());
        assertEquals(restored.damage(), separate.damage());
        separate.spend(10, 2);
        assertEquals(100, restored.debt());
        assertThrows(IllegalArgumentException.class, () -> gene("unknown"));
    }

    private static GeneticComponent gene(String kind) {
        McBootstrap.ensureBootstrap();
        return (GeneticComponent) ComponentFactory.createFromJson(GeneticComponent.TYPE,
                JsonParser.parseString("{\"kind\":\"" + kind + "\",\"damage\":36}").getAsJsonObject());
    }
}
