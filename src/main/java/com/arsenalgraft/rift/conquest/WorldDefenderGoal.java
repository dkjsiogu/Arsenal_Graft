package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * 本土生灵护世冲锋 AI：让原本温顺或中立的维度生灵（狼、蜜蜂、山羊、荒原牛、雪熊、熊猫、守村铁傀儡、炽足兽、末影人等）
 * 在巨构抽吸世界生息时主动扑向入侵玩家或副体傀儡发起顶撞/蛰刺/猛击；周围无守军拦截时自动交由 CoreAssaultGoal 撞击抽吸节点。
 */
final class WorldDefenderGoal extends Goal {
    private static final double DETECT_RANGE_SQR = 11.0D * 11.0D;
    private final Mob mob;
    private final ConquestBattle battle;
    private LivingEntity target;
    private int attackCooldown;

    WorldDefenderGoal(Mob mob, ConquestBattle battle) {
        this.mob = mob;
        this.battle = battle;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (battle.done()) return false;
        target = findNearestInvader();
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (battle.done() || target == null || !target.isAlive()) return false;
        return mob.distanceToSqr(target) <= DETECT_RANGE_SQR * 1.4D;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        mob.setTarget(target);
        mob.setAggressive(true);
    }

    @Override
    public void stop() {
        target = null;
        mob.setAggressive(false);
    }

    @Override
    public void tick() {
        if (attackCooldown > 0) attackCooldown--;
        if (target == null || !target.isAlive()) {
            target = findNearestInvader();
            if (target == null) return;
        }
        mob.setTarget(target);
        mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double speed = (mob.getType() == EntityType.GOAT || mob.getType() == EntityType.WOLF
                || mob.getType() == EntityType.BEE) ? 1.35D : 1.18D;
        if (mob.getType() == EntityType.BEE) {
            // 蜜蜂低空悬停扑击
            Vec3 aim = target.position().add(0.0D, 1.1D, 0.0D).subtract(mob.position());
            if (aim.lengthSqr() > 0.25D) {
                Vec3 step = aim.normalize().scale(0.28D);
                mob.setDeltaMovement(mob.getDeltaMovement().scale(0.6D).add(step));
            }
        } else {
            mob.getNavigation().moveTo(target, speed);
        }

        double reach = 1.65D + mob.getBbWidth() * 0.75D;
        if (attackCooldown <= 0 && mob.distanceToSqr(target) <= reach * reach && mob.hasLineOfSight(target)) {
            attackCooldown = 20;
            executeNativeStrike(target);
        }
    }

    private void executeNativeStrike(LivingEntity victim) {
        if (victim instanceof ServerPlayer player) {
            battle.hitPlayer(player, mob, mob.getType() == EntityType.IRON_GOLEM);
        } else {
            float dmg = battle.budget().rawHit(false, battle.difficulty()) * 0.45F;
            victim.hurt(mob.damageSources().mobAttack(mob), dmg);
        }

        EntityType<?> type = mob.getType();
        if (type == EntityType.IRON_GOLEM || type == EntityType.GOAT
                || type == EntityType.COW || type == EntityType.MOOSHROOM
                || type == EntityType.POLAR_BEAR) {
            // 铁傀儡抛投 / 山羊与公牛冲角顶飞
            Vec3 away = victim.position().subtract(mob.position());
            Vec3 dir = away.horizontalDistanceSqr() > 1e-4
                    ? new Vec3(away.x, 0, away.z).normalize() : new Vec3(1, 0, 0);
            double lift = type == EntityType.IRON_GOLEM ? 0.20D : 0.14D;
            victim.push(dir.x * 0.48D, lift, dir.z * 0.48D);
            victim.hurtMarked = true;
            battle.level().playSound(null, mob.blockPosition(),
                    type == EntityType.IRON_GOLEM ? SoundEvents.IRON_GOLEM_ATTACK : SoundEvents.GOAT_RAM_IMPACT,
                    SoundSource.HOSTILE, 1.0F, 1.0F);
        } else if (type == EntityType.BEE) {
            // 狂怒蜂群毒刺（不自爆死亡，持续护巢）
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            battle.level().playSound(null, mob.blockPosition(), SoundEvents.BEE_STING,
                    SoundSource.HOSTILE, 0.9F, 1.15F);
        } else if (type == EntityType.STRIDER) {
            victim.igniteForSeconds(3);
            battle.level().sendParticles(ParticleTypes.LAVA, victim.getX(), victim.getY() + 0.6, victim.getZ(),
                    6, 0.25, 0.25, 0.25, 0.03);
        }
    }

    private LivingEntity findNearestInvader() {
        LivingEntity best = null;
        double bestDist = DETECT_RANGE_SQR;
        for (ServerPlayer player : battle.participants()) {
            double d = mob.distanceToSqr(player);
            if (d <= bestDist) {
                bestDist = d;
                best = player;
            }
        }
        AABB box = mob.getBoundingBox().inflate(10.0D);
        List<BodyHostEntity> hosts = battle.level().getEntitiesOfClass(BodyHostEntity.class, box, BodyHostEntity::isAlive);
        for (BodyHostEntity host : hosts) {
            double d = mob.distanceToSqr(host);
            if (d < bestDist) {
                bestDist = d;
                best = host;
            }
        }
        return best;
    }
}
