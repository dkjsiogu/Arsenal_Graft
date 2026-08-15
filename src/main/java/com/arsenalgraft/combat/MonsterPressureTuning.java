package com.arsenalgraft.combat;

import javax.annotation.Nonnull;

/**
 * 怪物侧后期压力调校:区域威胁度成长 + 精英规则构筑。
 *
 * <p>数值面直接对标"完全体构筑"的指数天花板:满威胁度时怪物生命/护甲/攻击**收敛到固定目标值**
 * (默认 10⁶ 血 / 600 护甲 / 3×10⁴ 攻击),不再按原版基础值乘倍率——这样僵尸与凋灵骷髅
 * 在同一威胁度下是同一批"大数怪物",而不是按原版体型差出几个数量级。</p>
 *
 * <p>与 {@link CombatTuning} 分开,因为玩家侧生存面(基础生命/承伤系数)与怪物侧压力曲线
 * 独立演进,避免调一边牵动另一边。数据包字段写在同一个
 * {@code arsenal_body/combat_tuning.json} 里(前缀 {@code monster_})。</p>
 */
public final class MonsterPressureTuning {

    /** 是否启用怪物压力成长;关掉后怪物保持原版,纯玩家侧玩法不受影响。 */
    public static final boolean DEFAULT_ENABLED = true;
    /** 威胁度软上限:世界第几天时时间因子封顶(0 天 = 开局,威胁度为 0 起步)。 */
    public static final double DEFAULT_SOFT_CAP_DAYS = 30.0D;
    /** 距离出生点的软上限(格),在此距离距离因子封顶。 */
    public static final double DEFAULT_SOFT_CAP_DISTANCE = 4000.0D;
    /** 满威胁度时的目标生命值:与完全体构筑同量级的 10⁶(百万级,指数律对齐)。 */
    public static final double DEFAULT_HEALTH_TARGET = 1_000_000.0D;
    /** 满威胁度时的目标护甲值:600 点,护甲公式仍以 80% 减伤封顶,逼出穿甲词条。 */
    public static final double DEFAULT_ARMOR_TARGET = 600.0D;
    /** 满威胁度时的目标攻击力:3×10⁴,吃玩家承伤折半后单次 ~1.5 万,长 TTK 但会死。 */
    public static final double DEFAULT_DAMAGE_TARGET = 30_000.0D;
    /** 精英出现率上界(0.02 起步,随威胁度/天数逼近此值)。 */
    public static final double DEFAULT_ELITE_CHANCE_MAX = 0.35D;

    public static final Values DEFAULTS = new Values(
            DEFAULT_ENABLED,
            DEFAULT_SOFT_CAP_DAYS,
            DEFAULT_SOFT_CAP_DISTANCE,
            DEFAULT_HEALTH_TARGET,
            DEFAULT_ARMOR_TARGET,
            DEFAULT_DAMAGE_TARGET,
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

    public static double healthTarget() {
        return values.healthTarget();
    }

    public static double armorTarget() {
        return values.armorTarget();
    }

    public static double damageTarget() {
        return values.damageTarget();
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
                         double healthTarget,
                         double armorTarget,
                         double damageTarget,
                         double eliteChanceMax) {
        private Values sanitized() {
            return new Values(
                    enabled,
                    positive(softCapDays, DEFAULTS.softCapDays),
                    positive(softCapDistance, DEFAULTS.softCapDistance),
                    atLeastOne(healthTarget, DEFAULTS.healthTarget),
                    nonNegative(armorTarget, DEFAULTS.armorTarget),
                    atLeastOne(damageTarget, DEFAULTS.damageTarget),
                    betweenZeroAndOne(eliteChanceMax, DEFAULTS.eliteChanceMax));
        }

        private static double positive(double value, double fallback) {
            return Double.isFinite(value) && value > 0.0D ? value : fallback;
        }

        private static double atLeastOne(double value, double fallback) {
            return Double.isFinite(value) && value >= 1.0D ? value : fallback;
        }

        private static double nonNegative(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D ? value : fallback;
        }

        private static double betweenZeroAndOne(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D && value <= 1.0D ? value : fallback;
        }
    }
}
