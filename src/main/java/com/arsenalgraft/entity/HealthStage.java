package com.arsenalgraft.entity;

/** 宿主的血量战斗阶段,驱动多阶段战斗行为。 */
public enum HealthStage {
    /** 健康(>60%):常规行为。 */
    NORMAL,
    /** 受压(30-60%):进攻加速,姿态加强。 */
    ENRAGED,
    /** 濒死(<30%):全力反扑,代价是过热/排异加重。 */
    DESPERATE;

    public static HealthStage fromHealthFraction(float fraction) {
        if (fraction > 0.6F) {
            return NORMAL;
        }
        if (fraction > 0.3F) {
            return ENRAGED;
        }
        return DESPERATE;
    }
}
