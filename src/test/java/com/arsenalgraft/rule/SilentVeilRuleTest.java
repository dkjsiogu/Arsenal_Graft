package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.organ.BodyTickPhase;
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
 * 静默者模板({@code silent_veil.json})的读盘规则锁:直接解析**磁盘上发布的**数据,
 * 断言蓄能→护甲这条兑现规则的结构与判定,与 {@code BloodRageGlandMigrationTest} 同款做法。
 *
 * <p>守的是真正进 jar 的数据:阈值写错、条件写成 {@code >=}、护甲作用到别的属性,
 * 这里就会红。蓄能半边(静止判定)在 {@code SilentVeilBehaviorTest} 里锁纯函数。</p>
 */
class SilentVeilRuleTest {

    private static final Path TEMPLATE = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath()
            .resolve("src/main/resources/data/arsenalgraft/arsenal_modifications/silent_veil.json");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void shippedTemplateHasExactlyOneSenseArmorRule() throws IOException {
        List<BodyRule> rules = rulesFromShippedTemplate();

        assertEquals(1, rules.size(), "静默者应当正好一条规则:蓄能→护甲");
        assertEquals(RuleTrigger.Kind.TICK, rules.get(0).trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rules.get(0).trigger().phase(),
                "护甲必须逐 tick 续期并随蓄能消失,所以挂 SENSE 相位");
    }

    @Test
    void armorRuleGatesOnPositiveStoredImpact() throws IOException {
        BodyRule rule = rulesFromShippedTemplate().get(0);

        FakeRuleContext charged = new FakeRuleContext().signal(BodySignal.STORED_IMPACT, 1.0D);
        FakeRuleContext empty = new FakeRuleContext().signal(BodySignal.STORED_IMPACT, 0.0D);

        assertTrue(rule.condition().test(charged), "只要有蓄能就该挂护甲");
        assertFalse(rule.condition().test(empty), "蓄能清零(移动破静)后护甲必须消失");
    }

    @Test
    void armorRuleScalesHalfTheChargeWithCap() throws IOException {
        BodyRule rule = rulesFromShippedTemplate().get(0);
        assertEquals(1, rule.effects().size(), "只有护甲一个效果");

        // 阈值断言走 JSON 结构(与 BloodRageGlandMigrationTest 的字符串锁一致):
        // 每点蓄能 0.5 护甲,封顶 8,不排除任何源(蓄能没有 body_load 静态基线)。
        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);
        assertTrue(json.contains("minecraft:armor"), "效果应作用在护甲上");
        assertTrue(json.contains("0.5"), "蓄能→护甲换算应为 0.5/点");
        assertTrue(json.contains("clamp"), "应带封顶");
        assertTrue(json.contains("\"max\": 8"), "护甲封顶应为 8");

        // 条件必须是全量蓄能(不能误写成 excludeSource——蓄能里没有安装负荷基线)。
        String conditionJson = json.substring(json.indexOf("\"if\""));
        assertFalse(conditionJson.contains("excludeSource"),
                "蓄能信号没有 body_load 基线,条件不应排除任何源");
    }

    private static List<BodyRule> rulesFromShippedTemplate() throws IOException {
        JsonObject template = JsonParser.parseString(
                Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
        return RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "silent_veil"), template);
    }
}
