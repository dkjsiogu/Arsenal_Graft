package com.arsenalgraft.body.genetic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventDispatcher;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.GeneticStatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 普通近战、真实位移和落地触发基因重击，碰撞始终受视线和阵营约束。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class GeneticCombat {
    private static final Map<UUID, Strike> STRIKES = new HashMap<>();
    private static final Map<UUID, Motion> MOTION = new HashMap<>();

    static {
        // 玩家级瞬态表在同文件自注册:登出/重生由
        // PlayerCleanupRegistry.runAll 统一派发,不再依赖别处的事件链记得清这两张表。
        com.arsenalgraft.body.PlayerCleanupRegistry.register("GeneticCombat", GeneticCombat::clear);
    }

    private GeneticCombat() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof LivingEntity target)) return;
        var gene = GeneticRuntime.component(player, GeneticComponent.Kind.MUSCLE);
        if (gene == null || !gene.ready(player.getFoodData().getFoodLevel()) || player.getAttackStrengthScale(0.5f) < 0.9f
                || !RangedWeaponRuntime.canDamage(player, target, true, true)) return;
        STRIKES.put(player.getUUID(), new Strike(target.getId(), player.level().getGameTime(), player.isSprinting(), player.fallDistance > 0.3));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0) return;
        if (event.getEntity() instanceof ServerPlayer victim) {
            for (var kind : GeneticComponent.Kind.values()) {
                var gene = GeneticRuntime.component(victim, kind);
                if (gene != null) gene.injured(event.getNewDamage() / victim.getMaxHealth());
            }
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || !event.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        Strike strike = STRIKES.remove(player.getUUID());
        if (strike == null || strike.target() != event.getEntity().getId() || strike.tick() != player.level().getGameTime()) return;
        var gene = GeneticRuntime.component(player, GeneticComponent.Kind.MUSCLE);
        if (gene == null || !gene.ready(player.getFoodData().getFoodLevel())) return;
        gene.spend(4, 12);
        player.causeFoodExhaustion(0.25f);
        float damage = amplify(player, GeneticRuntime.damage(player, gene.kind()), "genetic_strike");
        LivingEntity target = event.getEntity();
        if (target.isAlive()) hit(player, target, damage, strike.sprinting() ? 1.4 : 0.7);
        int level = GeneticRuntime.find(player, gene.kind()).getLevel();
        if (strike.sprinting() || strike.falling() || level >= 3)
            wave(player, target.position(), 2.5 + level * 0.35, damage * 0.4f, target, false);
        var network = PlayerBodySignalRuntime.network(player);
        network.pulse(BodySignal.ATTACK_REQUEST, 1, "genetic_strike", PlayerBodySignalRuntime.subject(target));
        GeneticRuntime.strain(player, 0.5, "genetic_strike");
        feedback(player, gene, GeneticStatePacket.Action.STRIKE, target.getBoundingBox().getCenter(), 1.5f + level * 0.25f);
    }

    public static void motion(ServerPlayer player, GeneticComponent gene, int level) {
        UUID id = player.getUUID();
        ResourceLocation dimension = player.level().dimension().location();
        Vec3 position = player.position();
        Motion previous = MOTION.get(id);
        Vec3 delta = previous == null || !previous.dimension().equals(dimension) ? Vec3.ZERO : position.subtract(previous.position());
        boolean credible = delta.length() <= GeneticMovement.maxSpeed(level) * 3 + 1;
        if (!credible) delta = Vec3.ZERO;
        double fallSpeed = previous == null || delta.y > 0 ? 0 : Math.max(previous.fallSpeed(), -delta.y);
        long fastAt = credible && delta.length() > 0.4 && player.getAbilities().flying && player.isSprinting()
                ? player.level().getGameTime() : previous == null || !credible || !previous.dimension().equals(dimension)
                ? Long.MIN_VALUE : previous.fastAt();
        Motion current = new Motion(dimension, position, delta, player.onGround(), player.onGround() ? 0 : fallSpeed, fastAt);
        MOTION.put(id, current);
        if (previous == null || !credible || !previous.dimension().equals(dimension) || !gene.ready(player.getFoodData().getFoodLevel())) return;
        if (player.onGround() && !previous.grounded() && fallSpeed > 0.65) {
            float damage = amplify(player, GeneticRuntime.damage(player, gene.kind()) * (float) Math.min(3, fallSpeed * 1.5), "genetic_landing");
            gene.spend(8, 24);
            player.causeFoodExhaustion(0.4f);
            wave(player, position, 3 + level * 0.5, damage, null, true);
            feedback(player, gene, GeneticStatePacket.Action.LANDING, position.add(0, 0.1, 0), 3 + level * 0.5f);
            return;
        }
        if (!player.getAbilities().flying || !GeneticMovement.controlsFlight(player) || !player.isSprinting() || delta.length() < 0.45) return;
        Vec3 from = previous.position().add(0, player.getBbHeight() * 0.5, 0);
        Vec3 to = position.add(0, player.getBbHeight() * 0.5, 0);
        AABB path = new AABB(from, to).inflate(player.getBbWidth() * 0.5 + 0.2, player.getBbHeight() * 0.5, player.getBbWidth() * 0.5 + 0.2);
        var targets = player.serverLevel().getEntitiesOfClass(LivingEntity.class, path,
                target -> RangedWeaponRuntime.canDamage(player, target, false, false));
        targets.sort(Comparator.comparingDouble(target -> target.distanceToSqr(from)));
        for (LivingEntity target : targets) {
            var contact = target.getBoundingBox().inflate(player.getBbWidth() * 0.5 + 0.15).clip(from, to);
            if (!target.getBoundingBox().intersects(player.getBoundingBox()) && contact.isEmpty()) continue;
            if (!clearLine(player, from, target.getBoundingBox().getCenter())) continue;
            double speed = Math.min(GeneticMovement.maxSpeed(level), delta.length());
            float damage = amplify(player, GeneticRuntime.damage(player, gene.kind()) * (float) (1 + Math.min(4, speed * speed * 2)), "genetic_collision");
            if (!hit(player, target, damage, 1.8)) continue;
            gene.spend(10, 20);
            player.causeFoodExhaustion(0.45f);
            player.setDeltaMovement(delta.scale(0.1));
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
            feedback(player, gene, GeneticStatePacket.Action.COLLISION, target.getBoundingBox().getCenter(), 2.5f);
            break;
        }
    }

    private static void wave(ServerPlayer player, Vec3 center, double radius, float damage, LivingEntity primary, boolean radial) {
        Vec3 forward = player.getLookAngle();
        var targets = player.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                target -> target != primary && RangedWeaponRuntime.canDamage(player, target, false, false));
        targets.sort(Comparator.comparingDouble(target -> target.distanceToSqr(center)));
        int checks = 0;
        for (LivingEntity target : targets) {
            if (++checks > 12) break;
            Vec3 offset = target.position().subtract(center);
            if (offset.lengthSqr() > radius * radius || !radial && offset.normalize().dot(forward) < -0.2
                    || !clearLine(player, center.add(0, 0.7, 0), target.getBoundingBox().getCenter())) continue;
            hit(player, target, damage, 0.8);
        }
    }

    private static boolean hit(ServerPlayer player, LivingEntity target, float damage, double knockback) {
        if (!RuleDamageDealer.dealWithOwnCooldown(player, target, ArsenalDamageTypes.FLESH, damage)) return false;
        Vec3 offset = target.position().subtract(player.position());
        target.knockback(knockback, -offset.x, -offset.z);
        return true;
    }

    private static float amplify(ServerPlayer player, float damage, String action) {
        BodyEvent event = new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.BODY, BodyRoute.FLESH, damage, action);
        event.markSourced();
        BodyEventDispatcher.amplifyOnly(BodyTickPipeline.contextFor(player), event);
        return event.isCancelled() ? 0 : (float) Math.min(3_200_000, event.totalMagnitude());
    }

    private static boolean clearLine(ServerPlayer player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private static void feedback(ServerPlayer player, GeneticComponent gene, GeneticStatePacket.Action action, Vec3 at, float radius) {
        if (gene.kind() == GeneticComponent.Kind.INERTIA)
            PlayerBodySignalRuntime.network(player).pulse(BodySignal.ATTACK_REQUEST, 1, "inertial_control", null);
        GeneticRuntime.sync(player, gene, action, at, radius);
        player.serverLevel().playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                SoundSource.PLAYERS, 0.9f, action == GeneticStatePacket.Action.LANDING ? 0.5f : 0.75f);
    }

    public static double speed(ServerPlayer player) {
        Motion motion = MOTION.get(player.getUUID());
        return motion == null ? 0 : motion.delta().length();
    }

    public static boolean cruising(ServerPlayer player) {
        Motion motion = MOTION.get(player.getUUID());
        return motion != null && motion.fastAt() != Long.MIN_VALUE && player.getAbilities().flying
                && player.isSprinting() && player.level().getGameTime() - motion.fastAt() <= 5;
    }

    public static void clear(UUID player) { STRIKES.remove(player); MOTION.remove(player); }
    private record Strike(int target, long tick, boolean sprinting, boolean falling) {}
    private record Motion(ResourceLocation dimension, Vec3 position, Vec3 delta, boolean grounded, double fallSpeed, long fastAt) {}
}
