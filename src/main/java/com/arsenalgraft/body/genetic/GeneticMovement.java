package com.arsenalgraft.body.genetic;

import com.arsenalgraft.component.impl.GeneticComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;

/** 惯性控制的具名权限与有限加速；从不覆写原版或外部飞行来源。 */
public final class GeneticMovement {
    public static final ResourceLocation FLIGHT = ResourceLocation.parse("arsenalgraft:genetic_flight");
    private static final ResourceLocation STRIDE = ResourceLocation.parse("arsenalgraft:genetic_stride");
    private static final ResourceLocation JUMP = ResourceLocation.parse("arsenalgraft:genetic_jump");
    private static final ResourceLocation LANDING = ResourceLocation.parse("arsenalgraft:genetic_landing");

    private GeneticMovement() {}

    public static void refresh(Player player) {
        if (player.level().isClientSide) return;
        var organ = GeneticRuntime.find(player, GeneticComponent.Kind.INERTIA);
        int level = organ == null ? 0 : organ.getLevel();
        GeneticComponent component = organ == null ? null : (GeneticComponent) organ.getComponent(GeneticComponent.TYPE);
        boolean able = component != null && player.isAlive() && !component.fatigued()
                && player.getFoodData().getFoodLevel() > 6;
        update(player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT), FLIGHT, able && level >= 2 ? 1 : 0,
                AttributeModifier.Operation.ADD_VALUE);
        update(player.getAttribute(Attributes.MOVEMENT_SPEED), STRIDE, able ? 0.15 + 0.05 * level : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        update(player.getAttribute(Attributes.JUMP_STRENGTH), JUMP, able ? 0.15 + 0.025 * level : 0,
                AttributeModifier.Operation.ADD_VALUE);
        update(player.getAttribute(Attributes.SAFE_FALL_DISTANCE), LANDING, able ? 4 + level : 0,
                AttributeModifier.Operation.ADD_VALUE);
        stopUnsupportedFlight(player);
    }

    public static void release(Player player) {
        update(player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT), FLIGHT, 0, AttributeModifier.Operation.ADD_VALUE);
        update(player.getAttribute(Attributes.MOVEMENT_SPEED), STRIDE, 0, AttributeModifier.Operation.ADD_VALUE);
        update(player.getAttribute(Attributes.JUMP_STRENGTH), JUMP, 0, AttributeModifier.Operation.ADD_VALUE);
        update(player.getAttribute(Attributes.SAFE_FALL_DISTANCE), LANDING, 0, AttributeModifier.Operation.ADD_VALUE);
        stopUnsupportedFlight(player);
    }

    public static boolean controlsFlight(Player player) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        return player.mayFly() && flight != null && flight.hasModifier(FLIGHT)
                && !player.isCreative() && !player.isSpectator();
    }

    /** 有限加速度保留转弯惯性；潜行急停并缓降，潜行加跳跃悬停。 */
    public static Vec3 nextVelocity(Vec3 current, Vec3 forward, Vec3 look, float strafe, float advance,
                                    boolean sprint, boolean brake, boolean jump, int level) {
        Vec3 right = new Vec3(forward.z, 0, -forward.x);
        Vec3 wanted;
        double acceleration;
        if (brake) {
            wanted = new Vec3(0, jump ? 0 : -0.16, 0);
            acceleration = 0.28;
        } else {
            boolean thrust = sprint && advance > 0;
            Vec3 direction = (thrust ? look : forward).scale(advance).add(right.scale(strafe));
            if (jump) direction = direction.add(0, 1, 0);
            double maximum = thrust ? maxSpeed(level) : 0.28;
            wanted = direction.lengthSqr() > 1 ? direction.normalize().scale(maximum) : direction.scale(maximum);
            acceleration = thrust ? 0.055 + level * 0.018 : 0.07;
        }
        Vec3 change = wanted.subtract(current);
        if (change.length() > acceleration) change = change.normalize().scale(acceleration);
        Vec3 result = current.add(change);
        return result.length() > maxSpeed(level) ? result.normalize().scale(maxSpeed(level)) : result;
    }

    public static double maxSpeed(int level) { return Math.min(1.8, 0.4 + Math.max(1, level) * 0.28); }

    public static void update(AttributeInstance attribute, ResourceLocation id, double amount,
                              AttributeModifier.Operation operation) {
        if (attribute == null) return;
        AttributeModifier old = attribute.getModifier(id);
        if (old != null && old.amount() == amount && old.operation() == operation) return;
        attribute.removeModifier(id);
        if (amount != 0) attribute.addTransientModifier(new AttributeModifier(id, amount, operation));
    }

    private static void stopUnsupportedFlight(Player player) {
        if (!player.mayFly() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }
}
