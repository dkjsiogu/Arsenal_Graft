package com.arsenalgraft.body;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * 一次压力惩罚计算的纯结果:每压力档位/软档缩放/缩放后惩罚量,零 Minecraft 依赖。
 *
 * <p>由 {@link PlayerBodySignalRuntime#summarizePressurePenalties} 计算,供行为层落地
 * 瞬态属性修改,并被完备性测试的单调性断言消费。</p>
 */
public record PressurePenaltySnapshot(
        Map<BodyPressure, PressurePenaltyTable.Tier> tiers,
        Map<BodyPressure, Double> softness,
        Map<BodyPressure, Double> movementPenalty,
        Map<BodyPressure, Double> attackSpeedPenalty,
        Map<BodyPressure, Double> attackDamagePenalty,
        boolean skillLocked,
        double maxStrength,
        @Nullable BodyPressure dominantPressure
) {
    public PressurePenaltySnapshot {
        tiers = copyTiers(tiers);
        softness = copy(softness);
        movementPenalty = copy(movementPenalty);
        attackSpeedPenalty = copy(attackSpeedPenalty);
        attackDamagePenalty = copy(attackDamagePenalty);
    }

    public PressurePenaltyTable.Tier tier(BodyPressure pressure) {
        return tiers.getOrDefault(pressure, PressurePenaltyTable.Tier.NONE);
    }

    /** 单调性测试指标:各压力惩罚量绝对值之和 + 硬档锁技能一步。 */
    public double totalIntensity() {
        double intensity = 0.0;
        for (Double value : movementPenalty.values()) {
            intensity += Math.abs(value);
        }
        for (Double value : attackSpeedPenalty.values()) {
            intensity += Math.abs(value);
        }
        for (Double value : attackDamagePenalty.values()) {
            intensity += Math.abs(value);
        }
        if (skillLocked) {
            intensity += 1.0;
        }
        return intensity;
    }

    /** 空快照(无任何压力)。 */
    public static PressurePenaltySnapshot empty() {
        return new PressurePenaltySnapshot(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                false, 0.0, null);
    }

    private static Map<BodyPressure, PressurePenaltyTable.Tier> copyTiers(
            Map<BodyPressure, PressurePenaltyTable.Tier> input) {
        Map<BodyPressure, PressurePenaltyTable.Tier> copy = new EnumMap<>(BodyPressure.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }

    private static Map<BodyPressure, Double> copy(Map<BodyPressure, Double> input) {
        Map<BodyPressure, Double> copy = new EnumMap<>(BodyPressure.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }
}
