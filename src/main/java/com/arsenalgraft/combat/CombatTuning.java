package com.arsenalgraft.combat;

import javax.annotation.Nonnull;

/** Datapack-backed combat constants; flattened to bounded two-order survival progression. */
public final class CombatTuning {

    // ============ 战斗生存数值面 ============

    /** 原版初始生命锚点 20；渐进生命与减伤改由躯干核心与装甲器官分阶段提供。 */
    public static final double BASE_MAX_HEALTH = 20.0D;
    /** MAX_HEALTH 属性硬顶(原版 1024);启动时经 CombatSurvivalScaling 打开。 */
    public static final double MAX_HEALTH_CEILING = 1_000_000_000_000.0D;
    /** 原版初生期承伤基线 1.00（四阶段 1.00 → 0.90 → 0.78 → 0.65 见 CombatSurvivalScaling）。 */
    public static final double DAMAGE_TAKEN_SCALE = 1.0D;

    // ============ 深度构筑常量 ============

    /** 单条目速率上界:amplifies 声明值 ∈ (0, 1.0]。 */
    public static final double AMP_RATE_MAX = 1.0D;
    /** 每深度衰减 δ:r·δ < 1 保证任意强化环收敛(压缩映射)。 */
    public static final double AMP_DEPTH_DECAY = 0.35D;
    /** 求解迭代深度(闭环一次结算,环在信号路由层不在 tick 循环层)。 */
    public static final int AMP_MAX_DEPTH = 4;
    /** 类目乘区上界默认值（运行时由 ArsenalConfig.amplifierClassCap() 控制）。 */
    public static final double AMP_CLASS_CAP = 128.0D;
    /** 事件乘区上界默认值。 */
    public static final double AMP_EVENT_CAP = 250_000.0D;
    /** 等级化成长。 */
    public static final double AMP_GROWTH = 1.5D;
    /** 元类目。 */
    public static final String AMP_CATEGORY = "amplifier";

    // ============ 生命力血装参数(已压平为固定加值主导) ============

    /** 兼容旧 vitality_multiplier 表达式的温和底数。 */
    public static final double VITALITY_BASE = 1.08D;
    /** vitality 乘区硬上界。 */
    public static final double VITALITY_CAP = 2.0D;

    public static final Values DEFAULTS = new Values(0.4D, 4.0D, 1.5D, 12.0D);

    private static volatile Values values = DEFAULTS;

    private CombatTuning() {}

    public static double meleeParryRatio() {
        return values.meleeParryRatio();
    }

    public static double maxMeleeParry() {
        return values.maxMeleeParry();
    }

    public static double storedImpactDamageMultiplier() {
        return values.storedImpactDamageMultiplier();
    }

    public static double maxStoredImpactDamage() {
        return values.maxStoredImpactDamage();
    }

    public static void accept(@Nonnull Values next) {
        values = next.sanitized();
    }

    public static void reset() {
        values = DEFAULTS;
    }

    public record Values(double meleeParryRatio,
                         double maxMeleeParry,
                         double storedImpactDamageMultiplier,
                         double maxStoredImpactDamage) {
        private Values sanitized() {
            return new Values(
                    nonNegative(meleeParryRatio, DEFAULTS.meleeParryRatio),
                    nonNegative(maxMeleeParry, DEFAULTS.maxMeleeParry),
                    nonNegative(storedImpactDamageMultiplier, DEFAULTS.storedImpactDamageMultiplier),
                    nonNegative(maxStoredImpactDamage, DEFAULTS.maxStoredImpactDamage)
            );
        }

        private static double nonNegative(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D ? value : fallback;
        }
    }
}
