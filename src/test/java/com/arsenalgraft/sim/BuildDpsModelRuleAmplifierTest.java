package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.support.TemplateTestSupport;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleParser;
import com.arsenalgraft.rule.RuleRegistries;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模拟器对**规则驱动的放大器**求值。
 *
 * <p>补的是一个具体缺口:放大器脱糖之后,一部分放大器(如"蓄能 ≥12 才翻倍")是写成
 * 带条件的规则的。模拟器此前只调 {@code AmplifierSolver},这类放大器在模型里等于**不存在**,
 * 装了它们的构筑会被系统性低估——而模拟器正是用来判断平衡的。</p>
 *
 * <p>这组测试锁住:条件命中就进模型、条件不命中就不进、发布的模板真的能被模拟器求值。</p>
 */
class BuildDpsModelRuleAmplifierTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void conditionalAmplifierCountsWhenItsConditionHolds() {
        // 构筑里有 3 个输出 stored_impact 的器官 → 建模蓄能 = 3 × STORED_IMPACT_AVG(2.0) = 6,
        // 门槛设 4 → 命中 → ×2。
        ModificationTemplate gated = ruleTemplate("gated_amp", """
                [{ "when": {"bus":"attack","role":"amplifier"},
                   "if": { "signal": "stored_impact", ">=": 4 },
                   "then": [{ "multiply_event": 2.0 }] }]
                """, List.of(BodySignal.STORED_IMPACT));

        List<ModificationTemplate> build = List.of(
                gated,
                producer("p1"), producer("p2"));

        assertEquals(2.0D, BuildDpsModel.ruleMultiplier(build, "attack", "mechanical"), 1e-9,
                "条件命中时,规则放大器必须进模型");
    }

    @Test
    void conditionalAmplifierIsIgnoredWhenItsConditionFails() {
        // 同一条规则,门槛抬到远高于建模蓄能 → 不命中 → 不乘。
        ModificationTemplate gated = ruleTemplate("gated_amp", """
                [{ "when": {"bus":"attack","role":"amplifier"},
                   "if": { "signal": "stored_impact", ">=": 999 },
                   "then": [{ "multiply_event": 2.0 }] }]
                """, List.of(BodySignal.STORED_IMPACT));

        assertEquals(1.0D, BuildDpsModel.ruleMultiplier(List.of(gated), "attack", "mechanical"), 1e-9,
                "条件不成立的放大器不该被计入——这正是只调求解器时会误算的地方");
    }

    @Test
    void ruleAmplifierOnAnotherBusDoesNotLeak() {
        ModificationTemplate castAmp = ruleTemplate("cast_amp", """
                [{ "when": {"bus":"cast","role":"amplifier"},
                   "then": [{ "multiply_event": 3.0 }] }]
                """, List.of());

        assertEquals(1.0D, BuildDpsModel.ruleMultiplier(List.of(castAmp), "attack", "mechanical"), 1e-9);
        assertEquals(3.0D, BuildDpsModel.ruleMultiplier(List.of(castAmp), "cast", "magic"), 1e-9);
    }

    @Test
    void buildCountingAmplifierScalesWithTheBuild() {
        // 主干共振:倍率来自"有多少器官接在 stored_impact 上"——模拟器必须能算出这个差别,
        // 否则"构筑本身成为数值来源"这套设计在平衡评估里是看不见的。
        ModificationTemplate resonator = ruleTemplate("resonator", """
                [{ "when": {"bus":"attack","role":"amplifier"},
                   "then": [{ "multiply_event": {"add":[1, {"mul":[
                       {"count":{"organs_wired":"stored_impact"}}, 0.25]}]} }] }]
                """, List.of(BodySignal.STORED_IMPACT));

        double lean = BuildDpsModel.ruleMultiplier(List.of(resonator), "attack", "mechanical");
        double wide = BuildDpsModel.ruleMultiplier(
                List.of(resonator, producer("p1"), producer("p2"), producer("p3")),
                "attack", "mechanical");

        assertEquals(1.25D, lean, 1e-9, "只有自己接在主干上 → 1 + 1×0.25");
        assertEquals(2.0D, wide, 1e-9, "四个器官接在主干上 → 1 + 4×0.25");
        assertTrue(wide > lean, "主干越宽,模拟器给出的乘区必须越大");
    }

    @Test
    void shippedKineticOverdriveIsEvaluableBySimulator() {
        // 端到端:发布的模板真的能被模拟器求值,而不只是测试里手写的规则能。
        ModificationTemplate overdrive = shippedTemplate("kinetic_overdrive");
        assertTrue(overdrive.getRules().stream()
                        .anyMatch(rule -> rule.trigger().kind() == com.arsenalgraft.rule.RuleTrigger.Kind.BUS),
                "kinetic_overdrive 应当带总线规则");

        // 单件:建模蓄能 = 1 个产出器官 × 2.0 = 2 < 12 → 不命中。
        assertEquals(1.0D, BuildDpsModel.ruleMultiplier(List.of(overdrive), "attack", "mechanical"), 1e-9,
                "蓄能不够时超频器不生效——模拟器必须体现这个门槛");

        // 堆够蓄能产出器官才生效:超频器自己不产 stored_impact,需要 6 个产出器官
        // (6 × STORED_IMPACT_AVG 2.0 = 12 ≥ 门槛 12)。这个"要多少件才点得着"本身就是
        // 模拟器该回答的平衡问题——只调求解器时它连问都问不出来。
        List<ModificationTemplate> charged = List.of(overdrive,
                producer("p1"), producer("p2"), producer("p3"),
                producer("p4"), producer("p5"), producer("p6"));
        assertEquals(1.0D, BuildDpsModel.ruleMultiplier(charged, "attack", "mechanical"), 1e-9,
                "去纯倍率化后超频器改为 ground_slam 物理震地破盾,不再输出算术乘区");
        assertTrue(TemplateTestSupport.templateJsonRaw("kinetic_overdrive").contains("ground_slam"));

        // 差一件就点不着——门槛是真的门槛,不是四舍五入。
        List<ModificationTemplate> almost = List.of(overdrive,
                producer("p1"), producer("p2"), producer("p3"), producer("p4"), producer("p5"));
        assertEquals(1.0D, BuildDpsModel.ruleMultiplier(almost, "attack", "mechanical"), 1e-9,
                "差一件蓄能产出器官就不该生效");
    }

    @Test
    void evaluateAppliesRuleMultiplierToReportedStats() {
        // 报告里的乘区必须与真正乘进 DPS 的值一致,否则报告会骗人。
        ModificationTemplate flatAmp = ruleTemplate("flat_amp", """
                [{ "when": {"bus":"attack","role":"amplifier"},
                   "then": [{ "multiply_event": 2.0 }] }]
                """, List.of());

        BuildDpsModel.BuildStats plain = BuildDpsModel.evaluate(List.of(producer("p1")));
        BuildDpsModel.BuildStats amped = BuildDpsModel.evaluate(List.of(producer("p1"), flatAmp));

        assertEquals(2.0D, amped.amplifier().attackMult(), 1e-9,
                "报告的 attackMult 应包含规则贡献");
        assertTrue(amped.meleeDps() > plain.meleeDps(),
                "规则放大器必须真的抬高了近战 DPS,而不只是报告里好看");
    }

    @Test
    void defenceBusAmplifiersAreNoLongerInvisible() {
        // 这条补的是一个具体缺口:模拟器早先只结算 attack/cast 两条总线,
        // 于是**整个防御维度的��大器价值恒为 0**——像堡垒共鸣核(DEFEND 放大位)这样的终局件
        // 在报告里等于不存在,平衡评估会系统性偏向输出。
        ModificationTemplate bastion = ruleTemplate("bastion", """
                [{ "when": {"bus":"defend","role":"amplifier"},
                   "then": [{ "multiply_event": {"clamp": {
                       "value": {"div": [10, {"count":"distinct_signals"}]},
                       "min": 1, "max": 3 }} }] }]
                """, List.of());

        BuildDpsModel.BuildStats stats = BuildDpsModel.evaluate(List.of(bastion, producer("p1")));

        assertTrue(stats.defenseMult() > 1.0D,
                "专精构筑(信号种类少)应当拿到防御乘区,实际 " + stats.defenseMult());
        assertEquals(1.0D, stats.amplifier().attackMult(), 1e-9,
                "防御放大器不该漏进攻击乘区");
    }

    @Test
    void purityAmplifierRewardsFocusNotSize() {
        // 堡垒共鸣核的设计要点:分母是**信号种类**不是器官数量——罚"装得杂",不罚"装得多"。
        // 模拟器必须能分辨这两者,否则这个设计在平衡评估里看不出来。
        ModificationTemplate bastion = ruleTemplate("bastion", """
                [{ "when": {"bus":"defend","role":"amplifier"},
                   "then": [{ "multiply_event": {"clamp": {
                       "value": {"div": [10, {"count":"distinct_signals"}]},
                       "min": 1, "max": 3 }} }] }]
                """, List.of());

        // 专精:很多器官,全挂在同一条信号上。
        double focused = BuildDpsModel.evaluate(List.of(bastion,
                producer("p1"), producer("p2"), producer("p3"), producer("p4"))).defenseMult();
        // 全能:器官更少,但信号摊得很开。
        double scattered = BuildDpsModel.evaluate(List.of(bastion,
                scatterer("s1", BodySignal.BLOOD_RESERVE),
                scatterer("s2", BodySignal.REJECTION),
                scatterer("s3", BodySignal.PHASE_CHARGE),
                scatterer("s4", BodySignal.ARCANE_PRESSURE),
                scatterer("s5", BodySignal.BIOMASS))).defenseMult();

        assertTrue(focused > scattered,
                "器官更多但信号更专的构筑应当拿到更高防御乘区(专精 " + focused
                        + " vs 全能 " + scattered + ")");
    }

    @Test
    void moveBusAmplifierLiftsBurstNotSustainedDps() {
        // MOVE 乘区抬的是位移蓄能,经 stored_impact 落到爆发上——不该漏进持续 DPS。
        ModificationTemplate lattice = ruleTemplate("lattice", """
                [{ "when": {"bus":"move","role":"amplifier"},
                   "then": [{ "multiply_event": 2.0 }] }]
                """, List.of());

        BuildDpsModel.BuildStats stats = BuildDpsModel.evaluate(List.of(lattice, producer("p1")));

        assertEquals(2.0D, stats.moveMult(), 1e-9);
        assertEquals(1.0D, stats.amplifier().attackMult(), 1e-9,
                "机动放大器不该漏进攻击乘区");
    }

    // ==================== 工具 ====================

    /** 一个只输出某条冷门信号的器官:用来把 distinct_signals 撑大。 */
    private static ModificationTemplate scatterer(String id, BodySignal signal) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", id))
                .slotType(SlotType.INTERNAL)
                .bodyProfile(new ModificationBodyProfile(BodyRoute.GENERAL, BodyStage.MID,
                        BodyOrganRole.SUPPORT, Map.of(), Map.of(),
                        List.of(), List.of(signal)))
                .build();
    }

    private static ModificationTemplate ruleTemplate(String id, String rulesArray,
                                                     List<BodySignal> outputs) {
        JsonObject json = new JsonObject();
        json.add("rules", JsonParser.parseString(rulesArray));
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath("arsenalgraft", id);
        List<BodyRule> rules = RuleParser.parseRules(location, json);
        return ModificationTemplate.builder(location)
                .slotType(SlotType.INTERNAL)
                .bodyProfile(new ModificationBodyProfile(BodyRoute.MECHANICAL, BodyStage.ENDGAME,
                        BodyOrganRole.SUPPORT, Map.of(), Map.of(),
                        List.of(BodySignal.STORED_IMPACT), outputs))
                .rules(rules)
                .build();
    }

    /** 一个输出 stored_impact 的器官:用来把建模蓄能推上去。 */
    private static ModificationTemplate producer(String id) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", id))
                .slotType(SlotType.INTERNAL)
                .bodyProfile(new ModificationBodyProfile(BodyRoute.MECHANICAL, BodyStage.MID,
                        BodyOrganRole.RESERVOIR, Map.of(), Map.of(),
                        List.of(), List.of(BodySignal.STORED_IMPACT)))
                .build();
    }

    private static ModificationTemplate shippedTemplate(String name) {
        Path file = ROOT.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications/" + name + ".json");
        try {
            JsonObject json = JsonParser.parseString(
                    Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            ResourceLocation location = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
            return ModificationTemplate.builder(location)
                    .slotType(SlotType.INTERNAL)
                    .bodyProfile(ModificationBodyProfile.fromJson(json.getAsJsonObject("body")))
                    .rules(RuleParser.parseRules(location, json))
                    .build();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
