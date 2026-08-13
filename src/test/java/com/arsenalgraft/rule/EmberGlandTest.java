package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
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
 * 余烬腺模板的规则锁:直接读**磁盘上发布的** {@code ember_gland.json},断言
 * 条件 → 行为 → 代价的契约没有在编辑中漂移。
 *
 * <p>守的是真正装进 jar 的数据,不是测试里另抄的一份 JSON——谁改掉了
 * {@code excludeSource: body_load}(那会把静态安装基线算成"有热")、把角色从
 * modifier 换成 amplifier、或把 flat {@code add_bonus} 改成按 heat 缩放的乘区,
 * 这里就会红。</p>
 */
class EmberGlandTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/ember_gland.json");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // ============ 规则形状:一条 attack/modifier 规则 ============

    @Test
    void shippedTemplateParsesToExactlyOneModifierRule() throws IOException {
        List<BodyRule> rules = rulesFromShippedTemplate();

        assertEquals(1, rules.size(), "余烬腺应当正好一条规则");
        BodyRule rule = rules.get(0);

        // attack 总线、modifier 角色:加成走修饰通道(add_bonus),不碰乘区。
        assertEquals(RuleTrigger.Kind.BUS, rule.trigger().kind());
        assertEquals(BodyEventType.ATTACK, rule.trigger().bus());
        assertEquals(BodyEventRole.MODIFIER, rule.trigger().role());
    }

    @Test
    void effectIsAFlatBonusInTheModifierChannel() throws IOException {
        BodyRule rule = rulesFromShippedTemplate().get(0);
        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);

        // 效果层是一个 add_bonus(可求值的效果,不打 MC)——加成是平的,
        // 不按 heat 高低缩放,守住"有 heat 就有小加成"的平淡感。
        assertEquals(1, rule.effects().size(), "余烬腺应当只有一个效果:flat bonus");
        assertTrue(json.contains("\"add_bonus\": 2.0"),
                "效果必须是 add_bonus 2.0(实际加成走 stored-impact 换算,落点在 1-3 火焰当量)");
    }

    // ============ 条件真值表:活体热才亮,静态基线不亮 ============

    @Test
    void conditionRequiresLiveCombatHeat() throws IOException {
        BodyRule rule = rulesFromShippedTemplate().get(0);

        // 战斗产热(机械臂连击/动能过载写的,源不是 body_load)→ 命中。
        assertTrue(rule.condition().test(new FakeRuleContext()
                .signal(BodySignal.HEAT, 1.5, "combat_intelligence")),
                "战斗产热应点亮余烬");
        // 动能过载的 +4 热同样命中(放大器代价)。
        assertTrue(rule.condition().test(new FakeRuleContext()
                .signal(BodySignal.HEAT, 4.0, "kinetic_overdrive")),
                "动能过载的产热应点亮余烬");
    }

    @Test
    void conditionExcludesTheStaticInstallBaseline() throws IOException {
        BodyRule rule = rulesFromShippedTemplate().get(0);
        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);

        // 装满改造的静态热基线(source body_load)不能凭空点亮余烬。
        assertFalse(rule.condition().test(new FakeRuleContext()
                .signal(BodySignal.HEAT, 40.0, "body_load")),
                "body_load 静态基线必须被排除");
        assertTrue(json.contains("\"excludeSource\": \"body_load\""),
                "模板必须显式排除 body_load,否则装满改造就凭空满足条件");

        // 没有热 → 不命中(条件不是恒真)。
        assertFalse(rule.condition().test(new FakeRuleContext()),
                "无热不命中");
    }

    // ============ 代价与槽位 ============

    @Test
    void templateIsAnInternalSlotWithModestCost() throws IOException {
        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);

        assertTrue(json.contains("\"slotType\": \"INTERNAL\""), "余烬腺应是 INTERNAL 槽");
        assertTrue(json.contains("\"chipCost\": 3"), "余烬腺应是中等价位(3)");
        // 代价:结构负荷(自身带一点静态余温,但被条件排除,不会自触发)+ 代谢负荷。
        assertTrue(json.contains("\"structural_load\": 1"), "结构负荷 1(自带余温)");
        assertTrue(json.contains("\"metabolic_load\": 1"), "代谢负荷 1");
        // 信号契约:听 heat,不输出。
        assertTrue(json.contains("\"heat\""), "监听 heat 信号");
    }

    /** 读磁盘模板并解析出全部规则;模板坏了这里直接抛。 */
    private static List<BodyRule> rulesFromShippedTemplate() throws IOException {
        JsonObject template = JsonParser.parseString(
                Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
        return RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "ember_gland"), template);
    }
}
