package com.arsenalgraft.combat;

import javax.annotation.Nonnull;

/**
 * 怪物侧后期压力调校:区域威胁度成长 + 精英词缀。
 *
 * <p>与 {@link CombatTuning} 分开,因为这里的数值面是"给大成构筑找对手"——
 * 玩家侧生存面(基础生命/承伤系数)与怪物侧压力曲线独立演进,避免调一边牵动另一边。
 * 数据包字段写在同一个 {@code arsenal_body/combat_tuning.json} 里(前缀 {@code monster_})。</p>
 */
public final class MonsterPressureTuning {

    /** 是否启用怪物压力成长;关掉后怪物保持原版,纯玩家侧玩法不受影响。 */
    public static final boolean DEFAULT_ENABLED = true;
    /** 威胁度软上限:世界第几天时时间因子封顶(0 天 = 开局,威胁度为 0 起步)。 */
    public static final double DEFAULT_SOFT_CAP_DAYS = 30.0D;
    /** 距离出生点的软上限(格),在此距离距离因子封顶。 */
    public static final double DEFAULT_SOFT_CAP_DISTANCE = 4000.0D;
    /** 满威胁度时生命乘数上界(原版生命 × 此值)。 */
    public static final double DEFAULT_HEALTH_SCALE_MAX = 8.0D;
    /** 满威胁度时攻击乘数上界。 */
    public static final double DEFAULT_DAMAGE_SCALE_MAX = 4.0D;
    /** 精英出现率上界(0.02 起步,随威胁度/天数逼近此值)。 */
    public static final double DEFAULT_ELITE_CHANCE_MAX = 0.35D;

    public static final Values DEFAULTS = new Values(
            DEFAULT_ENABLED,
            DEFAULT_SOFT_CAP_DAYS,
            DEFAULT_SOFT_CAP_DISTANCE,
            DEFAULT_HEALTH_SCALE_MAX,
            DEFAULT_DAMAGE_SCALE_MAX,
            DEFAULT_ELITE_CHANCE_MAX);

    private static volatile Values values = DEFAULTS;

    private MonsterPressureTuning() {
    }

    public static boolean enabled() {
        return values.enabled();
    }

    public static double softCapDays() {
        return values.softCapDays();
    }

    public static double softCapDistance() {
        return values.softCapDistance();
    }

    public static double healthScaleMax() {
        return values.healthScaleMax();
    }

    public static double damageScaleMax() {
        return values.damageScaleMax();
    }

    public static double eliteChanceMax() {
        return values.eliteChanceMax();
    }

    public static void accept(@Nonnull Values next) {
        values = next.sanitized();
    }

    public static void reset() {
        values = DEFAULTS;
    }

    public record Values(boolean enabled,
                         double softCapDays,
                         double softCapDistance,
                         double healthScaleMax,
                         double damageScaleMax,
                         double eliteChanceMax) {
        private Values sanitized() {
            return new Values(
                    enabled,
                    positive(softCapDays, DEFAULTS.softCapDays),
                    positive(softCapDistance, DEFAULTS.softCapDistance),
                    atLeastOne(healthScaleMax, DEFAULTS.healthScaleMax),
                    atLeastOne(damageScaleMax, DEFAULTS.damageScaleMax),
                    betweenZeroAndOne(eliteChanceMax, DEFAULTS.eliteChanceMax));
        }

        private static double positive(double value, double fallback) {
            return Double.isFinite(value) && value > 0.0D ? value : fallback;
        }

        private static double atLeastOne(double value, double fallback) {
            return Double.isFinite(value) && value >= 1.0D ? value : fallback;
        }

        private static double betweenZeroAndOne(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D && value <= 1.0D ? value : fallback;
        }
    }
}
