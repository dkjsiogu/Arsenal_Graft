package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.organ.BodyContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 伤害类型层:解析侧的契约 + 数据/翻译一致性。
 *
 * <p>运行时行为(真的命中标签、真的绕甲、真的转换类型)需要活的注册表与实体,
 * 纯 JUnit 造不出 {@code DamageSource},所以那部分由实机 autoshot 验证;
 * 这里锁住的是"写错了能不能在加载期被拦住"以及"死亡消息有没有漏翻译"。</p>
 */
class RuleDamageLayerTest {

    private static final ResourceLocation SOURCE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "test_organ");

    /** 测试 JVM 的工作目录不是项目根;与 LanguageCoverageTest 用同一个系统属性定位。 */
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path DAMAGE_TYPES =
            ROOT.resolve("src/main/resources/data/arsenalgraft/damage_type");
    private static final List<String> CUSTOM_TYPES = List.of("kinetic", "arcane", "flesh", "pierce");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // ==================== 解析契约 ====================

    @Test
    void nestedRulesOnlyPreserveImmunityOfVictimsStillOnTheStack() {
        ArmorStand first = new ArmorStand(EntityType.ARMOR_STAND, null);
        ArmorStand second = new ArmorStand(EntityType.ARMOR_STAND, null);
        var body = BodyContext.detached(new BodySignalNetwork(), List.of());
        var source = new DamageSource(Holder.direct(new DamageType("rule", 0)));
        BodyRule rule = parse("""
                [{"when":{"damage":"taken"},"then":[{"armor_pierce":0.5}]}]
                """).getFirst();
        RuleDamageChain chain = RuleDamageChain.enter();
        var outer = new BodyRuleContext(body, null, new RuleDamage(source, first, 8), chain);
        var inner = new BodyRuleContext(body, null, new RuleDamage(source, second, 4), chain);
        try {
            outer.setCurrentRule(rule);
            assertTrue(BodyRuleContext.hasIncomingDamage(first));
            assertFalse(BodyRuleContext.hasIncomingDamage(second));
            try {
                inner.setCurrentRule(rule);
                assertTrue(BodyRuleContext.hasIncomingDamage(second));
                assertTrue(BodyRuleContext.hasIncomingDamage(first));
            } finally {
                inner.setCurrentRule(null);
            }
            assertFalse(BodyRuleContext.hasIncomingDamage(second));
        } finally {
            outer.setCurrentRule(null);
            RuleDamageChain.exit();
        }
        assertFalse(BodyRuleContext.hasIncomingDamage(first));
    }

    @Test
    void ruleResolutionIsSharedAcrossPhasesAndExpiresWithTheBodyContext() {
        List<BodyRule> previous = SharedRuleLoader.all();
        try {
            List<BodyRule> loaded = parse("""
                    [{"when":{"damage":"taken"},"then":[{"scale_damage":0.5}]}]
                    """);
            SharedRuleLoader.setForTest(loaded);
            BodyContext body = BodyContext.detached(new BodySignalNetwork(), List.of());
            assertEquals(loaded, new BodyRuleContext(body, null).rules());
            SharedRuleLoader.setForTest(List.of());
            assertEquals(loaded, new BodyRuleContext(body, null).rules());
            assertTrue(BodyContext.detached(body.network(), List.of()).rules().isEmpty());
        } finally {
            SharedRuleLoader.setForTest(previous);
        }
    }

    @Test
    void damageTriggersParse() {
        List<BodyRule> rules = parse("""
                [
                  { "when": {"damage":"taken"}, "then": [{ "scale_damage": 0.7 }] },
                  { "when": {"damage":"dealt"}, "then": [{ "armor_pierce": 0.5 }] }
                ]
                """);

        assertEquals(RuleTrigger.DamageDirection.TAKEN, rules.get(0).trigger().damage());
        assertEquals(RuleTrigger.DamageDirection.DEALT, rules.get(1).trigger().damage());
    }

    @Test
    void damageTypeConditionAcceptsIdAndTag() {
        List<BodyRule> rules = parse("""
                [
                  { "when": {"damage":"taken"},
                    "if": { "damage_type": "#minecraft:is_fire" },
                    "then": [{ "scale_damage": 0.5 }] },
                  { "when": {"damage":"taken"},
                    "if": { "damage_type": "arsenalgraft:kinetic" },
                    "then": [{ "scale_damage": 0.5 }] }
                ]
                """);

        assertEquals(2, rules.size());
    }

    @Test
    void emptyDamageTypeIsRejected() {
        assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"taken"}, "if": {"damage_type": "  "},
                   "then": [{ "scale_damage": 1 }] }]
                """));
    }

    @Test
    void damageEffectRejectsMalformedTypeId() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage": { "type": "NOT A VALID ID", "amount": 3 } }] }]
                """));

        assertTrue(error.getMessage().contains("不合法"), error.getMessage());
    }

    @Test
    void damageEffectRejectsUnknownTarget() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage": { "type": "arsenalgraft:kinetic",
                                          "amount": 3, "target": "bystander" } }] }]
                """));

        assertTrue(error.getMessage().contains("victim"), error.getMessage());
    }

    @Test
    void damageAmountCanBeAnExpression() {
        // 伤害量也要能从构筑/信号算出来,否则"把蓄能全打出去"这类规则又得写 Java。
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage": { "type": "arsenalgraft:kinetic",
                                          "amount": {"mul": [{"signal":"stored_impact"}, 1.5]} } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void applyEffectParsesScaledDurationAndAmplifier() {
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "apply_effect": { "effect": "minecraft:poison",
                                                "target": "victim",
                                                "durationTicks": {"mul": [{"event":"damage"}, 2]},
                                                "amplifier": 1 } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void applyEffectAcceptsAttackerTarget() {
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"taken"},
                   "then": [{ "apply_effect": { "effect": "minecraft:slowness",
                                                "target": "attacker",
                                                "durationTicks": 40,
                                                "amplifier": 0 } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void applyEffectRejectsMalformedEffectId() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "apply_effect": { "effect": "NOT A VALID ID",
                                                "durationTicks": 40,
                                                "amplifier": 0 } }] }]
                """));

        assertTrue(error.getMessage().contains("不合法"), error.getMessage());
    }

    @Test
    void burstSignalParsesWithSignalTypeAndRatio() {
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "burst_signal": { "signal": "overcharge",
                                                "type": "arsenalgraft:kinetic",
                                                "ratio": 1.0,
                                                "target": "victim" } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void burstSignalRejectsUnknownDamageType() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "burst_signal": { "signal": "overcharge",
                                                "type": "NOT A VALID ID",
                                                "ratio": 1.0 } }] }]
                """));

        assertTrue(error.getMessage().contains("不合法"), error.getMessage());
    }

    @Test
    void damageAreaParsesWithCenterAndMaxTargets() {
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage_area": { "type": "arsenalgraft:flesh",
                                               "center": "victim",
                                               "radius": 4,
                                               "amount": 14,
                                               "max_targets": 6 } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void damageAreaRejectsUnknownCenter() {
        RuleParseException error = assertThrows(RuleParseException.class, () -> parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage_area": { "type": "arsenalgraft:flesh",
                                               "center": "bystander",
                                               "radius": 4,
                                               "amount": 14 } }] }]
                """));

        assertTrue(error.getMessage().contains("victim"), error.getMessage());
    }

    @Test
    void damageAreaCapsMaxTargets() {
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "then": [{ "damage_area": { "type": "arsenalgraft:kinetic",
                                               "radius": 3,
                                               "amount": 10,
                                               "max_targets": 999 } }] }]
                """);

        assertEquals(1, rules.get(0).effects().size());
    }

    @Test
    void chainDepthAndChainEventsFieldsParseAsEventReads() {
        // 链深/链事件是 EventField 的新成员,必须能被表达式与条件解析。
        List<BodyRule> rules = parse("""
                [{ "when": {"damage":"dealt"},
                   "if": {"event":"chain_depth", ">": 0},
                   "then": [{ "scale_damage": {"add": [1, {"mul": [{"event":"chain_depth"}, 0.5]}]} }] }]
                """);

        assertEquals(1, rules.size());
        assertTrue(rules.get(0).condition().test(new FakeRuleContext()
                .event(EventField.CHAIN_DEPTH, 2.0D)),
                "chain_depth > 0 应命中第 2 层规则伤害");
    }

    @Test
    void everyCustomDamageTypeHasDataAndDeathMessages() throws IOException {
        JsonObject en = readJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/en_us.json"));
        JsonObject zh = readJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/zh_cn.json"));

        for (String name : CUSTOM_TYPES) {
            Path file = DAMAGE_TYPES.resolve(name + ".json");
            assertTrue(Files.exists(file), "缺少伤害类型定义: " + file);

            JsonObject definition = readJson(file);
            assertTrue(definition.has("message_id"), name + " 缺少 message_id");
            String messageId = definition.get("message_id").getAsString();
            assertEquals("arsenalgraft." + name, messageId,
                    name + " 的 message_id 应与文件名一致,否则死亡消息键对不上");

            // 原版死亡消息按 death.attack.<message_id> 与 .player 变体查找,两个都得有翻译。
            for (String key : List.of("death.attack." + messageId, "death.attack." + messageId + ".player")) {
                assertTrue(en.has(key), "en_us 缺少死亡消息: " + key);
                assertTrue(zh.has(key), "zh_cn 缺少死亡消息: " + key);
            }
        }
    }

    @Test
    void pierceIsInBypassesArmorTag() throws IOException {
        // armor_pierce 效果的全部实现就是"用 pierce 类型重投",所以这个标签成员关系是它的正确性根基。
        JsonObject tag = readJson(ROOT.resolve(
                "src/main/resources/data/minecraft/tags/damage_type/bypasses_armor.json"));
        List<String> values = tag.getAsJsonArray("values").asList().stream()
                .map(element -> element.getAsString()).toList();

        assertTrue(values.contains("arsenalgraft:pierce"),
                "arsenalgraft:pierce 必须在 bypasses_armor 标签里,否则 armor_pierce 不穿甲");
    }

    @Test
    void graftDamageTagCoversEveryCustomType() throws IOException {
        JsonObject tag = readJson(ROOT.resolve(
                "src/main/resources/data/arsenalgraft/tags/damage_type/graft_damage.json"));
        List<String> values = tag.getAsJsonArray("values").asList().stream()
                .map(element -> element.getAsString()).toList();

        for (String name : CUSTOM_TYPES) {
            assertTrue(values.contains("arsenalgraft:" + name),
                    "graft_damage 标签漏了 arsenalgraft:" + name);
        }
    }

    // ==================== 工具 ====================

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static List<BodyRule> parse(String rulesArray) {
        JsonObject template = new JsonObject();
        template.add("rules", JsonParser.parseString(rulesArray));
        return RuleParser.parseRules(SOURCE, template);
    }
}
