package com.arsenalgraft.rule;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * 一次"根伤害"派生出来的规则伤害链的运行时状态。
 *
 * <p>规则语言允许 {@code damage} / {@code armor_pierce} / {@code convert_damage} 在伤害处理器
 * 内部再投递一次伤害。旧实现一刀切:规则发出的伤害不再触发任何规则(否则自激)。代价是
 * "追加 5 点奥术"这种词条打出去后,既吃不到其他改造的 {@code scale_damage},也触发不了
 * 其他改造的 {@code damage: dealt/taken} 挂载点。</p>
 *
 * <p>新语义:规则伤害<b>重新进入规则管线</b>,用两个正交的保险丝保证有限性:</p>
 * <ol>
 *   <li><b>发射者去重</b>——每次规则伤害都带着"是哪条规则发射的"键(owner|source#index),
 *       同一个键在一次根伤害链里最多发射一次。电弧不会触发电弧自己,A→B→A 的互激环
 *       在 A 第二次出场时被跳过。</li>
 *   <li><b>预算上限</b>——一次根伤害最多允许 {@link #MAX_RULE_DAMAGE_EVENTS} 次规则伤害
 *       事件再进规则层,外加 {@link #MAX_DEPTH} 的嵌套深度安全网。超预算的伤害照常结算,
 *       只是不再触发下一层规则,保证服务器可预期。</li>
 * </ol>
 *
 * <p>状态挂在 {@link ThreadLocal} 上:规则伤害的投递 → 原版 {@code hurt} → 伤害事件 →
 * 规则层,全程同步发生在服务器线程的一次调用栈里,天然单线程,不需要并发结构。</p>
 */
public final class RuleDamageChain {

    /**
     * 规则伤害的最大嵌套深度(0=根伤害)。这是兜底安全网;
     * 正常情况发射者去重 + 事件预算会先到。
     */
    public static final int MAX_DEPTH = 3;

    /**
     * 一次根伤害允许派生出的、能再进规则层的规则伤害事件数上限。
     *
     * <p>满词条构筑(约 10 个追加伤害件)在根事件上就会投出约 10 次规则伤害,
     * 预留 16 让"电弧触发百分比收割者"这类二级链有展开空间,又不至于指数爆炸。</p>
     */
    public static final int MAX_RULE_DAMAGE_EVENTS = 16;

    private static final ThreadLocal<RuleDamageChain> ACTIVE = new ThreadLocal<>();

    private final Set<String> emittedRules = new HashSet<>();
    private int depth;
    private int ruleDamageEvents;

    private RuleDamageChain() {
    }

    /** 当前线程是否有活跃的伤害链(即:是否正处在某次根伤害的处理栈里)。 */
    public static boolean isActive() {
        return ACTIVE.get() != null;
    }

    /** 当前线程的伤害链;不在伤害处理栈里时为 null。 */
    @Nullable
    public static RuleDamageChain active() {
        return ACTIVE.get();
    }

    /** 取当前链;没有就新建并挂到当前线程。返回的链必须由最外层调用方 {@link #exit()}。 */
    @Nonnull
    public static RuleDamageChain enter() {
        RuleDamageChain chain = ACTIVE.get();
        if (chain == null) {
            chain = new RuleDamageChain();
            ACTIVE.set(chain);
        }
        return chain;
    }

    /** 移除当前线程的伤害链(只允许最外层、也就是根伤害处理完时调用)。 */
    public static void exit() {
        ACTIVE.remove();
    }

    /** 当前嵌套深度:0=根伤害,每套一层规则投递的 {@code hurt} 加一。 */
    public int depth() {
        return depth;
    }

    /** 本链里已发生的规则伤害事件数(含当前正在结算的)。 */
    public int ruleDamageEvents() {
        return ruleDamageEvents;
    }

    /** 本链里已发射过伤害的不同规则数,供日志/诊断。 */
    public int emittedRules() {
        return emittedRules.size();
    }

    /** 是否还允许这层伤害事件进规则层。预算或深度任一超限即 false。 */
    public boolean ruleLayerAllowed() {
        return depth <= MAX_DEPTH && ruleDamageEvents <= MAX_RULE_DAMAGE_EVENTS;
    }

    /** 这条规则在本链里是否已经发射过伤害(发射过就跳过,防自激/互激环)。 */
    public boolean hasEmitted(@Nonnull String ruleKey) {
        return emittedRules.contains(ruleKey);
    }

    /** 记下"这条规则发射了伤害"。必须在 {@code hurt} 之前调用,嵌套事件才看得见。 */
    public void markEmitted(@Nonnull String ruleKey) {
        emittedRules.add(ruleKey);
    }

    /** 规则投递的伤害进入原版 {@code hurt} 前调用;由 {@code RuleDamageDealer} 配对调用。 */
    public void pushDamage() {
        depth++;
        ruleDamageEvents++;
    }

    /** 与 {@link #pushDamage()} 配对,在 {@code hurt} 返回后调用。 */
    public void popDamage() {
        depth = Math.max(0, depth - 1);
    }
}
