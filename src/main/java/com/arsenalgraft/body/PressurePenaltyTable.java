package com.arsenalgraft.body;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 压力→惩罚映射表:每压力定义软/硬阈值与惩罚曲线,纯数据零 Minecraft 依赖。
 *
 * <p>这是压力信号的强制玩家侧行为消费端——闭合"压力回路"的结构锚点,完备性测试
 * 扫描它断言每个压力都有惩罚,行为层读它计算惩罚量。</p>
 */
public final class PressurePenaltyTable {

    /** 惩罚档位。 */
    public enum Tier {
        NONE,
        SOFT,
        HARD
    }

    /** 一档惩罚定义。 */
    public record Penalty(
            double softThreshold,
            double hardThreshold,
            double movementMult,
            double attackSpeedMult,
            double attackDamageMult,
            boolean hardLocksSkills
    ) {
        public Penalty {
            if (!(softThreshold > 0.0 && softThreshold < hardThreshold)) {
                throw new IllegalArgumentException(
                        "无效惩罚阈值: soft=" + softThreshold + " hard=" + hardThreshold);
            }
        }

        /** 强度落在哪一档。 */
        public Tier tier(double strength) {
            if (strength >= hardThreshold) {
                return Tier.HARD;
            }
            if (strength >= softThreshold) {
                return Tier.SOFT;
            }
            return Tier.NONE;
        }

        /** [soft,hard] 映射到 [0,1] 的软档进度,单调非递减。 */
        public double softness(double strength) {
            if (strength <= softThreshold) {
                return 0.0;
            }
            if (strength >= hardThreshold) {
                return 1.0;
            }
            return (strength - softThreshold) / (hardThreshold - softThreshold);
        }
    }

    private static final Map<BodyPressure, Penalty> PENALTIES = new EnumMap<>(BodyPressure.class);

    static {
        PENALTIES.put(BodyPressure.HEAT, new Penalty(
                1.0, 3.5, -0.20, -0.25, -0.10, true));
        PENALTIES.put(BodyPressure.REJECTION, new Penalty(
                1.0, 3.0, -0.10, -0.15, -0.30, true));
        PENALTIES.put(BodyPressure.ARCANE_PRESSURE, new Penalty(
                1.0, 4.0, -0.15, -0.10, 0.0, true));
        PENALTIES.put(BodyPressure.NEURAL_OVERLOAD, new Penalty(
                1.0, 2.5, -0.30, -0.30, -0.20, true));
    }

    private PressurePenaltyTable() {
    }

    /** 取某压力的惩罚定义;未定义返回 null。 */
    @Nullable
    public static Penalty penalty(BodyPressure pressure) {
        return PENALTIES.get(pressure);
    }

    /** 全表快照。 */
    public static Map<BodyPressure, Penalty> all() {
        return Map.copyOf(PENALTIES);
    }

    /** 该压力是否存在惩罚消费端(回路闭合的静态判据)。 */
    public static boolean handles(BodyPressure pressure) {
        return PENALTIES.containsKey(pressure);
    }

    /** 已被惩罚表覆盖的压力信号集合,供完备性测试扫描与行为层挂载。 */
    public static Set<BodySignal> handledPressureSignals() {
        Set<BodySignal> signals = EnumSet.noneOf(BodySignal.class);
        for (BodyPressure pressure : PENALTIES.keySet()) {
            signals.add(pressure.signal());
        }
        return signals;
    }
}
