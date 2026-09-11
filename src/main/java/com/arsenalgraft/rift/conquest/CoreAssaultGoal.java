package com.arsenalgraft.rift.conquest;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumSet;

/** 只在当前接入区战斗；近战、投射和重击共用固定阶段预算。 */
final class CoreAssaultGoal extends Goal {
    private final Mob mob;
    private final ConquestBattle battle;
    private final int front;
    private final boolean boss;
    private final boolean elite;
    private final boolean ranged;
    private int meleeCooldown;
    private int heavyCooldown = 160;
    private int windup;
    private int channel;
    private Vec3 heavyTarget;

    CoreAssaultGoal(Mob mob, ConquestBattle battle, int front, boolean boss, boolean elite, boolean ranged) {
        this.mob = mob;
        this.battle = battle;
        this.front = front;
        this.boss = boss;
        this.elite = elite;
        this.ranged = ranged;
        meleeCooldown = mob.getRandom().nextInt(20);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.TARGET));
    }

    @Override public boolean canUse() { return !battle.done(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        if (meleeCooldown > 0) meleeCooldown--;
        if (heavyCooldown > 0) heavyCooldown--;
        Vec3 core = Vec3.atBottomCenterOf(battle.core().layout().node(front));
        ServerPlayer target = battle.participants().stream()
                .filter(player -> player.distanceToSqr(mob) < (ranged ? 24 * 24 : 9 * 9))
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(mob))).orElse(null);
        if (windup > 0) {
            mob.getNavigation().stop();
            warn(heavyTarget, boss ? 4.5 : 3);
            if (--windup == 0) {
                double radius = boss ? 4.5 : 3;
                for (ServerPlayer player : battle.participants()) {
                    if (player.position().distanceToSqr(heavyTarget) <= radius * radius) {
                        player.hurt(mob.damageSources().mobAttack(mob), damage(true));
                    }
                }
                if (heavyTarget.distanceToSqr(core) < 9) battle.damageCore(boss ? 20 : 10);
                mob.swing(InteractionHand.MAIN_HAND);
                heavyCooldown = 160;
                telegraph(false);
            }
            return;
        }
        if ((boss || elite) && heavyCooldown == 0 && target != null) {
            heavyTarget = target.position();
            windup = boss ? 32 : 24;
            telegraph(true);
            return;
        }
        if (target != null) {
            channel = 0;
            mob.setTarget(target);
            mob.getLookControl().setLookAt(target, 30, 30);
            if (ranged && mob.distanceToSqr(target) > 16 && mob.hasLineOfSight(target)) {
                mob.getNavigation().stop();
                if (meleeCooldown == 0 && battle.allowProjectile()) shoot(target);
            } else {
                double speed = boss && battle.stage() >= 4 && mob.getHealth() < mob.getMaxHealth() / 2 ? 1.3 : 1.0;
                mob.getNavigation().moveTo(target, speed);
                if (mob.distanceToSqr(target) <= (boss ? 10 : 5) && meleeCooldown == 0 && mob.hasLineOfSight(target)) {
                    mob.swing(InteractionHand.MAIN_HAND);
                    target.hurt(mob.damageSources().mobAttack(mob), damage(false));
                    meleeCooldown = 30;
                }
            }
        } else {
            mob.setTarget(null);
            mob.getNavigation().moveTo(core.x, core.y, core.z, 0.8);
            if (mob.position().distanceToSqr(core) < 10) {
                warn(core, 2);
                if (++channel >= 60) {
                    battle.damageCore(boss ? 20 : elite ? 10 : 5);
                    channel = 0;
                }
            } else channel = 0;
        }
    }

    private float damage(boolean heavy) {
        return battle.budget().rawHit(heavy, ConquestCombat.difficulty(battle.core().dimension()));
    }

    private void telegraph(boolean charging) {
        mob.setGlowingTag(charging);
        mob.setCustomName(net.minecraft.network.chat.Component.literal((boss ? "维度首领" : "反抗精英")
                + " · S" + battle.stage() + (charging ? " · 蓄力重击" : "")));
    }

    private void shoot(ServerPlayer target) {
        Arrow arrow = new Arrow(battle.level(), mob, new ItemStack(Items.ARROW), null);
        Vec3 direction = target.getEyePosition().subtract(arrow.position());
        arrow.shoot(direction.x, direction.y, direction.z, 1.4F, 1.5F);
        arrow.setBaseDamage(damage(false) / 1.4);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.addTag(ConquestBattle.ENTITY_TAG);
        arrow.getPersistentData().putUUID("ConquestBattle", battle.id());
        if (battle.level().addFreshEntity(arrow)) battle.trackProjectile(arrow);
        meleeCooldown = 60;
    }

    private void warn(Vec3 center, double radius) {
        if (mob.tickCount % 4 != 0) return;
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 6;
            battle.level().sendParticles(ParticleTypes.FLAME, center.x + Math.cos(angle) * radius,
                    center.y + 0.2, center.z + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
        }
    }
}
