package com.arsenalgraft.rule;

import javax.annotation.Nonnull;

/**
 * 一个条件谓词。可用 {@code all} / {@code any} / {@code not} 组合。
 *
 * <p>纯函数,无 Minecraft 依赖——与 {@link RuleValue} 同属可被模拟器复用的那一半。</p>
 */
@FunctionalInterface
public interface RuleCondition {

    boolean test(@Nonnull RuleContext context);

    /** 恒真。规则省略 {@code if} 时用它。 */
    @Nonnull
    RuleCondition ALWAYS = context -> true;
}
