package com.arsenalgraft.combat;

import com.arsenalgraft.rift.conquest.ConquestBattle;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

/** 机械与魔法战斗组件共享的目标筛选规则。 */
public final class CombatTargeting {
    private static final int MAX_LINE_OF_SIGHT_CHECKS = 16;

    private CombatTargeting() {
    }

    enum LineOfSightMode {
        VANILLA,
        SOFT
    }

    record Options(double range,
                   boolean targetPlayers,
                   boolean targetNeutralMobs,
                   double preferredTargetBonus,
                   double lastHurtMobBonus,
                   double targetLastHurtByPlayerBonus,
                   double enemyBonus,
                   LineOfSightMode lineOfSightMode) {
        Options {
            range = Math.max(1.0D, range);
            lineOfSightMode = lineOfSightMode != null ? lineOfSightMode : LineOfSightMode.VANILLA;
        }
    }

    static Options forMechanical(AutoAttackComponent autoAttack) {
        return new Options(
                autoAttack.getMaxTargetDistance(),
                autoAttack.canTargetPlayers(),
                autoAttack.canTargetNeutralMobs(),
                64.0D,
                16.0D,
                8.0D,
                4.0D,
                LineOfSightMode.VANILLA
        );
    }

    static Options forMagic(MagicTargetingComponent targeting) {
        return new Options(
                targeting.getMaxTargetDistance(),
                targeting.canTargetPlayers(),
                targeting.canTargetNeutralMobs(),
                144.0D,
                24.0D,
                12.0D,
                6.0D,
                LineOfSightMode.SOFT
        );
    }

    @Nullable
    static LivingEntity findLockCandidate(ServerPlayer player, int preferredTargetId, Options options) {
        Entity preferred = preferredTargetId >= 0 ? player.serverLevel().getEntity(preferredTargetId) : null;
        if (preferred instanceof LivingEntity living
                && isValidTarget(player, living, options, true)) {
            return living;
        }

        return findTargetsAroundPlayer(player, preferredTargetId, options).stream()
                .min(Comparator.comparingDouble(target -> crosshairScore(player, target)))
                .orElse(null);
    }

    static List<LivingEntity> findTargetsAroundPlayer(ServerPlayer player, int preferredTargetId,
                                                      Options options) {
        AABB searchBox = player.getBoundingBox().inflate(options.range());
        List<LivingEntity> entities = player.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                entity -> isValidTarget(player, entity, options, false)
        );

        return entities.stream()
                .sorted(Comparator.comparingDouble(target -> targetScore(player, target, preferredTargetId, options)))
                .limit(MAX_LINE_OF_SIGHT_CHECKS)
                .filter(target -> hasLineOfSight(player, target, options.lineOfSightMode()))
                .toList();
    }

    @Nullable
    public static LivingEntity findNearestAutonomousHostile(Mob host, double range,
                                                            boolean requireLineOfSight) {
        double boundedRange = Math.max(1.0D, range);
        AABB searchBox = host.getBoundingBox().inflate(boundedRange);
        LivingEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Monster candidate : host.level().getEntitiesOfClass(Monster.class, searchBox,
                candidate -> isAutonomousHostileTarget(host, candidate, boundedRange, requireLineOfSight))) {
            double distance = host.distanceToSqr(candidate);
            if (distance < nearestDistance) {
                nearest = candidate;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    public static boolean isAutonomousHostileTarget(Mob host, @Nullable LivingEntity target,
                                                    double range, boolean requireLineOfSight) {
        double boundedRange = Math.max(1.0D, range);
        return target instanceof Monster
                && target != host
                && target.isAlive()
                && !target.isRemoved()
                && !host.isAlliedTo(target)
                && host.distanceToSqr(target) <= boundedRange * boundedRange
                && (!requireLineOfSight || host.hasLineOfSight(target));
    }

    static boolean isValidTarget(ServerPlayer player, LivingEntity target, Options options,
                                 boolean requireLineOfSight) {
        if (target == player || !target.isAlive() || target.isSpectator() || !target.isPickable()) {
            return false;
        }
        if (target.isAlliedTo(player) || target.isPassengerOfSameVehicle(player)) {
            return false;
        }
        if (player.distanceToSqr(target) > options.range() * options.range()) {
            return false;
        }
        if (requireLineOfSight && !hasLineOfSight(player, target, options.lineOfSightMode())) {
            return false;
        }

        if (target instanceof Player targetPlayer) {
            return options.targetPlayers()
                    && !targetPlayer.isCreative()
                    && !targetPlayer.isSpectator()
                    && player.canHarmPlayer(targetPlayer);
        }

        if (target.getTags().contains(ConquestBattle.ENTITY_TAG)) {
            return true;
        }
        if (target instanceof Mob mob && mob.getTarget() == player) {
            return true;
        }
        if (target instanceof Enemy && !isCalmUntilProvoked(target)) {
            return true;
        }
        return options.targetNeutralMobs();
    }

    /** 末影人、僵尸猪灵、猪灵算敌对类,但没来找玩家时自动攻击不该替玩家挑衅它们;镇守单位直奔核心,不在此列。 */
    static boolean isCalmUntilProvoked(LivingEntity target) {
        return target instanceof NeutralMob || target instanceof Piglin;
    }

    private static double targetScore(ServerPlayer player, LivingEntity target, int preferredTargetId,
                                      Options options) {
        return score(
                player.distanceToSqr(target),
                target.getId() == preferredTargetId,
                target == player.getLastHurtMob(),
                target.getLastHurtByMob() == player,
                target instanceof Enemy,
                options
        );
    }

    static double score(double distanceSqr, boolean preferredTarget, boolean lastHurtMob,
                        boolean targetLastHurtByPlayer, boolean enemy, Options options) {
        double score = distanceSqr;
        if (preferredTarget) {
            score -= options.preferredTargetBonus();
        }
        if (lastHurtMob) {
            score -= options.lastHurtMobBonus();
        }
        if (targetLastHurtByPlayer) {
            score -= options.targetLastHurtByPlayerBonus();
        }
        if (enemy) {
            score -= options.enemyBonus();
        }
        return score;
    }

    static double crosshairScore(ServerPlayer player, LivingEntity target) {
        Vec3 eyes = player.getEyePosition(1.0F);
        Vec3 view = player.getViewVector(1.0F).normalize();
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(eyes);
        double distance = Math.max(0.001D, toTarget.length());
        double alignment = view.dot(toTarget.scale(1.0D / distance));
        if (alignment <= 0.0D) {
            return Double.MAX_VALUE;
        }
        return (1.0D - alignment) * 1024.0D + distance * 0.05D;
    }

    private static boolean hasLineOfSight(ServerPlayer player, LivingEntity target,
                                          LineOfSightMode mode) {
        if (player.hasLineOfSight(target)) {
            return true;
        }
        if (mode != LineOfSightMode.SOFT) {
            return false;
        }
        Vec3 eyes = player.getEyePosition();
        AABB box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        Vec3[] samples = {
                center,
                new Vec3(center.x, box.maxY - 0.1D, center.z),
                new Vec3(center.x, box.minY + 0.1D, center.z),
                new Vec3(box.minX, center.y, box.minZ),
                new Vec3(box.maxX, center.y, box.maxZ),
        };
        for (Vec3 sample : samples) {
            if (player.level().clip(new ClipContext(eyes, sample,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }
}
