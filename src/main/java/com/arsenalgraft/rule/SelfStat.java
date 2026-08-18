package com.arsenalgraft.rule;

import javax.annotation.Nonnull;
import java.util.Locale;

/**
 * 规则里可读的"自身状态"量。这些是**身体的**读数,不是信号——信号走 {@code signal} 表达式。
 *
 * <p>取值口径统一:比率类返回 0..1,不可用时一律返回 0(而不是抛异常),
 * 让规则在非玩家宿主/单测的脱离上下文里也能安全���值。</p>
 */
public enum SelfStat {
    HEALTH("health"),
    MAX_HEALTH("max_health"),
    /** 当前血量 ÷ 最大血量,0..1。低血触发类规则的主力。 */
    HEALTH_RATIO("health_ratio"),
    ARMOR("armor"),
    ABSORPTION("absorption"),
    /** 玩家饥饿值 0..20;非玩家宿主为 0。 */
    FOOD("food"),
    /**
     * 当前法力(铁魔法)。**这是法力成为流量货币的读数** —— 与
     * {@code {"attribute":"irons_spellbooks:max_mana"}} 读的上限截然不同:上限是构筑期的静态投入,
     * 当前法力才是战斗中被施法/挡伤/超载共同争夺的那一池。Iron's 缺失时读作 0。
     */
    MANA("mana"),
    /** 最大法力;等价于读 {@code irons_spellbooks:max_mana} 属性,放这里与 max_health 对称。 */
    MAX_MANA("max_mana"),
    /** 当前法力 ÷ 最大法力,0..1。"蓝量吃紧才触发"类规则的主力。 */
    MANA_RATIO("mana_ratio"),
    /** 方块 Y 坐标。 */
    POS_Y("pos_y"),
    /** 已装且激活的改造数量(等价于 count.organ_count,放这里方便写条件)。 */
    ORGAN_COUNT("organ_count");

    private final String id;

    SelfStat(String id) {
        this.id = id;
    }

    @Nonnull
    public String id() {
        return id;
    }

    @Nonnull
    public static SelfStat fromId(@Nonnull String id) {
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (SelfStat stat : values()) {
            if (stat.id.equals(normalized)) {
                return stat;
            }
        }
        throw new IllegalArgumentException("Unknown self stat: " + id);
    }
}
