package com.arsenalgraft.rule;

import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.OrganBehavior;

import javax.annotation.Nonnull;

/**
 * 每 tick 流水线上的规则桥:每个相位一个实例,跑该相位上的全部数据规则。
 *
 * <p>与事件桥不同,tick 相位没有"承重"语义(不存在"没人匹配就整件事不发生"),
 * 所以 {@link #matches} 只做便宜的存在性检查,条件判定留给 {@link RuleEngine}。</p>
 *
 * <p>SENSE 相位额外负责 {@link RuleAttributeState#sweep}:先清掉过期的规则属性修饰符,
 * 再让本 tick 命中的规则重新挂上。这样"逐 tick 续期"的属性效果在条件不再成立时
 * 会自动消失,不需要每条规则自己写清理——与 {@code SynergyBehavior} 同一个思路。</p>
 */
public final class RuleDrivenOrganBehavior implements OrganBehavior {

    private final BodyTickPhase phase;
    private final RuleTrigger trigger;

    public RuleDrivenOrganBehavior(@Nonnull BodyTickPhase phase) {
        if (phase == BodyTickPhase.DECAY) {
            throw new IllegalArgumentException("DECAY 是流水线尾,不是行为槽");
        }
        this.phase = phase;
        this.trigger = RuleTrigger.tick(phase);
    }

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return phase;
    }

    @Override
    public int priority() {
        // 排在硬编码器官之后:迁移期两者并存时,数据规则读到的是既有器官已经写好的信号。
        return 100;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        // SENSE 相位即使没有规则也要跑一次,好把上一 tick 的规则属性修饰符扫掉
        // (玩家可能刚卸掉带规则的改造)。
        return phase == BodyTickPhase.SENSE || !InstalledRules.forContext(context).isEmpty();
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        if (phase == BodyTickPhase.SENSE) {
            RuleAttributeState.sweep(context.body(), context.gameTime());
        }
        BodyRuleContext ruleContext = new BodyRuleContext(context, null);
        if (ruleContext.rules().isEmpty()) {
            return;
        }
        RuleEngine.run(ruleContext, ruleContext.rules(), trigger);
    }
}
