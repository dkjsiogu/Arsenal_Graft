package com.arsenalgraft.rule;

import com.arsenalgraft.body.organ.BodyTickPhase;
import com.google.gson.JsonElement;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 铁线骨架的数据锁:直接读**磁盘上发布的模板**断言——规则存在、语法合法、表达式正确。
 *
 * <p>铁线骨架是低存在感被动:每装一件 {@code kinetic} 标签器官(含自身),护甲微量提升
 * +0.5 点(约满护甲条 20 点的 2%)。tick 相位逐 tick 重挂瞬态修饰符,
 * {@code durationTicks} 省略 = 本 tick 末过期,条件随构筑自动满足——玩家什么都不用做。</p>
 *
 * <p>这里守的是真正装进 jar 的数据:谁把 {@code organs_with_tag} 写成别的算子、
 * 把倍数从 0.5 改成 5、或者给效果加上 {@code durationTicks},这里就会红。</p>
 */
class IronwireFrameTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/ironwire_frame.json");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // ==================== 结构与语法 ====================

    @Test
    void shippedTemplateParsesToExactlyOneSenseTickRule() throws IOException {
        List<BodyRule> rules = RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "ironwire_frame"), template());

        assertEquals(1, rules.size(), "铁线骨架应当正好有一条规则");
        BodyRule rule = rules.get(0);
        assertEquals(RuleTrigger.Kind.TICK, rule.trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rule.trigger().phase(),
                "被动护甲应在 SENSE 相位先于战斗结算挂上,与 blood_rage_gland 同相位");
        assertEquals(1, rule.effects().size(), "只有一个效果:瞬态护甲修饰符");
    }

    @Test
    void effectIsTransientArmorModifierWithoutDurationTicks() throws IOException {
        JsonObject attribute = template()
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonArray("then").get(0).getAsJsonObject()
                .getAsJsonObject("attribute");

        assertEquals("minecraft:armor", attribute.get("id").getAsString());
        assertEquals("add_value", attribute.get("operation").getAsString(),
                "逐件累加护甲点,不用乘区(乘区在 20 点满甲上会白白溢出)");
        assertFalse(attribute.has("durationTicks"),
                "durationTicks 省略 = 本 tick 末过期:条件一不成立,下一 tick 修饰符自动消失——没有维持状态");
        assertTrue(template().getAsJsonArray("components").isEmpty(),
                "不要用 attribute 组件做常驻堆叠,被动必须随构筑变化逐 tick 重挂");
    }

    // ==================== 表达式求值 ====================

    @Test
    void armorAmountScalesLinearlyWithKineticOrganCount() throws IOException {
        // 每件 kinetic 器官 → +0.5 护甲点(约满护甲条 20 点的 2%)。铁线骨架自带 kinetic 标签,
        // 所以装上它自己就数进 count——自指,与 kinetic_resonator 同一套路。
        RuleValue amount = parseValue(template()
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonArray("then").get(0).getAsJsonObject()
                .getAsJsonObject("attribute").get("amount"));

        assertEquals(0.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(0))));
        assertEquals(0.5D, amount.eval(new FakeRuleContext().build(buildWithKinetic(1))),
                "只有骨架自己 → +0.5");
        assertEquals(2.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(4))));
        assertEquals(4.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(8))),
                "满 kinetic 构筑(8 件)也只有 +4 点,克制,且被原版 20 点减伤上限兜底");
    }

    @Test
    void conditionIsSatisfiedByTheBuildItself() throws IOException {
        // 低存在感的核心:条件不是"维持状态",是"构筑状态"。装了 kinetic 器官就自动满足,
        // 玩家不需要按键、不需要监控资源、不需要卡节奏。
        RuleCondition condition = parseCondition(template()
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonObject("if"));

        assertFalse(condition.test(new FakeRuleContext().build(BuildIndex.EMPTY)),
                "没有 kinetic 器官时规则不激活(收益为 0)");
        assertTrue(condition.test(new FakeRuleContext().build(buildWithKinetic(1))),
                "装上铁线骨架自身即满足条件");
        assertTrue(condition.test(new FakeRuleContext().build(buildWithKinetic(6))));
    }

    // ==================== 代价与定位(数据健全性) ====================

    @Test
    void costAndSlotStayRestrained() throws IOException {
        JsonObject template = template();
        assertEquals("INTERNAL", template.get("slotType").getAsString());
        assertEquals(2, template.get("chipCost").getAsInt(),
                "早期即可入手的低存在感支持件,芯片代价与 pneumatic_lung_sac 同级");
        assertEquals(1, template.getAsJsonObject("body").getAsJsonObject("resources")
                .get("structural_load").getAsInt(),
                "铁线是物理结构,只占 1 点 structural_load,不碰神经/奥能负载");
        assertTrue(template.getAsJsonArray("tags").toString().contains("\"kinetic\""),
                "自身带 kinetic 标签:既数进自己的 count,也喂 kinetic 构筑的协同规则");
    }

    // ==================== 工具 ====================

    private static JsonObject template() throws IOException {
        return JsonParser.parseString(Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /** 只有标签、没有信号接线的构筑:铁线骨架是纯支持件,listens/outputs 均为空。 */
    private static BuildIndex buildWithKinetic(int kineticCount) {
        List<String> tags = new java.util.ArrayList<>();
        for (int i = 0; i < kineticCount; i++) {
            tags.add("kinetic");
        }
        return new BuildIndex(List.of(), tags);
    }

    private static RuleValue parseValue(JsonElement json) {
        return RuleParser.parseValue(json, new RuleParseException.Frame());
    }

    private static RuleCondition parseCondition(JsonElement json) {
        return RuleParser.parseCondition(json, new RuleParseException.Frame());
    }
}
