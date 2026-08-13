package com.arsenalgraft.rule;

import javax.annotation.Nonnull;

/**
 * 规则的一个效果——真正改变世界的那一半。
 *
 * <p>与 {@link RuleCondition} / {@link RuleValue} 的关键区别:效果拿的是运行时上下文
 * {@link BodyRuleContext}(可含 Minecraft 实体),因此**不进模拟器**。模拟器只复用
 * 条件与表达式的求值。</p>
 *
 * <p>效果里的每个数值位都应当接受 {@link RuleValue} 而不是裸 double,否则"放大器可推导"
 * 这条就断在效果层了。</p>
 */
@FunctionalInterface
public interface RuleEffect {

    /**
     * 施加效果。实现应当自行容错:上下文缺少所需对象(如非玩家宿主没有 player)时安静跳过,
     * 而不是抛异常——派发方会捕获,但静默失效比中断一次攻击更符合预期。
     */
    void apply(@Nonnull BodyRuleContext context);
}
