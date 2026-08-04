package com.arsenalgraft.skill;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 护盾技能的真实减伤状态(替代 MobEffect 抗性/吸收药水)。
 * 给玩家一段持续时间的吸收预算,在受击时按预算扣减真实伤害,预算耗尽提前结束。
 */
public final class SkillShieldState {
    /** 护盾持续 tick。 */
    static final int DEFAULT_DURATION_TICKS = 100;
    /** 总吸收量(HP)。 */
    static final float DEFAULT_MAX_ABSORB = 16.0F;

    private static final class Shield {
        int remainingTicks;
        float remainingAbsorb;

        Shield(int ticks, float absorb) {
            this.remainingTicks = ticks;
            this.remainingAbsorb = absorb;
        }
    }

    private static final Map<UUID, Shield> SHIELDS = new ConcurrentHashMap<>();

    private SkillShieldState() {
    }

    /** 给玩家施加护盾;已有时则刷新为更强的一方。 */
    public static void apply(UUID playerId, int durationTicks, float maxAbsorb) {
        SHIELDS.compute(playerId, (id, current) -> {
            if (current == null) {
                return new Shield(Math.max(1, durationTicks), Math.max(0.0F, maxAbsorb));
            }
            current.remainingTicks = Math.max(current.remainingTicks, Math.max(1, durationTicks));
            current.remainingAbsorb = Math.max(current.remainingAbsorb, Math.max(0.0F, maxAbsorb));
            return current;
        });
    }

    /** 每 tick 推进护盾时长;到期间自动清除。 */
    public static void tick(UUID playerId) {
        SHIELDS.computeIfPresent(playerId, (id, shield) -> {
            shield.remainingTicks--;
            return shield.remainingTicks <= 0 || shield.remainingAbsorb <= 0.0F ? null : shield;
        });
    }

    /**
     * 在真实伤害上扣减吸收量,返回被吸收的部分。
     * 若伤害超出剩余预算,预算清零、护盾提前结束。
     * 用 compute 原子读写,避免与 apply/tick 交错时读到半更新状态。
     */
    public static float absorb(UUID playerId, float damage) {
        if (damage <= 0.0F) {
            return 0.0F;
        }
        Shield shield = SHIELDS.get(playerId);
        if (shield == null || shield.remainingAbsorb <= 0.0F) {
            return 0.0F;
        }
        float absorbed = Math.min(damage, shield.remainingAbsorb);
        SHIELDS.computeIfPresent(playerId, (id, current) -> {
            current.remainingAbsorb -= absorbed;
            return current.remainingAbsorb <= 0.0F ? null : current;
        });
        return absorbed;
    }

    public static boolean active(UUID playerId) {
        return SHIELDS.containsKey(playerId);
    }

    public static float remainingAbsorb(UUID playerId) {
        Shield shield = SHIELDS.get(playerId);
        return shield == null ? 0.0F : shield.remainingAbsorb;
    }

    public static void cleanup(UUID playerId) {
        SHIELDS.remove(playerId);
    }
}
