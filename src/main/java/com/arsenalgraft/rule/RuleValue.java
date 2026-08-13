package com.arsenalgraft.rule;

import javax.annotation.Nonnull;

/**
 * 一个数值表达式。规则里**每个数值位都可以放表达式**,不只是常数——这是"放大器可推导"的
 * 全部来源:倍率不再是 JSON 里写死的 0.3,而是从构筑本身算出来的
 * ({@code count(organs_wired) × 0.25}、{@code 12 ÷ distinct_signals} 等)。
 *
 * <p>纯函数,无 Minecraft 依赖(见 {@link RuleContext})。求值不得有副作用——
 * 同一条表达式在一次规则求值里可能被读多次。</p>
 */
@FunctionalInterface
public interface RuleValue {

    double eval(@Nonnull RuleContext context);

    /** 常量。JSON 里裸写一个数字就会解析成它。 */
    @Nonnull
    static RuleValue constant(double value) {
        return context -> value;
    }
}
