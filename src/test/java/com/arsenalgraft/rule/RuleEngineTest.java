package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则引擎的求值与挂载点行为:效果真的落到事件/黑板上、挂载点过滤正确、坏规则被隔离、
 * 以及事件总线的承重规则不被规则桥破坏。
 */
class RuleEngineTest {

    private static final ResourceLocation SOURCE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "test_organ");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // ==================== 效果落地 ====================

    @Test
    void multiplyEventScalesResolvedOutput() {
        BodyEvent event = attackEvent(10.0D);
        BodyRuleContext context = contextFor(event);

        RuleEngine.run(context, rules("""
                [{ "when": {"bus":"attack","role":"amplifier"}, "then": [{ "multiply_event": 2.5 }] }]
                """), RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.AMPLIFIER));

        assertEquals(2.5D, event.multiplier(), 1e-9);
        assertEquals(25.0D, event.totalMagnitude(), 1e-9);
    }

    @Test
    void amplifierRateCanComeFromTheBuildItself() {
        // 这条测试是整个方向的要点:倍率不是 JSON 里的常数,是从构筑接线算出来的。
        BodyEvent event = attackEvent(10.0D);
        BodyRuleContext context = contextFor(event);

        RuleEngine.run(context, rules("""
                [{
                  "when": {"bus":"attack","role":"amplifier"},
                  "then": [{ "multiply_event": {"add": [1, {"mul": [
                      {"count": {"organs_wired": "stored_impact"}}, 0.25]}]} }]
                }]
                """), RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.AMPLIFIER));

        // 空构筑 → 接线数 0 → 倍率 1.0,规则形同不存在。放大器单独站着是死的。
        assertEquals(1.0D, event.multiplier(), 1e-9);
    }

    @Test
    void addBonusFeedsTheModifierChannel() {
        BodyEvent event = attackEvent(4.0D);
        BodyRuleContext context = contextFor(event);

        RuleEngine.run(context, rules("""
                [{ "when": {"bus":"attack","role":"modifier"}, "then": [{ "add_bonus": 3 }] }]
                """), RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.MODIFIER));

        assertEquals(3.0D, event.bonus(), 1e-9);
        assertEquals(7.0D, event.totalMagnitude(), 1e-9);
    }

    @Test
    void signalEffectsWriteAccumulateAndConsume() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);
        RuleTrigger tick = RuleTrigger.tick(BodyTickPhase.SENSE);

        RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"}, "then": [
                    { "add_signal": { "signal": "stored_impact", "amount": 6 } }
                ]}]
                """), tick);
        assertEquals(6.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9);

        // 再跑一次:累加而不是覆盖。
        RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"}, "then": [
                    { "add_signal": { "signal": "stored_impact", "amount": 4 } }
                ]}]
                """), tick);
        assertEquals(10.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9);

        RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"}, "then": [
                    { "consume_signal": { "signal": "stored_impact", "amount": 7 } }
                ]}]
                """), tick);
        assertEquals(3.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9);
    }

    @Test
    void consumingMoreThanPresentClearsTheSignal() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.0D, "test", null);
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);

        RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"}, "then": [
                    { "consume_signal": { "signal": "stored_impact", "amount": 99 } }
                ]}]
                """), RuleTrigger.tick(BodyTickPhase.SENSE));

        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void signalAmountCanBeAnExpressionOverTheBlackboard() {
        // 压力熔炉式兑现:按现有压力的百分比炼出储备。
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.HEAT, 50.0D, "test", null);
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);

        RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"},
                   "if": { "signal": "heat", ">=": 40 },
                   "then": [
                     { "add_signal": { "signal": "stored_impact",
                                       "amount": {"mul": [{"signal":"heat"}, 0.06]} } },
                     { "consume_signal": { "signal": "heat",
                                           "amount": {"mul": [{"signal":"heat"}, 0.06]} } }
                   ]}]
                """), RuleTrigger.tick(BodyTickPhase.SENSE));

        assertEquals(3.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9);
        assertEquals(47.0D, strength(network, BodySignal.HEAT), 1e-9);
    }

    // ==================== 挂载点过滤与条件门控 ====================

    @Test
    void rulesOnlyFireOnTheirOwnTrigger() {
        BodyEvent event = attackEvent(10.0D);
        BodyRuleContext context = contextFor(event);
        List<BodyRule> parsed = rules("""
                [{ "when": {"bus":"cast","role":"reactor"}, "then": [{ "multiply_event": 5 }] }]
                """);

        int fired = RuleEngine.run(context, parsed,
                RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.REACTOR));

        assertEquals(0, fired);
        assertEquals(1.0D, event.multiplier(), 1e-9);
    }

    @Test
    void roleIsPartOfTheTriggerIdentity() {
        // 同一条总线的不同角色是不同挂载点——放大和响应不该互相顶替。
        BodyEvent event = attackEvent(10.0D);
        BodyRuleContext context = contextFor(event);
        List<BodyRule> parsed = rules("""
                [{ "when": {"bus":"attack","role":"amplifier"}, "then": [{ "multiply_event": 5 }] }]
                """);

        assertEquals(0, RuleEngine.run(context, parsed,
                RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.REACTOR)));
        assertEquals(1, RuleEngine.run(context, parsed,
                RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.AMPLIFIER)));
    }

    @Test
    void failingConditionSkipsEffects() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.HEAT, 5.0D, "test", null);
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);

        int fired = RuleEngine.run(context, rules("""
                [{ "when": {"tick":"sense"},
                   "if": { "signal": "heat", ">=": 40 },
                   "then": [{ "add_signal": { "signal": "stored_impact", "amount": 10 } }] }]
                """), RuleTrigger.tick(BodyTickPhase.SENSE));

        assertEquals(0, fired);
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    // ==================== 承重规则 ====================

    @Test
    void sourceBridgeDoesNotAuthoriseWhenNoRuleFires() {
        // 事件总线的承重性:没有 SOURCE 匹配 ⇒ 事件是 no-op。规则桥绝不能无脑 matches=true,
        // 否则每个事件都被标记成已授权,整条总线的承重性就没了。
        BodyEvent event = attackEvent(1.0D);
        BodyRuleContext context = contextFor(event);
        RuleTrigger source = RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.SOURCE);

        assertFalse(RuleDrivenEventOrgan.anyRuleFires(context, List.of(), source),
                "没有任何规则时不该授权事件");

        List<BodyRule> wrongBus = rules("""
                [{ "when": {"bus":"mine","role":"source"}, "then": [{ "set_magnitude": 1 }] }]
                """);
        assertFalse(RuleDrivenEventOrgan.anyRuleFires(context, wrongBus, source),
                "挂在别的总线上的规则不该授权本事件");

        List<BodyRule> conditionFalse = rules("""
                [{ "when": {"bus":"attack","role":"source"},
                   "if": { "signal": "heat", ">=": 999 },
                   "then": [{ "set_magnitude": 1 }] }]
                """);
        assertFalse(RuleDrivenEventOrgan.anyRuleFires(context, conditionFalse, source),
                "条件不成立的规则不该授权本事件");
    }

    @Test
    void sourceBridgeAuthorisesWhenARuleActuallyFires() {
        BodyEvent event = attackEvent(1.0D);
        BodyRuleContext context = contextFor(event);

        List<BodyRule> parsed = rules("""
                [{ "when": {"bus":"attack","role":"source"}, "then": [{ "set_magnitude": 3 }] }]
                """);

        assertTrue(RuleDrivenEventOrgan.anyRuleFires(context, parsed,
                RuleTrigger.bus(BodyEventType.ATTACK, BodyEventRole.SOURCE)));
    }

    // ==================== 失败隔离 ====================

    @Test
    void aThrowingEffectDoesNotStopOtherRules() {
        // 规则跑在原版伤害/破坏处理器内部,一条坏规则不能带崩其它规则或原版动作。
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);
        RuleTrigger tick = RuleTrigger.tick(BodyTickPhase.SENSE);

        BodyRule exploding = new BodyRule(SOURCE, 0, 0, tick, RuleCondition.ALWAYS,
                List.of(ctx -> {
                    throw new IllegalStateException("boom");
                }));
        BodyRule healthy = rules("""
                [{ "when": {"tick":"sense"}, "then": [
                    { "add_signal": { "signal": "stored_impact", "amount": 5 } }] }]
                """).get(0);

        int fired = RuleEngine.run(context, List.of(exploding, healthy), tick);

        assertEquals(1, fired, "坏规则不算命中,好规则照常执行");
        assertEquals(5.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9);
    }

    @Test
    void aFailingEffectRollsBackTheWholeRule() {
        // 效果是一串操作,常见形态是"先 consume 储备,再 emit 产出"。中途抛错若不回滚,
        // 就会留下"花了储备却没产出"的半状态——这正是数据驱动最容易悄悄坏掉的地方。
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 10.0D, "test", null);
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);
        RuleTrigger tick = RuleTrigger.tick(BodyTickPhase.SENSE);

        BodyRule halfway = new BodyRule(SOURCE, 0, 0, tick, RuleCondition.ALWAYS, List.of(
                // ① 先花掉储备
                RuleParser.parseEffect(json("""
                        { "consume_signal": { "signal": "stored_impact", "amount": 6 } }
                        """), new RuleParseException.Frame()),
                // ② 再炸掉——若无回滚,储备就白花了
                ctx -> {
                    throw new IllegalStateException("boom");
                }));

        assertFalse(RuleEngine.runOne(context, halfway), "抛错的规则不算命中");
        assertEquals(10.0D, strength(network, BodySignal.STORED_IMPACT), 1e-9,
                "黑板必须回滚到规则执行前,不能留下花了储备却没产出的半状态");
    }

    @Test
    void aThrowingConditionIsTreatedAsMiss() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);

        BodyRule broken = new BodyRule(SOURCE, 0, 0, RuleTrigger.tick(BodyTickPhase.SENSE),
                ctx -> {
                    throw new IllegalStateException("condition boom");
                },
                List.of(ctx -> network.addDecayingState(BodySignal.HEAT, 5.0D, "x", null)));

        assertFalse(RuleEngine.runOne(context, broken));
        assertFalse(network.has(BodySignal.HEAT), "条件炸了不该把效果放出去");
    }

    @Test
    void cooldownGateBindsCurrentRuleDuringConditionEvaluationSoRulesDoNotCollide() {
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);
        RuleTrigger tick = RuleTrigger.tick(BodyTickPhase.SENSE);
        net.minecraft.nbt.CompoundTag cdStore = new net.minecraft.nbt.CompoundTag();
        java.util.List<String> seenKeys = new java.util.ArrayList<>();

        ResourceLocation sourceA = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "counter_a");
        ResourceLocation sourceB = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "counter_b");
        BodyRule ruleA = new BodyRule(sourceA, 0, 0, tick, ctx -> {
            BodyRule bound = ((BodyRuleContext) ctx).currentRule();
            seenKeys.add(BodyRuleContext.cooldownKey(bound));
            return BodyRuleContext.tryAcquireCooldown(cdStore, bound, 100L, 40);
        }, List.of());
        BodyRule ruleB = new BodyRule(sourceB, 0, 0, tick, ctx -> {
            BodyRule bound = ((BodyRuleContext) ctx).currentRule();
            seenKeys.add(BodyRuleContext.cooldownKey(bound));
            return BodyRuleContext.tryAcquireCooldown(cdStore, bound, 100L, 40);
        }, List.of());

        assertTrue(RuleEngine.runOne(context, ruleA));
        assertTrue(RuleEngine.runOne(context, ruleB), "Rule B must not share cooldown with Rule A");
        assertFalse(RuleEngine.runOne(context, ruleA), "Rule A must be blocked by its own cooldown");
        assertEquals(List.of(
                "ArsenalRuleCd:arsenalgraft:counter_a#0",
                "ArsenalRuleCd:arsenalgraft:counter_b#0",
                "ArsenalRuleCd:arsenalgraft:counter_a#0"), seenKeys);
        assertFalse(cdStore.contains("ArsenalRuleCd:global"), "Cooldown must never fall back to global");
        assertEquals(null, context.currentRule(), "currentRule must be restored after evaluation");
    }

    // ==================== 工具 ====================

    private static BodyEvent attackEvent(double magnitude) {
        return new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.LIMB,
                BodyRoute.MECHANICAL, magnitude, null);
    }

    private static BodyRuleContext contextFor(BodyEvent event) {
        return new BodyRuleContext(BodyContext.detached(new BodySignalNetwork(), List.of()), event);
    }

    private static double strength(BodySignalNetwork network, BodySignal signal) {
        return network.read(signal).map(BodySignalValue::strength).orElse(0.0D);
    }

    private static List<BodyRule> rules(String rulesArray) {
        JsonObject template = new JsonObject();
        template.add("rules", JsonParser.parseString(rulesArray));
        return RuleParser.parseRules(SOURCE, template);
    }

    private static com.google.gson.JsonElement json(String raw) {
        return JsonParser.parseString(raw);
    }
}
