package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;

import javax.annotation.Nonnull;

/**
 * 规则求值时能读到的一切——**不含 Minecraft 依赖**。
 *
 * <p>这条边界是有意的:条件({@link RuleCondition})与表达式({@link RuleValue})只依赖本接口,
 * 因此它们**可以**被战斗模拟器 {@code com.arsenalgraft.sim} 复用。
 * 真正要动世界的部分在 {@link RuleEffect},那一层才拿 Minecraft 对象。</p>
 *
 * <p><b>现状说准</b>:模拟器目前**没有**跑 {@code RuleEngine},它与运行时共享的只是
 * {@code AmplifierSolver}。所以带条件的规则暂时不进模拟器模型。本接口的 MC-free 性质
 * 让那一步成为可能,但那一步还没做——不要据此以为模拟器已经覆盖了规则行为。</p>
 *
 * <p>取值口径:任何读不到的量返回 0 / false,不抛异常。规则在残缺上下文里静默失效,
 * 而不是把一次攻击炸掉。</p>
 */
public interface RuleContext {

    /** 黑板上这条信号的当前强度;不存在读作 0。 */
    double signal(@Nonnull BodySignal signal);

    /**
     * 只读来自指定源的部分;源不匹配读作 0。
     */
    double signalFromSource(@Nonnull BodySignal signal, @Nonnull String source);

    /**
     * 读排除某个源之后的部分。
     *
     * <p>存在的理由很具体:压力信号里混着 {@code body_load} 写入的**安装负荷静态基线},
     * 它不是"这一刻身体真的在烧"。压力兑现类器官必须把它排除,否则玩家一装满改造就凭空满足开炉条件。</p>
     */
    double signalExcludingSource(@Nonnull BodySignal signal, @Nonnull String excludedSource);

    /** 本 tick 有多少个**不同的源**写过这条信号(源多样性,读自 {@code BodySignalValue.source()})。 */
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

    /**
     * 本次伤害的类型是否命中给定 id 或标签(以 {@code #} 开头表示伤害类型标签)。
     * 无伤害上下文时为 false。阶段 3 接上真实 {@code DamageSource} 之后才会有非 false 的返回。
     */
    boolean damageTypeMatches(@Nonnull String typeOrTag);

    /** 玩家当前装备的 Curios 物品数量(非空槽位)。Curios 未加载时返回 0。 */
    default int curiosEquippedCount() {
        return 0;
    }

    /**
     * 所有已装备 Curios 物品上指定属性的 ADD_VALUE 修饰符总和。
     * Curios 未加载时返回 0。
     */
    default double curiosAttribute(@Nonnull String attributeId) {
        return 0.0D;
    }
}
