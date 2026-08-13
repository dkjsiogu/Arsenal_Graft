package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 苦行脊(grudge_spine)的契约锁:受击 → 存怨 → 反击清怨。
 *
 * <p>两条数据规则:① DEFEND 总线把入站伤害(magnitude)全额累加进 {@code grudge};
 * ② ATTACK 总线在真实落地(至少命中一下)时把怨恨全额加成(乘 {@code amp_multiplier} 放大器乘区)后清空。</p>
 *
 * <p><b>自武装测试</b>:{@code grudge} 是待注册的新信号——主代理尚未把它加进 {@link BodySignal} 之前,
 * 规则引擎的 {@code parseSignal} 会对未知信号抛异常,所以这里分两层:</p>
 * <ul>
 *   <li>结构测试(永远跑):直接读磁盘模板,断言槽位/代价/身体契约/两条规则的 when-if-then 形状与
 *       表达式语义(比较符、阈值、信号名、效果类型),设计意图在任何时候都被锁死;</li>
 *   <li>语义测试(信号注册后自动武装):{@code grudge} 可解析时,用真实 {@link RuleParser} 解析并
 *       按 BloodRageGlandMigrationTest 风格跑条件真值表——一旦主代理注册信号,这些测试自动升级为
 *       全量验证,不需要再改这个文件。</li>
 * </ul>
 */
class GrudgeSpineTest {

    private static final Path TEMPLATE = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath()
            .resolve("src/main/resources/data/arsenalgraft/arsenal_modifications/grudge_spine.json");

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    @Test
    void shippedTemplateLocksTheGrudgeLoopContract() throws IOException {
        JsonObject template = templateJson();

        // 槽位/代价:INTERNAL + 至少 2 芯片 + 结构负载(装它 = 选择挨打流)。
        assertEquals("INTERNAL", template.get("slotType").getAsString(), "槽位应为 INTERNAL");
        assertEquals(1, template.get("maxInstallCount").getAsInt());
        assertTrue(template.get("chipCost").getAsInt() >= 2, "苦行脊至少占 2 芯片");
        assertFalse(template.get("requiresAxiomCore").getAsBoolean());

        JsonObject body = template.getAsJsonObject("body");
        assertEquals("flesh", body.get("route").getAsString());
        assertEquals("mid", body.get("stage").getAsString());
        assertEquals("reservoir", body.get("role").getAsString(), "怨恨是蓄能型资源,职责应为 reservoir");
        assertTrue(body.getAsJsonObject("resources").get("structural_load").getAsInt() >= 1,
                "怨恨是'硬扛'的代价:必须带结构负载");
        assertTrue(contains(body.getAsJsonArray("listens"), "incoming_attack"),
                "身体契约应监听受击信号(incoming_attack)");
        assertTrue(contains(body.getAsJsonArray("listens"), "incoming_projectile"),
                "身体契约应监听受击信号(incoming_projectile)");
        assertTrue(contains(body.getAsJsonArray("outputs"), "grudge"),
                "身体契约应输出新信号 grudge(与模板正文自洽)");

        JsonArray rules = template.getAsJsonArray("rules");
        assertEquals(2, rules.size(), "苦行脊应恰好两条规则:受击存怨 + 反击清怨");

        // —— 规则 0:DEFEND / reactor,受击存怨 ——
        JsonObject defend = rules.get(0).getAsJsonObject();
        JsonObject defendWhen = defend.getAsJsonObject("when");
        assertEquals("defend", defendWhen.get("bus").getAsString());
        assertEquals("reactor", defendWhen.get("role").getAsString());
        JsonObject defendIf = defend.getAsJsonObject("if");
        assertEquals("magnitude", defendIf.get("event").getAsString(), "存怨读入站伤害量");
        assertEquals(0, defendIf.get(">").getAsInt(), "严格大于 0:零伤害事件不存怨");
        JsonObject store = defend.getAsJsonArray("then").get(0).getAsJsonObject()
                .getAsJsonObject("add_signal");
        assertEquals("grudge", store.get("signal").getAsString());
        assertEquals("grudge_spine", store.get("source").getAsString());
        assertEquals("magnitude", store.getAsJsonObject("amount").get("event").getAsString(),
                "存怨量 = 入站伤害(magnitude),读的是全额而非扣掉招架后的净伤——招架蓄怨成立");

        // —— 规则 1:ATTACK / modifier,有怨反击 ——
        JsonObject attack = rules.get(1).getAsJsonObject();
        JsonObject attackWhen = attack.getAsJsonObject("when");
        assertEquals("attack", attackWhen.get("bus").getAsString());
        assertEquals("modifier", attackWhen.get("role").getAsString(),
                "modifier 阶段花加成,与基础量吃同一个乘区");
        JsonArray attackIf = attack.getAsJsonObject("if").getAsJsonArray("all");
        assertEquals(2, attackIf.size(), "反击条件两条:真实落地 + 有怨");
        assertTrue(attackIf.toString().contains("\"grudge\""), "反击条件引用 grudge");

        JsonArray attackThen = attack.getAsJsonArray("then");
        JsonObject bonus = attackThen.get(0).getAsJsonObject().getAsJsonObject("add_bonus");
        JsonArray mul = bonus.getAsJsonArray("mul");
        assertEquals("grudge", mul.get(0).getAsJsonObject().get("signal").getAsString(),
                "加成 = 怨恨量");
        assertTrue(mul.get(1).getAsJsonObject().has("amp_multiplier"),
                "怨恨量可被放大器乘区放大(组合:放大器)");
        JsonObject consume = attackThen.get(1).getAsJsonObject().getAsJsonObject("consume_signal");
        assertEquals("grudge", consume.get("signal").getAsString(), "反击后清空怨恨");
        assertEquals("grudge", consume.getAsJsonObject("amount").get("signal").getAsString(),
                "清空量 = 全部怨恨");
    }

    @Test
    void shippedRulesParseOnceGrudgeSignalIsRegistered() throws IOException {
        assumeTrue(grudgeSignalRegistered(),
                "grudge 尚未注册进 BodySignal(主代理待办):语义验证跳过,结构契约由结构测试锁定");

        List<BodyRule> rules = parseShippedRules();
        assertEquals(2, rules.size(), "解析出的规则数应等于模板 rules 数组长度");

        BodyRule defend = rules.get(0);
        assertEquals(RuleTrigger.Kind.BUS, defend.trigger().kind());
        assertEquals(BodyEventType.DEFEND, defend.trigger().bus());
        assertEquals(BodyEventRole.REACTOR, defend.trigger().role());
        assertEquals(1, defend.effects().size(), "受击规则只有一个效果:add_signal 存怨");

        BodyRule attack = rules.get(1);
        assertEquals(RuleTrigger.Kind.BUS, attack.trigger().kind());
        assertEquals(BodyEventType.ATTACK, attack.trigger().bus());
        assertEquals(BodyEventRole.MODIFIER, attack.trigger().role());
        assertEquals(2, attack.effects().size(), "反击规则两个效果:add_bonus 加成 + consume_signal 清空");
    }

    @Test
    void conditionsMatchTheDesignedTruthTableOnceGrudgeSignalIsRegistered() throws IOException {
        assumeTrue(grudgeSignalRegistered(),
                "grudge 尚未注册进 BodySignal(主代理待办):真值表验证跳过");

        List<BodyRule> rules = parseShippedRules();
        BodyRule defend = rules.get(0);
        BodyRule attack = rules.get(1);

        // 存怨条件:入站伤害严格大于 0。边界点全在列。
        assertFalse(defend.condition().test(new RuleFakeContext("defend", 0.0D, 0.0D)),
                "零伤害不存怨");
        assertTrue(defend.condition().test(new RuleFakeContext("defend", 0.01D, 0.0D)),
                "任何 >0 的入站伤害都存怨(严格大于)");
        assertTrue(defend.condition().test(new RuleFakeContext("defend", 6.0D, 0.0D)));

        // 反击条件:真实落地(magnitude > 0)且 有怨(grudge > 0)。
        assertFalse(attack.condition().test(new RuleFakeContext("attack", 0.0D, 0.0D)));
        assertFalse(attack.condition().test(new RuleFakeContext("attack", 0.0D, 5.0D)),
                "有怨但没命中不花怨(不白扔)");
        assertFalse(attack.condition().test(new RuleFakeContext("attack", 1.0D, 0.0D)),
                "命中但没怨无加成");
        assertTrue(attack.condition().test(new RuleFakeContext("attack", 1.0D, 5.0D)),
                "命中且有怨:全额加成");
        assertTrue(attack.condition().test(new RuleFakeContext("attack", 2.0D, 0.01D)),
                "怨恨 >0 即成立(严格大于)");
    }

    // ==================== 工具 ====================

    private static List<BodyRule> parseShippedRules() throws IOException {
        return RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "grudge_spine"), templateJson());
    }

    private static JsonObject templateJson() throws IOException {
        return JsonParser.parseString(Files.readString(TEMPLATE, StandardCharsets.UTF_8))
                .getAsJsonObject();
    }

    private static boolean contains(JsonArray array, String expected) {
        for (var element : array) {
            if (element.isJsonPrimitive() && expected.equals(element.getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean grudgeSignalRegistered() {
        try {
            BodySignal.fromId("grudge");
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** 只提供这两条规则会读的量(总线 / 入站伤害 / 怨恨),其余走 RuleContext 的"读不到就是 0"口径。 */
    private record RuleFakeContext(String bus, double magnitude, double grudge)
            implements RuleContext {

        @Override
        public double signal(BodySignal signal) {
            // 不引用 BodySignal.GRUDGE 常量:该常量在 grudge 注册前不存在,本类必须能在任何状态下编译。
            return signal.id().equals("grudge") ? grudge : 0.0D;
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
        public double self(SelfStat stat) {
            return 0.0D;
        }

        @Override
        public double attribute(String attributeId) {
            return 0.0D;
        }

        @Override
        public BuildIndex build() {
            return BuildIndex.EMPTY;
        }

        @Override
        public boolean hasEvent() {
            return true;
        }

        @Override
        public double event(EventField field) {
            return switch (field) {
                case MAGNITUDE -> magnitude;
                case BONUS -> 0.0D;
                case MULTIPLIER -> 1.0D;
                case TOTAL -> magnitude;
                case DAMAGE -> magnitude;
            };
        }

        @Override
        public String eventRoute() {
            return "flesh";
        }

        @Override
        public String eventBus() {
            return bus;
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
