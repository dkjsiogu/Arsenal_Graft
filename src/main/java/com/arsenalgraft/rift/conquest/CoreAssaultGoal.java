package com.arsenalgraft.rift.conquest;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** 没有原版攻击目标时才接管并攻击当前前线核心，原版目标与行为仍优先。 */
final class CoreAssaultGoal extends Goal {
    /** 中立单位不会主动找玩家、会直奔节点；60 tick 时八只同读约八秒就打穿核心，实测 S1 有整场失守。 */
    static final int CHANNEL_TICKS = 100;
    private final Mob mob;
    private final ConquestBattle battle;
    private final int front;
    private final boolean boss;
    private final boolean elite;
    private int channel;

    CoreAssaultGoal(Mob mob, ConquestBattle battle, int front, boolean boss, boolean elite) {
        this.mob = mob;
        this.battle = battle;
        this.front = front;
        this.boss = boss;
        this.elite = elite;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    static LivingEntity combatTarget(Mob mob) {
        LivingEntity target = mob.getTarget();
        if (target != null && target.isAlive()) return target;
        Brain<?> brain = mob.getBrain();
        if (!brain.getMemories().containsKey(MemoryModuleType.ATTACK_TARGET)) return null;
        return brain.getMemory(MemoryModuleType.ATTACK_TARGET).filter(LivingEntity::isAlive).orElse(null);
    }

    @Override
    public boolean canUse() {
        return !battle.done() && combatTarget(mob) == null;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        Vec3 core = Vec3.atBottomCenterOf(battle.core().layout().node(front));
        mob.getNavigation().moveTo(core.x, core.y, core.z, 1.0D);
        if (mob.position().distanceToSqr(core) < 10 && hasLineOfSight(core)) {
            warn(core, 2);
            int excessFronts = Math.max(0, battle.fronts().length - Math.max(1, battle.participants().size()));
            int requiredTicks = CHANNEL_TICKS + excessFronts * 75;
            if (++channel >= requiredTicks) {
                battle.damageCore(boss ? 18 : elite ? 8 : 4);
                channel = 0;
            }
        } else channel = 0;
    }

    private boolean hasLineOfSight(Vec3 core) {
        Vec3 eye = mob.getEyePosition();
        Vec3 target = core.add(0.0D, 1.0D, 0.0D);
        var hit = battle.level().clip(new ClipContext(
                eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
        return hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(target) <= 1.44D
                || hit.getLocation().distanceToSqr(core) <= 1.44D;
    }

    @Override
    public void stop() {
        channel = 0;
        mob.getNavigation().stop();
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
