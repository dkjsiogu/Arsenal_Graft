package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.support.SharedRuleTestSupport;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规则执行顺序的确定性。
 *
 * <p>这组测试针对的是一个具体的、已经被引入过的缺陷:共享规则由数据包加载器以 {@code Map} 交付,
 * 迭代序不保证;而单测按文件系统序加载。两边不一致就会出现"测试全绿而线上顺序不同"——
 * 这类问题在真实服务器上表现为偶发的、跟平台相关的行为差异,最难查。</p>
 *
 * <p>解法是让**解析出口即有序**({@link BodyRule#ORDER}:priority → source → index),
 * 并让运行时装载与测试装载走同一个排序。</p>
 */
class RuleOrderingTest {

    private static final ResourceLocation A =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aaa_first");
    private static final ResourceLocation Z =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "zzz_last");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void priorityBeatsSourceName() {
        // 显式 priority 是唯一该用来表达"我必须在它之后"的手段。
        List<BodyRule> rules = new ArrayList<>();
        rules.addAll(parse(Z, """
                [{ "when": {"tick":"sense"}, "priority": -10,
                   "then": [{ "add_signal": {"signal":"heat","amount":1} }] }]
                """));
        rules.addAll(parse(A, """
                [{ "when": {"tick":"sense"}, "priority": 50,
                   "then": [{ "add_signal": {"signal":"heat","amount":1} }] }]
                """));

        List<BodyRule> sorted = BodyRule.sorted(rules);

        assertEquals(Z, sorted.get(0).source(), "priority -10 应排在 50 之前,哪怕它的名字排后面");
        assertEquals(A, sorted.get(1).source());
    }

    @Test
    void samePriorityFallsBackToStableSourceAndIndex() {
        List<BodyRule> rules = new ArrayList<>();
        rules.addAll(parse(Z, """
                [{ "when": {"tick":"sense"}, "then": [{ "add_signal": {"signal":"heat","amount":1} }] }]
                """));
        rules.addAll(parse(A, """
                [
                  { "when": {"tick":"sense"}, "then": [{ "add_signal": {"signal":"heat","amount":1} }] },
                  { "when": {"tick":"sense"}, "then": [{ "add_signal": {"signal":"heat","amount":2} }] }
                ]
                """));

        List<BodyRule> sorted = BodyRule.sorted(rules);

        assertEquals(List.of("arsenalgraft:aaa_first#0", "arsenalgraft:aaa_first#1", "arsenalgraft:zzz_last#0"),
                sorted.stream().map(r -> r.source() + "#" + r.index()).toList());
    }

    @Test
    void orderIsIndependentOfInputOrder() {
        // 这条是核心:无论加载器以什么顺序把规则交上来,最终执行序都一样。
        List<BodyRule> rules = new ArrayList<>();
        rules.addAll(parse(A, """
                [{ "when": {"tick":"sense"}, "then": [{ "add_signal": {"signal":"heat","amount":1} }] }]
                """));
        rules.addAll(parse(Z, """
                [{ "when": {"tick":"sense"}, "priority": 5,
                   "then": [{ "add_signal": {"signal":"heat","amount":1} }] }]
                """));

        List<String> forward = ids(BodyRule.sorted(rules));
        Collections.reverse(rules);
        List<String> reversed = ids(BodyRule.sorted(rules));

        assertEquals(forward, reversed, "打乱输入顺序后,排序结果必须一致");
    }

    @Test
    void shippedSharedRulesLoadInADeterministicOrder() {
        // 真实发布的共享规则:连着装两次,顺序必须完全一致。
        SharedRuleTestSupport.loadShippedRules();
        List<String> first = ids(SharedRuleLoader.all());
        SharedRuleTestSupport.loadShippedRules();
        List<String> second = ids(SharedRuleLoader.all());

        assertEquals(first, second);
        assertTrue(first.size() >= 5, "应当装到了发布的共享规则,实际: " + first.size());
    }

    @Test
    void higherPriorityRuleObservesWhatTheEarlierOneWrote() {
        // 端到端:priority 真的决定了谁先跑,而不只是排序算法自娱自乐。
        BodySignalNetwork network = new BodySignalNetwork();
        BodyRuleContext context = new BodyRuleContext(BodyContext.detached(network, List.of()), null);

        List<BodyRule> rules = new ArrayList<>();
        // 后跑的(priority 10)把前一条写进来的 heat 翻倍搬进 stored_impact。
        rules.addAll(parse(Z, """
                [{ "when": {"tick":"sense"}, "priority": 10,
                   "then": [{ "add_signal": {"signal":"stored_impact",
                              "amount": {"mul":[{"signal":"heat"}, 2]}} }] }]
                """));
        // 先跑的(priority -10)写 heat=5。
        rules.addAll(parse(A, """
                [{ "when": {"tick":"sense"}, "priority": -10,
                   "then": [{ "add_signal": {"signal":"heat","amount":5} }] }]
                """));

        RuleEngine.run(context, BodyRule.sorted(rules), RuleTrigger.tick(BodyTickPhase.SENSE));

        assertEquals(10.0D, network.read(BodySignal.STORED_IMPACT)
                        .map(BodySignalValue::strength).orElse(0.0D), 1e-9,
                "priority 10 的规则应当读到 priority -10 写下的 heat=5");
    }

    private static List<String> ids(List<BodyRule> rules) {
        return rules.stream().map(r -> r.source() + "#" + r.index()).toList();
    }

    private static List<BodyRule> parse(ResourceLocation source, String rulesArray) {
        JsonObject template = new JsonObject();
        template.add("rules", JsonParser.parseString(rulesArray));
        return RuleParser.parseRules(source, template);
    }
}
