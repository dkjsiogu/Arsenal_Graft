package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.combat.CombatTuning;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则语言的表达式与条件求值。全部无 Minecraft 依赖——这正是模拟器能复用同一份求值的原因。
 */
class RuleLanguageTest {

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // ==================== 表达式 ====================

    @Test
    void bareNumberIsConstant() {
        assertEquals(2.5D, eval("2.5", new FakeRuleContext()));
    }

    @Test
    void readsSignalStrength() {
        FakeRuleContext context = new FakeRuleContext().signal(BodySignal.HEAT, 12.0D);

        assertEquals(12.0D, eval("{\"signal\": \"heat\"}", context));
        // 没写过的信号读作 0,而不是报错——残缺上下文里规则该安静失效。
        assertEquals(0.0D, eval("{\"signal\": \"rejection\"}", context));
    }

    @Test
    void arithmeticComposes() {
        FakeRuleContext context = new FakeRuleContext().signal(BodySignal.HEAT, 10.0D);

        assertEquals(13.0D, eval("{\"add\": [{\"signal\":\"heat\"}, 3]}", context));
        assertEquals(7.0D, eval("{\"sub\": [{\"signal\":\"heat\"}, 3]}", context));
        assertEquals(30.0D, eval("{\"mul\": [{\"signal\":\"heat\"}, 3]}", context));
        assertEquals(5.0D, eval("{\"div\": [{\"signal\":\"heat\"}, 2]}", context));
        assertEquals(100.0D, eval("{\"pow\": [{\"signal\":\"heat\"}, 2]}", context));
    }

    @Test
    void divisionByZeroReadsAsZeroNotInfinity() {
        // 鱼缸式 {"div":[12, count(distinct_signals)]} 在空构筑上应当是"没有加成",
        // 而不是把 Infinity 灌进后续封顶。
        assertEquals(0.0D, eval("{\"div\": [12, 0]}", new FakeRuleContext()));
    }

    @Test
    void clampBoundsTheSky() {
        String expression = "{\"clamp\": {\"value\": {\"signal\":\"heat\"}, \"min\": 1, \"max\": 8}}";

        assertEquals(8.0D, eval(expression, new FakeRuleContext().signal(BodySignal.HEAT, 999.0D)));
        assertEquals(1.0D, eval(expression, new FakeRuleContext().signal(BodySignal.HEAT, 0.0D)));
        assertEquals(4.0D, eval(expression, new FakeRuleContext().signal(BodySignal.HEAT, 4.0D)));
    }

    @Test
    void readsSignalSourceDiversity() {
        FakeRuleContext context = new FakeRuleContext().sources(BodySignal.HEAT, 3);

        assertEquals(3.0D, eval("{\"signal_sources\": \"heat\"}", context));
    }

    // ==================== 三种机制,同一门语言 ====================

    @Test
    void trunkResonanceScalesWithWiringCount() {
        // 主干共振:接在同一条信号上的器官越多,输出越猛。n 个共振器官各自 ×(1+0.25n) → n² 量级。
        String multiplier = "{\"add\": [1, {\"mul\": ["
                + "{\"count\": {\"organs_wired\": \"stored_impact\"}}, 0.25]}]}";

        assertEquals(1.0D, eval(multiplier, contextWithWiredOrgans(0)));
        assertEquals(1.5D, eval(multiplier, contextWithWiredOrgans(2)));
        assertEquals(3.0D, eval(multiplier, contextWithWiredOrgans(8)));
    }

    @Test
    void roseMuscleSelfReferentialCountingIsQuadratic() {
        // 玫瑰肌肉:每件按"同类件数"给量,n 件总量 = n × (n × 每件) → 平方增长。
        String perOrgan = "{\"mul\": [{\"count\": {\"organs_with_tag\": \"rose\"}}, 0.5]}";

        double onePiece = eval(perOrgan, contextWithTag("rose", 1));
        double fourPieces = eval(perOrgan, contextWithTag("rose", 4));

        assertEquals(0.5D, onePiece);
        assertEquals(2.0D, fourPieces);
        // 单件收益 ×4,而件数也 ×4 → 构筑总量 ×16,不是 ×4。这就是自指计数的全部魔力。
        assertEquals(0.5D * 1 * 1, onePiece * 1);
        assertEquals(2.0D * 4, fourPieces * 4);
        assertEquals(16.0D, (fourPieces * 4) / (onePiece * 1));
    }

    @Test
    void fishTankPunishesScatterNotSize() {
        // 鱼缸式反堆叠:分母是"信号种类"而不是"器官数量"——罚装得杂,不罚装得多。
        String multiplier = "{\"div\": [12, {\"count\": \"distinct_signals\"}]}";

        BuildIndex focused = new BuildIndex(List.of(
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.HEAT), List.of(BodySignal.STORED_IMPACT))
        ), List.of());
        BuildIndex scattered = new BuildIndex(List.of(
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.BLOOD_RESERVE), List.of(BodySignal.REJECTION)),
                profile(List.of(BodySignal.PHASE_CHARGE), List.of(BodySignal.ARCANE_PRESSURE))
        ), List.of());

        assertEquals(6.0D, eval(multiplier, new FakeRuleContext().build(focused)));
        assertEquals(2.0D, eval(multiplier, new FakeRuleContext().build(scattered)));
    }

    @Test
    void vitalityMultiplierGrowsExponentiallyWithBloodPieces() {
        // 生命力指数律:每件 vitality 血装 × VITALITY_BASE,件数是指数而不是系数。
        for (int pieces = 0; pieces <= 5; pieces++) {
            BuildIndex build = new BuildIndex(List.of(),
                    Collections.nCopies(pieces, "vitality"));
            double expected = Math.min(CombatTuning.VITALITY_CAP,
                    Math.pow(CombatTuning.VITALITY_BASE, pieces));
            assertEquals(expected, eval("{\"vitality_multiplier\": {}}",
                    new FakeRuleContext().build(build)), 1e-9);
        }
        // 指数律是超线性的:5 件 = 32×,不是 5×。
        double five = eval("{\"vitality_multiplier\": {}}",
                new FakeRuleContext().build(new BuildIndex(List.of(),
                        Collections.nCopies(5, "vitality"))));
        assertTrue(five > 1.3D && five <= CombatTuning.VITALITY_CAP, "去指数化后血装倍率严格受控在2倍上限内,杜绝万血膨胀");
    }

    @Test
    void effectReadsSelfAndVictimPotionLevels() {
        // 铁魔法联动:增幅法术落成药水效果后,规则按效果等级开门。
        assertEquals(2.0D, eval("{\"effect\": \"irons_spellbooks:hastened\"}",
                new FakeRuleContext().effect("irons_spellbooks:hastened", 2.0D)));
        assertEquals(3.0D, eval("{\"effect\": {\"id\": \"irons_spellbooks:fortify\", \"target\": \"victim\"}}",
                new FakeRuleContext().victimEffect("irons_spellbooks:fortify", 3.0D)));
        assertEquals(0.0D, eval("{\"effect\": \"irons_spellbooks:fortify\"}",
                new FakeRuleContext().effect("irons_spellbooks:hastened", 1.0D)));
        assertTrue(test("{\"effect\": \"irons_spellbooks:echoing_strikes\", \">=\": 1}",
                new FakeRuleContext().effect("irons_spellbooks:echoing_strikes", 1.0D)));
    }

    // ==================== 条件 ====================

    @Test
    void comparisonOperatorTurnsAnyValueIntoACondition() {
        FakeRuleContext hot = new FakeRuleContext().signal(BodySignal.HEAT, 40.0D);
        FakeRuleContext cool = new FakeRuleContext().signal(BodySignal.HEAT, 10.0D);

        assertTrue(test("{\"signal\": \"heat\", \">=\": 40}", hot));
        assertFalse(test("{\"signal\": \"heat\", \">=\": 40}", cool));
        assertTrue(test("{\"signal\": \"heat\", \"<\": 40}", cool));
    }

    @Test
    void multipleOperatorsFormARange() {
        String range = "{\"signal\": \"heat\", \">=\": 10, \"<=\": 20}";

        assertTrue(test(range, new FakeRuleContext().signal(BodySignal.HEAT, 15.0D)));
        assertFalse(test(range, new FakeRuleContext().signal(BodySignal.HEAT, 25.0D)));
        assertFalse(test(range, new FakeRuleContext().signal(BodySignal.HEAT, 5.0D)));
    }

    @Test
    void comparisonRightSideIsAlsoAnExpression() {
        // "储备低于当前血量比例"这种规则不该逼作者写死一个常数。
        FakeRuleContext context = new FakeRuleContext()
                .signal(BodySignal.BLOOD_RESERVE, 3.0D)
                .self(SelfStat.HEALTH_RATIO, 0.5D);

        assertTrue(test("{\"signal\":\"blood_reserve\", \">\": {\"mul\":[{\"self\":\"health_ratio\"}, 4]}}",
                context));
        assertFalse(test("{\"signal\":\"blood_reserve\", \">\": {\"mul\":[{\"self\":\"health_ratio\"}, 10]}}",
                context));
    }

    @Test
    void logicalCombinatorsCompose() {
        // 血怒腺的判定:低血 且 无储备 且 受击。
        String condition = "{\"all\": ["
                + "{\"self\": \"health_ratio\", \"<\": 0.3},"
                + "{\"signal\": \"blood_reserve\", \"<\": 1},"
                + "{\"signal\": \"incoming_attack\", \">\": 0}]}";

        FakeRuleContext raging = new FakeRuleContext()
                .self(SelfStat.HEALTH_RATIO, 0.2D)
                .signal(BodySignal.BLOOD_RESERVE, 0.0D)
                .signal(BodySignal.INCOMING_ATTACK, 4.0D);
        FakeRuleContext healthy = new FakeRuleContext()
                .self(SelfStat.HEALTH_RATIO, 0.9D)
                .signal(BodySignal.INCOMING_ATTACK, 4.0D);

        assertTrue(test(condition, raging));
        assertFalse(test(condition, healthy));
        assertTrue(test("{\"not\": " + condition + "}", healthy));
        assertTrue(test("{\"any\": [" + condition + ", {\"self\":\"health_ratio\", \">\":0.5}]}", healthy));
    }

    @Test
    void eventConditionsReadTheInFlightEvent() {
        FakeRuleContext mechanical = new FakeRuleContext().eventRoute("mechanical").withEventFlag("projectile");

        assertTrue(test("{\"event_route\": \"mechanical\"}", mechanical));
        assertFalse(test("{\"event_route\": \"magic\"}", mechanical));
        assertTrue(test("{\"event_flag\": \"projectile\"}", mechanical));
        assertTrue(test("{\"has_event\": true}", mechanical));
        assertTrue(test("{\"has_event\": false}", new FakeRuleContext()));
    }

    // ==================== 错误信息 ====================

    @Test
    void unknownSignalIsRejectedWithPath() {
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parseValue("{\"mul\": [{\"signal\": \"not_a_signal\"}, 2]}"));

        assertTrue(error.getMessage().contains("not_a_signal"), error.getMessage());
        // 路径要指到出错那一格,而不是只说"某处坏了"。
        assertTrue(error.path().contains("mul[0].signal"), "路径应定位到出错项,实际: " + error.path());
    }

    @Test
    void unknownExpressionListsWhatIsAvailable() {
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parseValue("{\"multiply\": [1, 2]}"));

        assertTrue(error.getMessage().contains("multiply"), error.getMessage());
        assertTrue(error.getMessage().contains("mul"), "错误信息该列出可用算子: " + error.getMessage());
    }

    @Test
    void valueExpressionUsedAsConditionSaysWhatIsMissing() {
        // 最常见的错法:忘了写比较符。给一句能直接照做的提示,而不是"未知条件"。
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parseCondition("{\"signal\": \"heat\"}"));

        assertTrue(error.getMessage().contains("比较符"), error.getMessage());
    }

    @Test
    void multiKeyExpressionIsRejected() {
        RuleParseException error = assertThrows(RuleParseException.class,
                () -> parseValue("{\"signal\": \"heat\", \"mul\": [1, 2]}"));

        assertTrue(error.getMessage().contains("正好一个键"), error.getMessage());
    }

    @Test
    void nonFiniteConstantIsRejected() {
        assertThrows(RuleParseException.class, () -> parseValue("{\"mul\": [1e400, 2]}"));
    }

    // ==================== 工具 ====================

    private static double eval(String json, RuleContext context) {
        return parseValue(json).eval(context);
    }

    private static boolean test(String json, RuleContext context) {
        return parseCondition(json).test(context);
    }

    private static RuleValue parseValue(String json) {
        return RuleParser.parseValue(json(json), new RuleParseException.Frame());
    }

    private static RuleCondition parseCondition(String json) {
        return RuleParser.parseCondition(json(json), new RuleParseException.Frame());
    }

    private static JsonElement json(String raw) {
        return JsonParser.parseString(raw);
    }

    private static FakeRuleContext contextWithWiredOrgans(int count) {
        List<ModificationBodyProfile> profiles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            profiles.add(profile(List.of(BodySignal.STORED_IMPACT), List.of()));
        }
        return new FakeRuleContext().build(new BuildIndex(profiles, List.of()));
    }

    private static FakeRuleContext contextWithTag(String tag, int count) {
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            tags.add(tag);
        }
        return new FakeRuleContext().build(new BuildIndex(List.of(), tags));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(BodyRoute.GENERAL, BodyStage.MID, BodyOrganRole.SUPPORT,
                Map.<BodyResource, Integer>of(), Map.<BodyPressure, Integer>of(), listens, outputs);
    }
}
