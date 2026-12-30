package com.arsenalgraft.rift.conquest;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** 首领与精英周期性打断原版战斗并释放一次可躲的蓄力重击。 */
final class CoreHeavyGoal extends Goal {
    private final Mob mob;
    private final ConquestBattle battle;
    private final int front;
    private final boolean boss;
    private final boolean elite;
    private int nextHeavy;
    private int windup;
    private Vec3 heavyTarget;
    private Component savedCustomName;
    private boolean savedCustomNameVisible;

    CoreHeavyGoal(Mob mob, ConquestBattle battle, int front, boolean boss, boolean elite) {
        this.mob = mob;
        this.battle = battle;
        this.front = front;
        this.boss = boss;
        this.elite = elite;
        nextHeavy = mob.tickCount + 160;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (battle.done() || (!boss && !elite) || mob.tickCount < nextHeavy) return false;
        LivingEntity target = CoreAssaultGoal.combatTarget(mob);
        return target instanceof ServerPlayer player && battle.participants().contains(player)
                && mob.distanceToSqr(player) <= 256 && mob.hasLineOfSight(player);
    }

    @Override
    public boolean canContinueToUse() {
        return !battle.done() && windup > 0;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        LivingEntity target = CoreAssaultGoal.combatTarget(mob);
        if (!(target instanceof ServerPlayer)) {
            windup = 0;
            return;
        }
        heavyTarget = target.position();
        windup = boss ? 32 : 24;
        nextHeavy = mob.tickCount + 160;
        mob.getNavigation().stop();
        telegraph(true);
    }

    @Override
    public void tick() {
        if (windup <= 0 || heavyTarget == null) return;
        mob.getNavigation().stop();
        warn(heavyTarget, boss ? 4.5 : 3);
        if (--windup > 0) return;
        double radius = boss ? 4.5 : 3;
        for (ServerPlayer player : battle.participants()) {
            if (player.position().distanceToSqr(heavyTarget) <= radius * radius) {
                battle.hitPlayer(player, mob, true);
            }
        }
        if (heavyTarget.distanceToSqr(Vec3.atBottomCenterOf(battle.core().layout().node(front))) < 9) {
            battle.damageCore(boss ? 20 : 10);
        }
        telegraph(false);
        windup = 0;
    }

    @Override
    public void stop() {
        if (windup > 0) telegraph(false);
        windup = 0;
    }

    private void telegraph(boolean charging) {
        mob.setGlowingTag(charging || boss);
        mob.getPersistentData().putBoolean("ConquestCharging", charging);
        if (charging) {
            savedCustomName = mob.getCustomName();
            savedCustomNameVisible = mob.isCustomNameVisible();
            mob.setCustomName(Component.translatable("conquest.arsenalgraft.unit." + (boss ? "boss" : "elite")
                    + ".charging", battle.stage(), mob.getType().getDescription()));
            mob.setCustomNameVisible(true);
        } else {
            if (savedCustomName != null) {
                mob.setCustomName(savedCustomName);
                mob.setCustomNameVisible(savedCustomNameVisible);
                savedCustomName = null;
            } else {
                mob.setCustomName(DimensionalEcology.nativeDefenderTitle(
                        battle.ecologyKind(), battle.stage(), mob, elite, boss));
            }
        }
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
