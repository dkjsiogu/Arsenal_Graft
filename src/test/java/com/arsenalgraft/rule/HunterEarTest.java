package com.arsenalgraft.rule;

import com.arsenalgraft.body.organ.BodyTickPhase;
import com.google.gson.JsonArray;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 猎手耳的模板形状锁:{@code hunter_ear.json} 里那条规则,必须满足"预判到来袭就短时爆攻速"
 * 的全部契约——挂在 sense 相位、条件盯住来袭信号、效果是 40 tick 的攻速瞬态加成。
 *
 * <p>测试直接读**磁盘上发布的模板**,而不是在测试里另抄一份 JSON——谁改坏了挂载点、
 * 把条件换成别的信号、或者删掉 attribute 效果,这里就会红。</p>
 */
class HunterEarTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/hunter_ear.json");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void shippedTemplateHasNonEmptyRules() throws IOException {
        JsonObject template = readTemplate();
        JsonArray rules = template.getAsJsonArray("rules");
        assertNotNull(rules, "猎手耳必须用 rules 表达行为,不能只是裸数值组件");
        assertTrue(rules.size() > 0, "rules 数组不能为空");
    }

    @Test
    void ruleMountsOnSenseTickPhase() throws IOException {
        JsonObject rule = firstRule();
        JsonObject when = rule.getAsJsonObject("when");
        assertEquals("sense", when.get("tick").getAsString(),
                "挂载点应是 tick 的 sense 相位:先于行动相位,读到威胁信号当 tick 就反应");
        assertTrue(!when.has("bus"), "不应当挂在事件总线上");
    }

    @Test
    void conditionWatchesIncomingThreatSignals() throws IOException {
        JsonObject rule = firstRule();
        JsonObject ifJson = rule.getAsJsonObject("if");
        JsonArray any = ifJson.getAsJsonArray("any");
        assertNotNull(any, "条件应监听来袭信号:incoming_projectile / incoming_attack 任一存在");
        assertTrue(any.size() >= 2, "来袭投射物与来袭攻击两条都应在监听之列");

        boolean sawProjectile = false;
        boolean sawAttack = false;
        for (var element : any) {
            JsonObject condition = element.getAsJsonObject();
            String signal = condition.get("signal").getAsString();
            assertTrue(condition.has(">"), "信号存在应以 '>': 0 表达,而不是裸信号对象");
            if ("incoming_projectile".equals(signal)) {
                sawProjectile = true;
            }
            if ("incoming_attack".equals(signal)) {
                sawAttack = true;
            }
        }
        assertTrue(sawProjectile, "条件应包含 incoming_projectile");
        assertTrue(sawAttack, "条件应包含 incoming_attack");
    }

    @Test
    void thenCarriesTimedAttackSpeedAttributeEffect() throws IOException {
        JsonObject rule = firstRule();
        JsonArray then = rule.getAsJsonArray("then");
        assertNotNull(then, "then 效果列表不能为空");
        assertTrue(then.size() > 0);

        boolean foundAttribute = false;
        for (var element : then) {
            JsonObject effect = element.getAsJsonObject();
            if (!effect.has("attribute")) {
                continue;
            }
            foundAttribute = true;
            JsonObject attribute = effect.getAsJsonObject("attribute");
            assertEquals("minecraft:attack_speed", attribute.get("id").getAsString(),
                    "爆发应作用在攻速上");
            assertEquals(0.15D, attribute.get("amount").getAsDouble(),
                    "攻速加成应落在 10-20% 量级(这里是 +15%)");
            assertEquals("add_multiplied_total", attribute.get("operation").getAsString(),
                    "按总攻速的百分比加成");
            assertEquals(40, attribute.get("durationTicks").getAsInt(),
                    "短时爆发:40 tick(2 秒)后消失");
        }
        assertTrue(foundAttribute, "then 里应有 attribute 效果");
    }

    @Test
    void shippedRuleParsesAgainstTheRegistry() throws IOException {
        // 语法合法性锁:未知信号/未知效果/形状不对会在解析期抛错,这里直接红。
        List<BodyRule> rules = RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "hunter_ear"), readTemplate());
        assertEquals(1, rules.size(), "猎手耳应当正好一条规则");
        BodyRule rule = rules.get(0);

        assertEquals(RuleTrigger.Kind.TICK, rule.trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rule.trigger().phase());
        assertEquals(1, rule.effects().size(), "只有一个效果:攻速瞬态加成");
    }

    private static JsonObject firstRule() throws IOException {
        JsonObject template = readTemplate();
        return template.getAsJsonArray("rules").get(0).getAsJsonObject();
    }

    private static JsonObject readTemplate() throws IOException {
        return JsonParser.parseString(
                Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
    }
}
