package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * 事件总线上的规则桥:每个 (总线 × 角色) 一个实例,把该挂载点上的全部数据规则跑一遍。
 *
 * <p>有了它,一条"攻击时放大输出"的规则不再需要一个 Java 器官类——数据里写
 * {@code "when": {"bus":"attack","role":"amplifier"}} 就够了。</p>
 *
 * <p><b>承重规则必须守住</b>:{@code BodyEventDispatcher} 依赖"没有 SOURCE 器官匹配 ⇒ 事件是 no-op"。
 * 所以 {@link #matches} 不能无脑返回 true,否则每个事件都会被这个桥标记成已授权,
 * 整条总线的承重性就没了。这里的做法是 matches 真的去判定"有没有哪条规则会命中"
 * (挂载点相同 且 条件为真);条件是纯函数无副作用,因此 onEvent 里再判一次是安全的。</p>
 */
public final class RuleDrivenEventOrgan implements BodyEventOrgan {

    private final BodyEventType eventType;
    private final BodyEventRole role;
    private final RuleTrigger trigger;

    public RuleDrivenEventOrgan(@Nonnull BodyEventType eventType, @Nonnull BodyEventRole role) {
        this.eventType = eventType;
        this.role = role;
        this.trigger = RuleTrigger.bus(eventType, role);
    }

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return eventType;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return role;
    }

    @Override
    public int priority() {
        // 排在同角色的硬编码器官之后:迁移期两者并存时,数据规则看到的是已经跑过的既有结果。
        return 100;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        BodyRuleContext ruleContext = new BodyRuleContext(context, event);
        return anyRuleFires(ruleContext, ruleContext.rules(), trigger);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        BodyRuleContext ruleContext = new BodyRuleContext(context, event);
        RuleEngine.run(ruleContext, ruleContext.rules(), trigger);
    }

    /**
     * 是否存在一条挂在 {@code trigger} 上、且条件为真的规则。
     *
     * <p>这就是承重规则的判定:SOURCE 角色上返回 false 意味着这个桥不授权该事件。
     * 条件是纯函数无副作用,所以随后 {@code onEvent} 再判一次是安全的。</p>
     */
    static boolean anyRuleFires(@Nonnull BodyRuleContext context,
                                @Nonnull java.util.List<BodyRule> rules,
                                @Nonnull RuleTrigger trigger) {
        for (BodyRule rule : rules) {
            if (rule.trigger().equals(trigger) && testQuietly(rule, context)) {
                return true;
            }
        }
        return false;
    }

    /** 条件求值失败当作不命中——坏规则不该把一次攻击变成"已授权"。 */
    private static boolean testQuietly(@Nonnull BodyRule rule, @Nonnull BodyRuleContext context) {
        try {
            return rule.condition().test(context);
        } catch (Exception e) {
            com.arsenalgraft.ArsenalGraft.LOGGER.error(
                    "[rule] 规则 {} 的条件求值失败,视为不命中", rule.describe(), e);
            return false;
        }
    }
}
