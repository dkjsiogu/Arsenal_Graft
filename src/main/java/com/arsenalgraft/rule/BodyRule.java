package com.arsenalgraft.rule;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 一条完整规则:**什么时候** 看它、**如果**怎样、**那么**做什么。
 *
 * <p>这是"加一个改造 = 写数据"的最小单位。在这套语言出现之前,同样的东西要写一个
 * {@code OrganBehavior} 或 {@code BodyEventOrgan} 的 Java 类(项目里曾积了 50 个,
 * 而它们全是同一个程序:契约门控 + 读几个信号 + 纯函数判定 + 写信号/改属性)。</p>
 *
 * @param source   规则来自哪个改造模板或共享规则文件,用于日志定位与排序。
 * @param index    在该文件 {@code rules} 数组里的下标,用于日志定位与排序。
 * @param priority 同一挂载点上的执行顺序,升序;默认 0。同优先级按 (source, index) 定序。
 * @param trigger  挂载点。
 * @param condition 条件;JSON 省略 {@code if} 时为 {@link RuleCondition#ALWAYS}。
 * @param effects  效果列表,按声明顺序执行。
 */
public record BodyRule(
        @Nonnull ResourceLocation source,
        int index,
        int priority,
        @Nonnull RuleTrigger trigger,
        @Nonnull RuleCondition condition,
        @Nonnull List<RuleEffect> effects
) {

    /**
     * 全局定序:先按 priority 升序,再按 (source, index)。
     *
     * <p>第二、三级排序键不是装饰——它保证**同优先级规则的执行顺序是确定的**。
     * 没有它,共享规则的顺序取决于数据包加载器给出的 Map 迭代序,
     * 而单测按文件系统序加载,两边会不一致:测试全绿而线上顺序不同,是最难查的一类问题。</p>
     */
    public static final Comparator<BodyRule> ORDER = Comparator
            .comparingInt(BodyRule::priority)
            .thenComparing(rule -> rule.source().toString())
            .thenComparingInt(BodyRule::index);

    public BodyRule {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(condition, "condition");
        effects = List.copyOf(effects);
    }

    /** 按 {@link #ORDER} 排序的不可变副本。 */
    @Nonnull
    public static List<BodyRule> sorted(@Nonnull List<BodyRule> rules) {
        List<BodyRule> copy = new ArrayList<>(rules);
        copy.sort(ORDER);
        return List.copyOf(copy);
    }

    /** 人类可读定位串,形如 {@code arsenalgraft:blood_rage_gland#0(tick:sense)}。 */
    @Nonnull
    public String describe() {
        return source + "#" + index + "(" + trigger.describe() + ")";
    }
}
