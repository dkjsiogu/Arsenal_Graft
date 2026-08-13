package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 规则整体解析:挂载点、缺字段、路径定位。 */
class RuleParserTest {

    private static final ResourceLocation SOURCE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "test_organ");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void templateWithoutRulesParsesToEmptyList() {
        // 现存 72 个模板一个 rules 字段都没有,解析必须是无痛的。
        assertTrue(RuleParser.parseRules(SOURCE, object("{\"slotType\": \"INTERNAL\"}")).isEmpty());
    }

    @Test
    void parsesBusTriggerWithExplicitRole() {
        List<BodyRule> rules = parse("""
                [{
                  "when": { "bus": "attack", "role": "amplifier" },
                  "then": [{ "multiply_event": 1.5 }]
                }]
                """);

        assertEquals(1, rules.size());
        RuleTrigger trigger = rules.get(0).trigger();
        assertEquals(RuleTrigger.Kind.BUS, trigger.kind());
        assertEquals(BodyEventType.ATTACK, trigger.bus());
        assertEquals(BodyEventRole.AMPLIFIER, trigger.role());
    }

    @Test
    void busShorthandDefaultsToReactor() {
        // "这件事发生之后我做点什么"是最常见的意图,所以简写默认 reactor。
        List<BodyRule> rules = parse("""
                [{ "when": "mine", "then": [{ "add_signal": { "signal": "heat", "amount": 1 } }] }]
                """);

        assertEquals(BodyEventType.MINE, rules.get(0).trigger().bus());
        assertEquals(BodyEventRole.REACTOR, rules.get(0).trigger().role());
    }

    @Test
    void parsesTickLifecycleAndDamageTriggers() {
        List<BodyRule> rules = parse("""
                [
                  { "when": { "tick": "sense" },        "then": [{ "heal": 1 }] },
                  { "when": { "lifecycle": "install" }, "then": [{ "heal": 1 }] },
                  { "when": { "damage": "taken" },      "then": [{ "heal": 1 }] }
                ]
                """);

        assertEquals(BodyTickPhase.SENSE, rules.get(0).trigger().phase());
        assertEquals(RuleTrigger.Lifecycle.INSTALL, rules.get(1).trigger().lifecycle());
        assertEquals(RuleTrigger.DamageDirection.TAKEN, rules.get(2).trigger().damage());
    }

    @Test
    void decayPhaseIsNotMountable() {
        // DECAY 是流水线尾巴,不是行为槽——挂上去只会得到未定义的顺序。
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parse("[{ \"when\": {\"tick\": \"decay\"}, \"then\": [{\"heal\": 1}] }]"));

        assertTrue(error.getMessage().contains("decay"), error.getMessage());
    }

    @Test
    void omittedIfMeansAlways() {
        List<BodyRule> rules = parse("""
                [{ "when": "attack", "then": [{ "multiply_event": 2 }] }]
                """);

        assertSame(RuleCondition.ALWAYS, rules.get(0).condition());
    }

    @Test
    void missingWhenOrThenIsRejected() {
        assertThrows(RuleParseException.class,
                () -> parse("[{ \"then\": [{\"heal\": 1}] }]"));
        assertThrows(RuleParseException.class,
                () -> parse("[{ \"when\": \"attack\" }]"));
    }

    @Test
    void emptyThenIsRejected() {
        // 一条什么都不做的规则多半是写漏了,不该静默通过。
        assertThrows(RuleParseException.class,
                () -> parse("[{ \"when\": \"attack\", \"then\": [] }]"));
    }

    @Test
    void errorPathPointsAtTheOffendingRule() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [
                  { "when": "attack", "then": [{ "multiply_event": 2 }] },
                  { "when": "attack", "then": [{ "multiply_event": {"mul": [1, {"signal": "nope"}]} }] }
                ]
                """));

        assertTrue(error.path().startsWith("rules[1]"), "应定位到第二条规则,实际: " + error.path());
        assertTrue(error.path().contains("then[0].multiply_event.mul[1].signal"),
                "应定位到具体那一格,实际: " + error.path());
    }

    @Test
    void unknownEffectListsWhatIsAvailable() {
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parse("[{ \"when\": \"attack\", \"then\": [{\"explode\": 1}] }]"));

        assertTrue(error.getMessage().contains("explode"), error.getMessage());
        assertTrue(error.getMessage().contains("multiply_event"),
                "错误信息该列出可用效果: " + error.getMessage());
    }

    @Test
    void describeCarriesEnoughToLocateTheRule() {
        BodyRule rule = parse("[{ \"when\": {\"tick\":\"sense\"}, \"then\": [{\"heal\": 1}] }]").get(0);

        assertEquals("arsenalgraft:test_organ#0(tick:sense)", rule.describe());
    }

    private static List<BodyRule> parse(String rulesArray) {
        JsonObject template = new JsonObject();
        template.add("rules", JsonParser.parseString(rulesArray));
        return RuleParser.parseRules(SOURCE, template);
    }

    private static JsonObject object(String raw) {
        return JsonParser.parseString(raw).getAsJsonObject();
    }
}
