package com.arsenalgraft.rule;

import javax.annotation.Nonnull;
import java.util.Locale;

/**
 * 规则里可读的事件字段。只在事件总线挂载点上有意义;没有在飞事件时一律读作 0。
 *
 * <p>方向提醒(沿用 {@code BodyEvent} 的既有语义):ATTACK/CAST/MINE/PLACE/MOVE 上
 * {@code bonus} 是**加到输出上**的增量,而 DEFEND 上它是**从入站伤害里扣掉**的吸收量。
 * 所以 DEFEND 规则要读 {@link #BONUS},不要读 {@link #TOTAL}。</p>
 */
public enum EventField {
    /** 动作基础量(如机械臂攻击次数、入站伤害)。 */
    MAGNITUDE("magnitude"),
    /** 修饰器累加的增量(如花掉的 stored_impact;DEFEND 上是吸收量)。 */
    BONUS("bonus"),
    /** 放大相位累计的乘区。 */
    MULTIPLIER("multiplier"),
    /** (magnitude + bonus) × multiplier——只在输出总线上有意义。 */
    TOTAL("total"),
    /** 本次伤害量。仅伤害挂载点(damage_dealt/damage_taken 与 DEFEND)有值。 */
    DAMAGE("damage"),
    /** 当前伤害在规则伤害链里的嵌套深度:0=根伤害,规则投递的伤害逐层 +1(见 {@link RuleDamageChain})。 */
    CHAIN_DEPTH("chain_depth"),
    /** 本伤害链已发生的规则伤害事件数(含当前正在结算的);根伤害上是 0。 */
    CHAIN_EVENTS("chain_events");

    private final String id;

    EventField(String id) {
        this.id = id;
    }

    @Nonnull
    public String id() {
        return id;
    }

    @Nonnull
    public static EventField fromId(@Nonnull String id) {
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (EventField field : values()) {
            if (field.id.equals(normalized)) {
                return field;
            }
        }
        throw new IllegalArgumentException("Unknown event field: " + id);
    }
}
