package com.arsenalgraft.combat;

import javax.annotation.Nonnull;

/** Datapack-backed combat constants; defaults preserve the legacy combat math. */
public final class CombatTuning {

    // ============ 战斗生存数值面(构筑驱动指数增长) ============

    /** 玩家基础生命:原版 20 → 140。指数面来自构筑乘区,不是基础值。 */
    public static final double BASE_MAX_HEALTH = 140.0D;
    /** MAX_HEALTH 属性硬顶(原版 1024);启动时经 CombatSurvivalScaling 打开,给指数律让路。 */
    public static final double MAX_HEALTH_CEILING = 1_000_000_000_000.0D;
    /** 全局玩家承伤系数:给白板对局基础容错,深构筑靠乘区决定 TTK。 */
    public static final double DAMAGE_TAKEN_SCALE = 0.5D;

    // ============ 深度构筑(乘区放大器)常量 ============

    /** 单条目速率上界:amplifies 声明值 ∈ (0, 1.0]。 */
    public static final double AMP_RATE_MAX = 1.0D;
    /** 每深度衰减 δ:r·δ < 1 保证任意强化环收敛(压缩映射)。0.35 起:同类目互相喂的爆炸变缓,乘区随件数渐进接近封顶(2件≈×2.3,满堆≈×10),不再 2 件就到顶。 */
    public static final double AMP_DEPTH_DECAY = 0.35D;
    /** 求解迭代深度(闭环一次结算,环在信号路由层不在 tick 循环层)。 */
    public static final int AMP_MAX_DEPTH = 4;
    /** 类目乘区上界:单个类目的 M_K ≤ 128。指数曲线的安全阀,放开后完全体输出进万级。 */
    public static final double AMP_CLASS_CAP = 128.0D;
    /** 事件乘区上界:一次事件的 multiplier ≤ 16384(= 128²)。 */
    public static final double AMP_EVENT_CAP = 16384.0D;
    /** 等级化成长:速率按 growth^(L-1) 增长(等级化第二批落地,当前恒 L=1)。 */
    public static final double AMP_GROWTH = 1.5D;
    /** 元类目:目标为 amplifier 的放大器被所有放大器强化(环的枢纽)。 */
    public static final String AMP_CATEGORY = "amplifier";

    // ============ 生命力指数律(血装叠加) ============

    /** 每件 vitality 标签血装提供的生命底数:装 n 件 = ×base^n。3.2^5 ≈ 335,五件血装 + 静态系数 → 500 万级生命。 */
    public static final double VITALITY_BASE = 3.2D;
    /** vitality 乘区上界,防止极端堆血突破 float/UI 表示边界。 */
    public static final double VITALITY_CAP = 8192.0D;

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
