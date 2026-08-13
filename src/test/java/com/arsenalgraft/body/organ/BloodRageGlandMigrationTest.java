package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleParser;
import com.arsenalgraft.rule.RuleRegistries;
import com.arsenalgraft.rule.RuleTrigger;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 血怒腺迁移的等价性锁:{@code blood_rage_gland.json} 里那条数据规则,必须与被它替换掉的
 * {@code BloodRageGlandBehavior.shouldRage(hp, reserve, hit)} 判定完全一致。
 *
 * <p>测试直接读**磁盘上发布的模板**求值,而不是测试里另抄一份 JSON——这样它守的是真正装进
 * jar 的数据:谁改坏了阈值、把 {@code <} 写成 {@code <=}、或者删了某个条件,这里就会红。</p>
 *
 * <p>迁移前后的真值表在下方 {@link #CASES} 里逐条列出,含全部边界点。</p>
 */
class BloodRageGlandMigrationTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/blood_rage_gland.json");

    /** hp 比例 / 血泵储备 / 本 tick 受击量 → 是否该暴怒。边界点全部在列。 */
    private static final double[][] CASES = {
            // 三条都满足:低血 + 无储备 + 受击。
            {0.20D, 0.0D, 4.0D, 1.0D},
            {0.29D, 0.99D, 0.1D, 1.0D},
            // 血量边界:0.3 不算低血(严格小于)。
            {0.30D, 0.0D, 4.0D, 0.0D},
            {0.31D, 0.0D, 4.0D, 0.0D},
            // 储备边界:1.0 算"血泵攒下了储备",不该再走血怒这条应急路径。
            {0.20D, 1.0D, 4.0D, 0.0D},
            {0.20D, 5.0D, 4.0D, 0.0D},
            // 受击边界:没挨打不触发(严格大于 0)。
            {0.20D, 0.0D, 0.0D, 0.0D},
            // 满血挨打不触发。
            {0.95D, 0.0D, 9.0D, 0.0D},
    };

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void shippedRuleReproducesTheOldJavaTruthTable() throws IOException {
        BodyRule rule = ruleFromShippedTemplate();

        for (double[] testCase : CASES) {
            double healthRatio = testCase[0];
            double reserve = testCase[1];
            double incoming = testCase[2];
            boolean expected = testCase[3] > 0.5D;

            RuleFakeContext context = new RuleFakeContext(healthRatio, reserve, incoming);
            assertEquals(expected, rule.condition().test(context),
                    "hp=" + healthRatio + " reserve=" + reserve + " hit=" + incoming);
        }
    }

    @Test
    void shippedRuleRunsOnSenseAndGrantsTheSameAttackBonus() throws IOException {
        BodyRule rule = ruleFromShippedTemplate();

        // 老实现挂在 SENSE 相位(priority 21),改造后必须仍在 SENSE——
        // 相位换了会改变它与血泵/免疫膜的读写顺序。
        assertEquals(RuleTrigger.Kind.TICK, rule.trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rule.trigger().phase());
        assertEquals(1, rule.effects().size(), "老实现只有一个效果:攻击力 +2 的瞬态修饰符");

        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);
        assertTrue(json.contains("minecraft:attack_damage"), "效果应作用在攻击力上");
        assertTrue(json.contains("2.0"), "加成量应为 +2.0,与老实现的 RAGE_AMOUNT 一致");
    }

    private static BodyRule ruleFromShippedTemplate() throws IOException {
        JsonObject template = JsonParser.parseString(
                Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
        List<BodyRule> rules = RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "blood_rage_gland"), template);
        assertEquals(1, rules.size(), "血怒腺应当正好有一条规则");
        return rules.get(0);
    }

    /** 只提供这条规则会读的三个量,其余走 RuleContext 的"读不到就是 0"口径。 */
    private record RuleFakeContext(double healthRatio, double reserve, double incoming)
            implements com.arsenalgraft.rule.RuleContext {

        @Override
        public double signal(BodySignal signal) {
            return switch (signal) {
                case BLOOD_RESERVE -> reserve;
                case INCOMING_ATTACK -> incoming;
                default -> 0.0D;
            };
        }

        @Override
        public double signalFromSource(BodySignal signal, String source) {
            return 0.0D;
        }

        @Override
        public double signalExcludingSource(BodySignal signal, String excludedSource) {
            return signal(signal);
        }

        @Override
        public int signalSources(BodySignal signal) {
            return signal(signal) > 0.0D ? 1 : 0;
        }

        @Override
        public double self(com.arsenalgraft.rule.SelfStat stat) {
            return stat == com.arsenalgraft.rule.SelfStat.HEALTH_RATIO ? healthRatio : 0.0D;
        }

        @Override
        public double attribute(String attributeId) {
            return 0.0D;
        }

        @Override
        public com.arsenalgraft.rule.BuildIndex build() {
            return com.arsenalgraft.rule.BuildIndex.EMPTY;
        }

        @Override
        public boolean hasEvent() {
            return false;
        }

        @Override
        public double event(com.arsenalgraft.rule.EventField field) {
            return 0.0D;
        }

        @Override
        public String eventRoute() {
            return "";
        }

        @Override
        public String eventBus() {
            return "";
        }

        @Override
        public boolean eventFlag(String flag) {
            return false;
        }

        @Override
        public boolean damageTypeMatches(String typeOrTag) {
            return false;
        }
    }
}
