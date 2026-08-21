package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.organ.BodyContext;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则伤害链的新语义:规则投出的伤害重新进规则层(可被增幅、可触发别的改造),
 * 但每条规则在一次根伤害链里只发射一次,叠加事件预算与深度上限保证不自激。
 *
 * <p>纯 JUnit 造不出 {@code DamageSource} / {@code LivingEntity},所以这里锁的是
 * 伤害链状态机与 {@link RuleEngine} 的去重/标记管线;真实 hurt 投递由实机 autoshot 验证。</p>
 */
class RuleDamageChainGuardTest {

    private static final ResourceLocation SOURCE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "test_guard");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @AfterEach
    void clearThreadLocalChain() {
        RuleDamageChain.exit();
    }

    // ==================== 发射者去重 ====================

    @Test
    void exhaustedRuleIsSkippedButOtherRulesStillRun() {
        RuleDamageChain chain = RuleDamageChain.enter();
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(
                BodyContext.detached(network, List.of()), null, null, chain);
        RuleTrigger dealt = RuleTrigger.damage(RuleTrigger.DamageDirection.DEALT);

        BodyRule alreadyEmitted = new BodyRule(SOURCE, 0, 0, dealt, RuleCondition.ALWAYS,
                List.of(ctx -> network.addDecayingState(BodySignal.HEAT, 1.0D, "guard", null)));
        chain.markEmitted(context.damageRuleKey(alreadyEmitted));

        // 发射过的规则必须被跳过:电弧不会触发电弧自己。
        assertEquals(0, RuleEngine.run(context, List.of(alreadyEmitted), dealt),
                "同一条规则在伤害链里不能第二次发射");
        assertFalse(network.has(BodySignal.HEAT));

        // 没发射过的规则照常跑:电弧可以触发别的改造。
        BodyRule other = new BodyRule(SOURCE, 1, 0, dealt, RuleCondition.ALWAYS,
                List.of(ctx -> network.addDecayingState(BodySignal.HEAT, 2.0D, "guard", null)));
        assertEquals(1, RuleEngine.run(context, List.of(other), dealt));
        assertEquals(2.0D, strength(network), 1e-9);
    }

    @Test
    void withoutDamageChainNothingIsSuppressed() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);
        RuleTrigger dealt = RuleTrigger.damage(RuleTrigger.DamageDirection.DEALT);

        BodyRule rule = new BodyRule(SOURCE, 0, 0, dealt, RuleCondition.ALWAYS,
                List.of(ctx -> network.addDecayingState(BodySignal.HEAT, 3.0D, "guard", null)));

        assertEquals(1, RuleEngine.run(context, List.of(rule), dealt));
        assertEquals(3.0D, strength(network), 1e-9);
    }

    // ==================== 发射键管线 ====================

    @Test
    void currentRuleKeyIsExposedToEffectsAndRestoredAfterwards() {
        RuleDamageChain chain = RuleDamageChain.enter();
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(
                BodyContext.detached(network, List.of()), null, null, chain);
        RuleTrigger dealt = RuleTrigger.damage(RuleTrigger.DamageDirection.DEALT);

        AtomicReference<String> seenKey = new AtomicReference<>();
        BodyRule probe = new BodyRule(SOURCE, 2, 0, dealt, RuleCondition.ALWAYS,
                List.of(ctx -> seenKey.set(ctx.currentDamageRuleKey())));

        assertTrue(RuleEngine.runOne(context, probe));

        // 效果执行期间能看到"正在执行哪条规则"的发射键,伤害类效果据此给产出打标记。
        assertEquals("detached|arsenalgraft:test_guard#2", seenKey.get());
        assertNull(context.currentRule(), "规则执行完必须恢复 currentRule,不能污染后续规则");
    }

    // ==================== 预算与深度安全网 ====================

    @Test
    void budgetAndDepthLimitRuleLayer() {
        // 事件预算:嵌套 hurt 进进出出(深度回到 0),预算计数只增不减。
        RuleDamageChain chain = RuleDamageChain.enter();
        assertTrue(chain.ruleLayerAllowed(), "根伤害层永远允许进规则层");

        for (int i = 0; i < RuleDamageChain.MAX_RULE_DAMAGE_EVENTS; i++) {
            chain.pushDamage();
            chain.popDamage();
        }
        assertEquals(0, chain.depth());
        assertTrue(chain.ruleLayerAllowed(), "第 MAX 次规则伤害仍允许进规则层");
        chain.pushDamage();
        assertFalse(chain.ruleLayerAllowed(), "超过事件预算后不再进规则层");
        chain.popDamage();
        RuleDamageChain.exit();

        // 深度安全网:独立开一条新链,事件预算还远没到,纯深度超限也要兜底。
        chain = RuleDamageChain.enter();
        for (int i = 0; i < RuleDamageChain.MAX_DEPTH; i++) {
            chain.pushDamage();
        }
        assertTrue(chain.ruleLayerAllowed(), "深度 MAX 仍允许");
        chain.pushDamage();
        assertFalse(chain.ruleLayerAllowed(), "深度安全网同样要兜底");
        for (int i = 0; i <= RuleDamageChain.MAX_DEPTH; i++) {
            chain.popDamage();
        }
        assertTrue(chain.ruleLayerAllowed());
    }

    @Test
    void emittedRuleKeysAreRememberedAcrossTheChain() {
        RuleDamageChain chain = RuleDamageChain.enter();
        chain.markEmitted("player:x|arsenalgraft:chain_arc_coil#0");
        chain.markEmitted("player:y|arsenalgraft:percent_reaper#0");

        assertTrue(chain.hasEmitted("player:x|arsenalgraft:chain_arc_coil#0"));
        assertTrue(chain.hasEmitted("player:y|arsenalgraft:percent_reaper#0"));
        assertFalse(chain.hasEmitted("player:x|arsenalgraft:percent_reaper#0"));
        assertEquals(2, chain.emittedRules());

        RuleDamageChain.exit();
        assertFalse(RuleDamageChain.isActive(), "exit 之后线程上没有残留链");
        assertEquals(0, RuleDamageChain.enter().emittedRules(), "新链是干净的");
    }

    @Test
    void chainDepthAndEventsAreReadableThroughEventFields() {
        RuleDamageChain chain = RuleDamageChain.enter();
        BodyRuleContext context = new BodyRuleContext(
                BodyContext.detached(new BodySignalNetwork(), List.of()), null, null, chain);

        // 根伤害层:链深 0,还没有任何规则伤害事件。
        assertEquals(0.0D, context.event(EventField.CHAIN_DEPTH));
        assertEquals(0.0D, context.event(EventField.CHAIN_EVENTS));

        // 第一层规则投递的伤害:进规则层时 depth=1、events=1。
        chain.markEmitted("player:x|arsenalgraft:chain_arc_coil#0");
        chain.pushDamage();
        assertEquals(1.0D, context.event(EventField.CHAIN_DEPTH));
        assertEquals(1.0D, context.event(EventField.CHAIN_EVENTS));

        // 第二层:链深继续涨,预算计数只增不减。
        chain.pushDamage();
        assertEquals(2.0D, context.event(EventField.CHAIN_DEPTH));
        assertEquals(2.0D, context.event(EventField.CHAIN_EVENTS));
        chain.popDamage();
        chain.popDamage();
        assertEquals(0.0D, context.event(EventField.CHAIN_DEPTH));
        assertEquals(2.0D, context.event(EventField.CHAIN_EVENTS));
    }

    // ==================== 工具 ====================

    private static double strength(BodySignalNetwork network) {
        return network.read(BodySignal.HEAT).map(BodySignalValue::strength).orElse(0.0D);
    }
}
