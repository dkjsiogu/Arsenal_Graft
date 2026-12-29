package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;

import javax.annotation.Nonnull;

/**
 * 规则求值时能读到的一切——**不含 Minecraft 依赖**。
 */
public interface RuleContext {

    /** 黑板上这条信号的当前强度;不存在读作 0。 */
    double signal(@Nonnull BodySignal signal);

    /** 只读来自指定源的部分;源不匹配读作 0。 */
    double signalFromSource(@Nonnull BodySignal signal, @Nonnull String source);

    /** 读排除某个源之后的部分。 */
    double signalExcludingSource(@Nonnull BodySignal signal, @Nonnull String excludedSource);

    /** 本 tick 有多少个**不同的源**写过这条信号。 */
    int signalSources(@Nonnull BodySignal signal);

    /** 身体自身状态读数。 */
    double self(@Nonnull SelfStat stat);

    /** 承伤者状态读数(仅伤害挂载点有效);无伤害上下文读作 0。 */
    default double victim(@Nonnull VictimStat stat) {
        return 0.0D;
    }

    /** 身体自身身上的药水效果等级(amplifier+1,即"效果 I"=1);无效果读作 0。 */
    default double effect(@Nonnull String effectId) {
        return 0.0D;
    }

    /** 承伤者身上的药水效果等级(仅伤害挂载点有效);无效果读作 0。 */
    default double victimEffect(@Nonnull String effectId) {
        return 0.0D;
    }

    /** 属性当前值(如 {@code minecraft:attack_damage});属性不存在读作 0。 */
    double attribute(@Nonnull String attributeId);

    /** 构筑计数层——{@code count} 表达式的后端。 */
    @Nonnull
    BuildIndex build();

    /** 当前是否有在飞的身体事件。没有时所有 {@link #event} 读数为 0。 */
    boolean hasEvent();

    /** 在飞事件的字段读数;无事件时为 0。 */
    double event(@Nonnull EventField field);

    /** 在飞事件的路线 id(mechanical/magic/flesh/...);无事件时为空串。 */
    @Nonnull
    String eventRoute();

    /** 在飞事件所在的总线 id(attack/cast/defend/mine/place/move);无事件时为空串。 */
    @Nonnull
    String eventBus();

    /** 在飞事件是否带某旗标(如 projectile);无事件时为 false。 */
    boolean eventFlag(@Nonnull String flag);

    /** 本次伤害的类型是否命中给定 id 或标签(以 {@code #} 开头表示伤害类型标签)。 */
    boolean damageTypeMatches(@Nonnull String typeOrTag);

    /** 本次伤害是否为实体直接攻击(如近战挥击，排除投射物/间接触发/药水等)。 */
    default boolean damageIsDirect() {
        return false;
    }

    /** 当前世界 tick 计数，供周期性规则节流使用。 */
    default long gameTime() {
        return 0L;
    }

    /** 检查并尝试占用当前规则的冷却窗口；就绪时写入下次可用 tick 并返回 true。 */
    default boolean tryAcquireCooldown(int cooldownTicks) {
        return true;
    }

    /** 玩家当前装备的 Curios 物品数量(非空槽位)。Curios 未加载时返回 0。 */
    default int curiosEquippedCount() {
        return 0;
    }

    /** 所有已装备 Curios 物品上指定属性的 ADD_VALUE 修饰符总和。 */
    default double curiosAttribute(@Nonnull String attributeId) {
        return 0.0D;
    }
}
