package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEvent;

import javax.annotation.Nonnull;

/**
 * {@code multiply_event} 效果的具名形态。
 *
 * <p>它是**放大器脱糖后的落点**:放大不再是一个 Java 器官品类,而是这一种效果。
 * 之所以做成具名 record 而不是匿名 lambda,是为了让它**可被读取**——
 * 调用方能在不执行它的前提下问"这条规则会乘多少":</p>
 *
 * <ul>
 *   <li>战斗模拟器据此把**带条件的**放大器(如"蓄能 ≥12 才翻倍")纳入模型,
 *       而不是像只调 {@code AmplifierSolver} 时那样当它不存在;</li>
 *   <li>将来的规则诊断入口据此显示"这条规则此刻的倍率是多少"。</li>
 * </ul>
 */
public record MultiplyEventEffect(@Nonnull RuleValue factor) implements RuleEffect {

    @Override
    public void apply(@Nonnull BodyRuleContext context) {
        BodyEvent event = context.rawEvent();
        if (event != null) {
            event.multiply(factor.eval(context));
        }
    }
}
