package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.support.TemplateTestSupport;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 单模板规则场景的**共享主场**(取代 5 个专属测试类:ember_gland / grudge_spine /
 * hunter_ear / ironwire_frame / silent_veil)。
 *
 * <p>为什么合并:这五个类测的是同一件事——"磁盘上发布的模板 JSON 里的规则,是否仍然
 * 兑现设计意图"。它们各自复制了装载模板、解析规则、bootstrap 注册表的样板,
 * 每个类还自带一份 60-130 行的私有 RuleContext。合并后:
 * 装载走 {@link TemplateTestSupport},上下文用共享的 {@link FakeRuleContext},
 * 新模板规则测试**默认加在这里**,而不是再开一个专属类(见 TestGrowthPolicyTest)。</p>
 *
 * <p>方法前缀 = 模板名,断言逐条继承自原专属类,只把"字符串 contains"式脆断言
 * 升级为对解析结果的结构断言。</p>
 */
class TemplateRuleScenarioTest {

    @BeforeAll
    static void bootstrap() {
        RuleRegistries.bootstrap();
    }

    // =====================================================================
    // ember_gland 余烬腺:attack/modifier 规则,活体热才亮,静态基线不亮
    // =====================================================================

    @Test
    void emberGlandParsesToExactlyOneModifierRule() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("ember_gland");

        assertEquals(1, rules.size(), "余烬腺应当正好一条规则");
        BodyRule rule = rules.get(0);

        // attack 总线、modifier 角色:加成走修饰通道(add_bonus),不碰乘区。
        assertEquals(RuleTrigger.Kind.BUS, rule.trigger().kind());
        assertEquals(BodyEventType.ATTACK, rule.trigger().bus());
        assertEquals(BodyEventRole.MODIFIER, rule.trigger().role());
        assertEquals(1, rule.effects().size(), "余烬腺应当只有一个效果:flat bonus");
    }

    @Test
    void emberGlandEffectIsFlatBonusInModifierChannel() {
        // 效果层是 add_bonus 2.0(实际加成走 stored-impact 换算,落点在 1-3 火焰当量)。
        JsonObject effect = TemplateTestSupport.templateJson("ember_gland")
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonArray("then").get(0).getAsJsonObject();
        assertTrue(effect.has("add_bonus"), "效果必须是 add_bonus,加成是平的");
        assertEquals(2.0D, effect.get("add_bonus").getAsDouble(), 0.0001);
    }

    @Test
    void emberGlandConditionRequiresLiveCombatHeat() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("ember_gland").get(0);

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
    void emberGlandConditionExcludesStaticInstallBaseline() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("ember_gland").get(0);

        // 装满改造的静态热基线(source body_load)不能凭空点亮余烬;语义测试已证明排除,
        // 无需再锁 JSON 字符串(字符串锁在结构断言之外是脆的)。
        assertFalse(rule.condition().test(new FakeRuleContext()
                .signal(BodySignal.HEAT, 40.0, "body_load")),
                "body_load 静态基线必须被排除");
        assertFalse(rule.condition().test(new FakeRuleContext()), "无热不命中");
    }

    @Test
    void emberGlandIsInternalSlotWithModestCost() {
        JsonObject template = TemplateTestSupport.templateJson("ember_gland");
        JsonObject body = template.getAsJsonObject("body");

        assertEquals("INTERNAL", template.get("slotType").getAsString());
        assertEquals(3, template.get("chipCost").getAsInt(), "余烬腺应是中等价位(3)");
        assertEquals(1, body.getAsJsonObject("resources").get("structural_load").getAsInt(),
                "结构负荷 1(自带余温,但被条件排除,不会自触发)");
        assertEquals(1, body.getAsJsonObject("resources").get("metabolic_load").getAsInt(),
                "代谢负荷 1");
        assertTrue(containsSignal(body.getAsJsonArray("listens"), "heat"), "监听 heat 信号");
    }

    // =====================================================================
    // grudge_spine 苦行脊:受击存怨 → 反击清怨
    // =====================================================================

    @Test
    void grudgeSpineTemplateLocksTheGrudgeLoopContract() {
        JsonObject template = TemplateTestSupport.templateJson("grudge_spine");

        assertEquals("INTERNAL", template.get("slotType").getAsString(), "槽位应为 INTERNAL");
        assertEquals(1, template.get("maxInstallCount").getAsInt());
        assertTrue(template.get("chipCost").getAsInt() >= 2, "苦行脊至少占 2 芯片");
        assertFalse(template.has("requiresAxiomCore"));

        JsonObject body = template.getAsJsonObject("body");
        assertEquals("flesh", body.get("route").getAsString());
        assertEquals("mid", body.get("stage").getAsString());
        assertEquals("reservoir", body.get("role").getAsString(), "怨恨是蓄能型资源,职责应为 reservoir");
        assertTrue(body.getAsJsonObject("resources").get("structural_load").getAsInt() >= 1,
                "怨恨是'硬扛'的代价:必须带结构负载");
        assertTrue(containsSignal(body.getAsJsonArray("listens"), "incoming_attack"),
                "身体契约应监听受击信号(incoming_attack)");
        assertTrue(containsSignal(body.getAsJsonArray("listens"), "incoming_projectile"),
                "身体契约应监听受击信号(incoming_projectile)");
        assertTrue(containsSignal(body.getAsJsonArray("outputs"), "grudge"),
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
    void grudgeSpineShippedRulesParseWithExpectedShape() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("grudge_spine");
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
    void grudgeSpineConditionsMatchTheDesignedTruthTable() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("grudge_spine");
        BodyRule defend = rules.get(0);
        BodyRule attack = rules.get(1);

        // 存怨条件:入站伤害严格大于 0。边界点全在列。
        assertFalse(defend.condition().test(grudgeCtx("defend", 0.0D, 0.0D)), "零伤害不存怨");
        assertTrue(defend.condition().test(grudgeCtx("defend", 0.01D, 0.0D)),
                "任何 >0 的入站伤害都存怨(严格大于)");
        assertTrue(defend.condition().test(grudgeCtx("defend", 6.0D, 0.0D)));

        // 反击条件:真实落地(magnitude > 0)且 有怨(grudge > 0)。
        assertFalse(attack.condition().test(grudgeCtx("attack", 0.0D, 0.0D)));
        assertFalse(attack.condition().test(grudgeCtx("attack", 0.0D, 5.0D)),
                "有怨但没命中不花怨(不白扔)");
        assertFalse(attack.condition().test(grudgeCtx("attack", 1.0D, 0.0D)),
                "命中但没怨无加成");
        assertTrue(attack.condition().test(grudgeCtx("attack", 1.0D, 5.0D)),
                "命中且有怨:全额加成");
        assertTrue(attack.condition().test(grudgeCtx("attack", 2.0D, 0.01D)),
                "怨恨 >0 即成立(严格大于)");
    }

    // =====================================================================
    // hunter_ear 猎手耳:sense 相位,预判来袭就短时爆攻速
    // =====================================================================

    @Test
    void hunterEarHasNonEmptyRules() {
        JsonArray rules = TemplateTestSupport.templateJson("hunter_ear").getAsJsonArray("rules");
        assertNotNull(rules, "猎手耳必须用 rules 表达行为,不能只是裸数值组件");
        assertTrue(rules.size() > 0, "rules 数组不能为空");
    }

    @Test
    void hunterEarRuleMountsOnSenseTickPhase() {
        JsonObject when = firstRule("hunter_ear").getAsJsonObject("when");
        assertEquals("sense", when.get("tick").getAsString(),
                "挂载点应是 tick 的 sense 相位:先于行动相位,读到威胁信号当 tick 就反应");
        assertTrue(!when.has("bus"), "不应当挂在事件总线上");
    }

    @Test
    void hunterEarConditionWatchesIncomingThreatSignals() {
        JsonObject rule = firstRule("hunter_ear");
        JsonArray any = rule.getAsJsonObject("if").getAsJsonArray("any");
        assertNotNull(any, "条件应监听来袭信号:incoming_projectile / incoming_attack 任一存在");
        assertTrue(any.size() >= 2, "来袭投射物与来袭攻击两条都应在监听之列");

        boolean sawProjectile = false;
        boolean sawAttack = false;
        for (JsonElement element : any) {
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
    void hunterEarThenCarriesTimedAttackSpeedAttributeEffect() {
        JsonArray then = firstRule("hunter_ear").getAsJsonArray("then");
        assertNotNull(then, "then 效果列表不能为空");
        assertTrue(then.size() > 0);

        boolean foundAttribute = false;
        for (JsonElement element : then) {
            JsonObject effect = element.getAsJsonObject();
            if (!effect.has("attribute")) {
                continue;
            }
            JsonObject attribute = effect.getAsJsonObject("attribute");
            assertEquals("minecraft:attack_speed", attribute.get("id").getAsString(),
                    "效果必须是攻击速度");
            foundAttribute = true;
        }
        assertTrue(foundAttribute, "then 里必须有 attribute 效果");
    }

    // =====================================================================
    // ironwire_frame 铁线骨架:kinetic 计数 → 瞬态护甲
    // =====================================================================

    @Test
    void ironwireFrameParsesToExactlyOneSenseTickRule() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("ironwire_frame");

        assertEquals(1, rules.size(), "铁线骨架应当正好有一条规则");
        BodyRule rule = rules.get(0);
        assertEquals(RuleTrigger.Kind.TICK, rule.trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rule.trigger().phase(),
                "被动护甲应在 SENSE 相位先于战斗结算挂上,与 blood_rage_gland 同相位");
        assertEquals(1, rule.effects().size(), "只有一个效果:瞬态护甲修饰符");
    }

    @Test
    void ironwireFrameEffectIsTransientArmorModifierWithoutDurationTicks() {
        JsonObject attribute = templateRuleEffect("ironwire_frame", 0, "attribute");

        assertEquals("minecraft:armor", attribute.get("id").getAsString());
        assertEquals("add_value", attribute.get("operation").getAsString(),
                "逐件累加护甲点,不用乘区(乘区在 20 点满甲上会白白溢出)");
        assertFalse(attribute.has("durationTicks"),
                "durationTicks 省略 = 本 tick 末过期:条件一不成立,下一 tick 修饰符自动消失——没有维持状态");
        assertTrue(TemplateTestSupport.templateJson("ironwire_frame")
                .getAsJsonArray("components").isEmpty(),
                "不要用 attribute 组件做常驻堆叠,被动必须随构筑变化逐 tick 重挂");
    }

    @Test
    void ironwireFrameArmorAmountScalesLinearlyWithKineticOrganCount() {
        // 每件 kinetic 器官 → +0.5 护甲点。铁线骨架自带 kinetic 标签,装上它自己就数进 count。
        RuleValue amount = RuleParser.parseValue(templateRuleEffect("ironwire_frame", 0, "attribute")
                .get("amount"), new RuleParseException.Frame());

        assertEquals(0.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(0))));
        assertEquals(0.5D, amount.eval(new FakeRuleContext().build(buildWithKinetic(1))),
                "只有骨架自己 → +0.5");
        assertEquals(2.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(4))));
        assertEquals(4.0D, amount.eval(new FakeRuleContext().build(buildWithKinetic(8))),
                "满 kinetic 构筑(8 件)也只有 +4 点,克制,且被原版 20 点减伤上限兜底");
    }

    @Test
    void ironwireFrameConditionIsSatisfiedByTheBuildItself() {
        RuleCondition condition = RuleParser.parseCondition(
                TemplateTestSupport.templateJson("ironwire_frame")
                        .getAsJsonArray("rules").get(0).getAsJsonObject()
                        .getAsJsonObject("if"),
                new RuleParseException.Frame());

        assertFalse(condition.test(new FakeRuleContext().build(BuildIndex.EMPTY)),
                "没有 kinetic 器官时规则不激活(收益为 0)");
        assertTrue(condition.test(new FakeRuleContext().build(buildWithKinetic(1))),
                "装上铁线骨架自身即满足条件");
        assertTrue(condition.test(new FakeRuleContext().build(buildWithKinetic(6))));
    }

    @Test
    void ironwireFrameCostAndSlotStayRestrained() {
        JsonObject template = TemplateTestSupport.templateJson("ironwire_frame");
        assertEquals("INTERNAL", template.get("slotType").getAsString());
        assertEquals(2, template.get("chipCost").getAsInt(),
                "早期即可入手的低存在感支持件,芯片代价与 pneumatic_lung_sac 同级");
        assertEquals(1, template.getAsJsonObject("body").getAsJsonObject("resources")
                .get("structural_load").getAsInt(),
                "铁线是物理结构,只占 1 点 structural_load,不碰神经/奥能负载");
        assertTrue(template.getAsJsonArray("tags").toString().contains("\"kinetic\""),
                "自身带 kinetic 标签:既数进自己的 count,也喂 kinetic 构筑的协同规则");
    }

    // =====================================================================
    // silent_veil 静默者:蓄能 → 护甲(sense 相位逐 tick 续期)
    // =====================================================================

    @Test
    void silentVeilHasExactlyOneSenseArmorRule() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("silent_veil");

        assertEquals(1, rules.size(), "静默者应当正好一条规则:蓄能→护甲");
        assertEquals(RuleTrigger.Kind.TICK, rules.get(0).trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rules.get(0).trigger().phase(),
                "护甲必须逐 tick 续期并随蓄能消失,所以挂 SENSE 相位");
    }

    @Test
    void silentVeilArmorRuleGatesOnPositiveStoredImpact() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("silent_veil").get(0);

        FakeRuleContext charged = new FakeRuleContext().signal(BodySignal.STORED_IMPACT, 1.0D);
        FakeRuleContext empty = new FakeRuleContext().signal(BodySignal.STORED_IMPACT, 0.0D);

        assertTrue(rule.condition().test(charged), "只要有蓄能就该挂护甲");
        assertFalse(rule.condition().test(empty), "蓄能清零(移动破静)后护甲必须消失");
    }

    @Test
    void silentVeilArmorRuleScalesHalfTheChargeWithCap() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("silent_veil").get(0);
        assertEquals(1, rule.effects().size(), "只有护甲一个效果");

        JsonObject attribute = templateRuleEffect("silent_veil", 0, "attribute");
        assertEquals("minecraft:armor", attribute.get("id").getAsString(), "效果应作用在护甲上");
        JsonObject amount = attribute.getAsJsonObject("amount");
        // 蓄能 × 0.5,封顶 8。
        assertTrue(amount.has("clamp"), "应带封顶");
        JsonObject clamp = amount.getAsJsonObject("clamp");
        assertEquals(8, clamp.get("max").getAsInt(), "护甲封顶应为 8");

        // 条件必须是全量蓄能(不能误写成 excludeSource——蓄能里没有安装负荷基线)。
        JsonObject ifJson = TemplateTestSupport.templateJson("silent_veil")
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonObject("if");
        assertTrue(ifJson.has("signal"), "条件直接读蓄能信号");
        assertFalse(ifJson.has("excludeSource"),
                "蓄能信号没有 body_load 基线,条件不应排除任何源");
    }

    // =====================================================================
    // blood_rage_gland 血怒腺:迁移等价性(原 BloodRageGlandMigrationTest)
    // 数据规则必须复现被替换掉的 Java 实现 shouldRage(hp, reserve, hit) 判定
    // =====================================================================

    /** hp 比例 / 血泵储备 / 本 tick 受击量 → 是否该暴怒。边界点全部在列。 */
    private static final double[][] BLOOD_RAGE_CASES = {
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

    @Test
    void bloodRageGlandShippedRuleReproducesTheOldJavaTruthTable() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("blood_rage_gland").get(0);

        for (double[] testCase : BLOOD_RAGE_CASES) {
            double healthRatio = testCase[0];
            double reserve = testCase[1];
            double incoming = testCase[2];
            boolean expected = testCase[3] > 0.5D;

            FakeRuleContext context = new FakeRuleContext()
                    .self(SelfStat.HEALTH_RATIO, healthRatio)
                    .signal(BodySignal.BLOOD_RESERVE, reserve)
                    .signal(BodySignal.INCOMING_ATTACK, incoming);
            assertEquals(expected, rule.condition().test(context),
                    "hp=" + healthRatio + " reserve=" + reserve + " hit=" + incoming);
        }
    }

    @Test
    void bloodRageGlandShippedRuleRunsOnSenseAndGrantsTheSameAttackBonus() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("blood_rage_gland").get(0);

        // 老实现挂在 SENSE 相位(priority 21),改造后必须仍在 SENSE——
        // 相位换了会改变它与血泵/免疫膜的读写顺序。
        assertEquals(RuleTrigger.Kind.TICK, rule.trigger().kind());
        assertEquals(BodyTickPhase.SENSE, rule.trigger().phase());
        assertEquals(1, rule.effects().size(), "老实现只有一个效果:攻击力 +2 的瞬态修饰符");

        JsonObject effect = templateRuleEffect("blood_rage_gland", 0, "attribute");
        assertEquals("minecraft:attack_damage", effect.get("id").getAsString(),
                "效果应作用在攻击力上,与老实现的 RAGE_AMOUNT 一致");
    }

    // ==================== 触发型词条(伤害链第二阶段) ====================

    @Test
    void staticCarapaceReboundsKineticDamageAtTheAttacker() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("static_carapace").get(0);

        assertEquals(RuleTrigger.DamageDirection.TAKEN, rule.trigger().damage(),
                "静电甲壳应挂在承伤侧");
        JsonObject damage = templateRuleEffect("static_carapace", 0, "damage");
        assertEquals("arsenalgraft:kinetic", damage.get("type").getAsString());
        assertEquals("attacker", damage.get("target").getAsString(), "反伤目标必须是攻击者");
        assertEquals(4.0D, damage.get("amount").getAsDouble());
    }

    @Test
    void cascadeLensAmplifiesRuleDamageByChainDepth() {
        BodyRule rule = TemplateTestSupport.parseTemplateRules("cascade_lens").get(0);

        assertTrue(rule.condition().test(new FakeRuleContext()
                .event(EventField.CHAIN_DEPTH, 1.0D)), "第 1 层规则伤害应命中链爆透镜");
        assertFalse(rule.condition().test(new FakeRuleContext()
                .event(EventField.CHAIN_DEPTH, 0.0D)), "根伤害不应被链爆透镜增幅");

        JsonObject scale = templateRuleEffect("cascade_lens", 0, "scale_damage");
        JsonArray add = scale.getAsJsonArray("add");
        assertEquals(1.0D, add.get(0).getAsDouble(), "基数是 ×1");
        assertEquals(0.5D, add.get(1).getAsJsonObject().getAsJsonArray("mul").get(1).getAsDouble(),
                "每层 +0.5 倍");
    }

    @Test
    void overchargeAccumulatorChargesThenBurstsAtThirty() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("overcharge_accumulator");
        assertEquals(2, rules.size());

        BodyRule burst = rules.get(1);
        assertFalse(burst.condition().test(new FakeRuleContext()
                .signal(BodySignal.OVERCHARGE, 29.0D)), "29 过充不应爆发");
        assertTrue(burst.condition().test(new FakeRuleContext()
                .signal(BodySignal.OVERCHARGE, 30.0D)), "30 过充应触发全量爆发");

        JsonObject template = TemplateTestSupport.templateJson("overcharge_accumulator");
        JsonArray then = template.getAsJsonArray("rules").get(1).getAsJsonObject()
                .getAsJsonArray("then");
        assertEquals("burst_signal", then.get(0).getAsJsonObject().keySet().iterator().next(),
                "爆发必须走 burst_signal 原子原语,拆成读-打-清会踩求值顺序陷阱");
    }

    @Test
    void vengefulSutureChargesOnTakenAndBurstsOnDealtAtTwenty() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("vengeful_suture");
        assertEquals(2, rules.size());
        assertEquals(RuleTrigger.DamageDirection.TAKEN, rules.get(0).trigger().damage(),
                "复仇蓄力应挂在承伤侧");
        assertEquals(RuleTrigger.DamageDirection.DEALT, rules.get(1).trigger().damage(),
                "复仇释放应挂在攻击侧");

        assertFalse(rules.get(1).condition().test(new FakeRuleContext()
                .signal(BodySignal.VENGEANCE, 19.0D)));
        assertTrue(rules.get(1).condition().test(new FakeRuleContext()
                .signal(BodySignal.VENGEANCE, 20.0D)));
    }

    @Test
    void statusAffixesUseApplyEffectOnHit() {
        JsonObject poison = templateRuleEffect("venom_drip_gland", 0, "apply_effect");
        assertEquals("minecraft:poison", poison.get("effect").getAsString());
        assertEquals("victim", poison.get("target").getAsString());
        assertEquals(60, poison.get("durationTicks").getAsInt());
        assertEquals(1, poison.get("amplifier").getAsInt());

        JsonObject slow = templateRuleEffect("cryo_halo", 0, "apply_effect");
        assertEquals("minecraft:slowness", slow.get("effect").getAsString());
        assertEquals(60, slow.get("durationTicks").getAsInt());
        assertEquals(1, slow.get("amplifier").getAsInt());
    }

    @Test
    void aoeAffixesUseDamageAreaWithTheirKillGates() {
        BodyRule bloom = TemplateTestSupport.parseTemplateRules("death_bloom_spore").get(0);
        JsonObject bloomCond = firstRule("death_bloom_spore").getAsJsonObject("if");
        assertEquals("health_ratio", bloomCond.get("victim").getAsString());
        assertEquals(0.3D, bloomCond.get("<").getAsDouble(), "死绽孢子应在目标低于 30% 时触发");
        JsonObject bloomArea = templateRuleEffect("death_bloom_spore", 0, "damage_area");
        assertEquals("victim", bloomArea.get("center").getAsString());
        assertEquals(6, bloomArea.get("max_targets").getAsInt());

        JsonObject shatter = templateRuleEffect("shatter_pulse", 0, "damage_area");
        assertEquals("arsenalgraft:kinetic", shatter.get("type").getAsString());
        JsonObject shatterCond = firstRule("shatter_pulse").getAsJsonObject("if");
        assertEquals(15.0D, shatterCond.get(">=").getAsDouble(), "碎甲脉冲门槛 = 护甲 15");

        BodyRule matrix = TemplateTestSupport.parseTemplateRules("retribution_matrix").get(0);
        assertEquals(RuleTrigger.DamageDirection.TAKEN, matrix.trigger().damage(),
                "惩戒矩阵应挂在承伤侧");
        JsonObject matrixArea = templateRuleEffect("retribution_matrix", 0, "damage_area");
        assertEquals("victim", matrixArea.get("center").getAsString(),
                "承伤侧爆发中心就是自己(victim)");
    }

    // ==================== 铁魔法增幅法术联动 ====================

    @Test
    void ironResonanceCoilGatesOnEchoingStrikesAndCharged() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("iron_resonance_coil");
        assertEquals(2, rules.size());
        assertTrue(rules.get(0).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:echoing_strikes", 1.0D)), "回声打击生效时近战 ×2");
        assertFalse(rules.get(0).condition().test(new FakeRuleContext()));

        assertTrue(rules.get(1).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:charged", 2.0D)), "充能生效时追加奥术");
        JsonArray then = firstRule("iron_resonance_coil").getAsJsonArray("then");
        assertEquals(2.0D, then.get(0).getAsJsonObject().get("scale_damage").getAsDouble());
    }

    @Test
    void hasteActuatorGatesOnHastenedBuff() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("haste_actuator");
        assertEquals(2, rules.size());
        assertTrue(rules.get(0).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:hastened", 1.0D)));
        assertFalse(rules.get(0).condition().test(new FakeRuleContext()));
        assertEquals(RuleTrigger.Kind.TICK, rules.get(0).trigger().kind(), "急速加成应逐 tick 刷新");
        assertTrue(rules.get(1).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:hastened", 1.0D)), "急速下伤害 ×1.2");
    }

    @Test
    void fortifiedAnchorGatesOnFortifyAndOakskin() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("fortified_anchor");
        assertEquals(3, rules.size());
        assertTrue(rules.get(1).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:fortify", 1.0D)), "坚毅下承伤 ×0.7");
        assertTrue(rules.get(2).condition().test(new FakeRuleContext()
                .effect("irons_spellbooks:oakskin", 1.0D)), "橡木肤下承伤 ×0.85");
        assertFalse(rules.get(1).condition().test(new FakeRuleContext()));
        JsonArray rulesJson = TemplateTestSupport.templateJson("fortified_anchor")
                .getAsJsonArray("rules");
        assertEquals(0.7D, rulesJson.get(1).getAsJsonObject().getAsJsonArray("then")
                .get(0).getAsJsonObject().get("scale_damage").getAsDouble());
        assertEquals(0.85D, rulesJson.get(2).getAsJsonObject().getAsJsonArray("then")
                .get(0).getAsJsonObject().get("scale_damage").getAsDouble());
    }

    // =====================================================================
    // 法力流量层:魔法路线的强度货币
    //
    // 这一组锁的是一个**类**的回归,而不是单个模板的数值:法力类改造历来读
    // `irons_spellbooks:max_mana`(上限,一个静态属性)却在注释里声称读"当前魔力",
    // 于是转换退化成 `属性A × 常数 → 属性B`——永不枯竭、无时序、无取舍。
    // 下面每条测试都盯着"这件改造有没有真的花掉当前法力"。
    // =====================================================================

    @Test
    void arcaneShieldSpendsManaInsteadOfFlatMitigation() {
        JsonObject rule = firstRule("arcane_shield");
        assertEquals("taken", rule.getAsJsonObject("when").get("damage").getAsString());

        // 门控读**当前**法力,不是上限:没蓝就该裸奔。
        assertEquals("mana", rule.getAsJsonObject("if").get("self").getAsString(),
                "奥术护盾必须以当前法力为门控");

        JsonObject shield = templateRuleEffect("arcane_shield", 0, "mana_shield");
        assertNotNull(shield, "奥术护盾必须走 mana_shield 原子原语");
        assertTrue(shield.has("absorb_per_mana") && shield.has("max_absorb_ratio"));
        assertEquals(0.5D, shield.get("max_absorb_ratio").getAsDouble(),
                "吸收比例上限决定强度天花板,必须显式写死");

        // 回归守卫:旧实现是 scale_damage = clamp(1 - max_mana/2000, 0.1, 1),
        // 法师 5 万蓝时恒等于 0.1 —— 一个不花任何资源的无条件 90% 减伤。
        String raw = TemplateTestSupport.templateJsonRaw("arcane_shield");
        assertFalse(raw.contains("scale_damage"),
                "奥术护盾不得退回成常数减伤:它的强度必须由实际扣掉的法力兑现");
        assertFalse(raw.contains("irons_spellbooks:max_mana"),
                "奥术护盾不得读法力上限——上限不会因为挨打而减少,读它就等于不花钱");
    }

    @Test
    void manaOverloadBurnsCurrentManaForCastMultiplier() {
        JsonObject rule = firstRule("mana_overload");
        assertEquals("cast", rule.getAsJsonObject("when").get("bus").getAsString());
        assertEquals("amplifier", rule.getAsJsonObject("when").get("role").getAsString());

        JsonObject overcast = templateRuleEffect("mana_overload", 0, "overcast");
        assertNotNull(overcast, "法力过载 = 超载施法,必须走 overcast 原子原语");

        // 烧的是当前法力的一部分。
        JsonObject manaTerm = overcast.getAsJsonObject("mana")
                .getAsJsonArray("mul").get(0).getAsJsonObject();
        assertEquals("mana", manaTerm.get("self").getAsString(), "超载烧的是当前法力");

        // payout 写成 max_mana:烧掉池子的百分之多少就加多少倍率,与绝对量级无关。
        assertEquals("max_mana", overcast.getAsJsonObject("payout").get("self").getAsString(),
                "兑现率按池子比例算,早期与终局共用同一个公式");
        assertTrue(overcast.has("reserve"), "必须留底,否则超载会把下一发施法直接饿死");
    }

    @Test
    void manaThirstBurnsManaOnDealtDamage() {
        JsonObject rule = firstRule("mana_thirst");
        assertEquals("dealt", rule.getAsJsonObject("when").get("damage").getAsString());
        assertEquals("mana_ratio", rule.getAsJsonObject("if").get("self").getAsString());

        JsonObject burn = templateRuleEffect("mana_thirst", 0, "mana_burn");
        assertNotNull(burn, "玛那饥渴必须真的烧蓝,而不是把上限换算成攻击力");
        assertEquals("mana",
                burn.getAsJsonObject("mana").getAsJsonArray("mul").get(0).getAsJsonObject()
                        .get("self").getAsString());
    }

    @Test
    void spellThiefRestoresRealManaNotTheCeiling() {
        JsonObject restore = templateRuleEffect("spell_thief", 0, "restore_mana");
        assertNotNull(restore, "法术窃贼必须回**当前**法力");
        assertEquals("max_health",
                restore.getAsJsonArray("mul").get(0).getAsJsonObject().get("victim").getAsString(),
                "抽取量按目标最大生命算:打肉盾回蓝");

        // 回归守卫:旧实现用 attribute 抬 max_mana,且修饰符 id 在解析期固定,
        // 每次触发是覆盖而非叠加——"偷取"从来没有累积过。
        assertFalse(TemplateTestSupport.templateJsonRaw("spell_thief").contains("\"attribute\""),
                "抬上限不等于给蓝:法术窃贼不得再用 attribute 修饰符实现");
    }

    @Test
    void manaConvertersVerifyBalanceBeforeSpending() {
        // 分两步写(先验额度、再扣款、再兑现)的转换件,必须把额度验在 if 里:
        // consume_mana 不足额时按剩余量部分扣除,不验就会出现"扣不够却按满额兑现"。
        for (String template : List.of("arcane_blood_pump", "arcane_blood_ward")) {
            JsonObject rule = firstRule(template);
            assertEquals("sense", rule.getAsJsonObject("when").get("tick").getAsString(), template);
            assertNotNull(rule.get("if"), template + " 必须先验法力额度再扣款");
            assertTrue(TemplateTestSupport.templateJsonRaw(template).contains("consume_mana"),
                    template + " 必须真的扣当前法力");
        }
    }

    // ==================== 共享工具 ====================

    /** 取某个模板第一条规则的 then[effectIndex] 效果对象。 */
    private static JsonObject templateRuleEffect(String template, int effectIndex, String effectKey) {
        return TemplateTestSupport.templateJson(template)
                .getAsJsonArray("rules").get(0).getAsJsonObject()
                .getAsJsonArray("then").get(effectIndex).getAsJsonObject()
                .getAsJsonObject(effectKey);
    }

    private static JsonObject firstRule(String template) {
        return TemplateTestSupport.templateJson(template)
                .getAsJsonArray("rules").get(0).getAsJsonObject();
    }

    private static boolean containsSignal(JsonArray array, String expected) {
        for (JsonElement element : array) {
            if (element.isJsonPrimitive() && expected.equals(element.getAsString())) {
                return true;
            }
        }
        return false;
    }

    /** 苦行脊真值表上下文:总线 + 入站伤害(magnitude) + 怨恨(grudge)。 */
    private static FakeRuleContext grudgeCtx(String bus, double magnitude, double grudge) {
        return new FakeRuleContext()
                .eventBus(bus)
                .event(com.arsenalgraft.rule.EventField.MAGNITUDE, magnitude)
                .signal(BodySignal.GRUDGE, grudge);
    }

    /** 只有标签、没有信号接线的构筑:铁线骨架是纯支持件,listens/outputs 均为空。 */
    private static BuildIndex buildWithKinetic(int kineticCount) {
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < kineticCount; i++) {
            tags.add("kinetic");
        }
        return new BuildIndex(List.of(), tags);
    }

    // ==================== 攻击词条(victim 表达式 / 匠魂系) ====================

    @Test
    void executionerContractGatesOnVictimHealthRatioAndDealsMaxHealthPercent() {
        JsonObject rule = firstRule("executioner_contract");
        JsonObject condition = rule.getAsJsonObject("if");
        assertEquals("health_ratio", condition.get("victim").getAsString(), "门槛应读承伤者生命比例");
        assertEquals(0.25D, condition.get("<").getAsDouble(), "低于 25% 才是死线");

        JsonObject damage = templateRuleEffect("executioner_contract", 0, "damage");
        assertEquals("arsenalgraft:pierce", damage.get("type").getAsString());
        JsonObject amount = damage.getAsJsonObject("amount");
        JsonObject victimMax = amount.getAsJsonArray("mul").get(0).getAsJsonObject();
        assertEquals("max_health", victimMax.get("victim").getAsString(), "处刑伤害 = 最大生命 × 30%");
    }

    @Test
    void percentReaperDealsPercentOfVictimCurrentHealth() {
        JsonObject damage = templateRuleEffect("percent_reaper", 0, "damage");
        assertEquals("arsenalgraft:pierce", damage.get("type").getAsString());
        JsonObject clamp = damage.getAsJsonObject("amount").getAsJsonObject("clamp");
        JsonObject value = clamp.getAsJsonObject("value");
        JsonObject victimHealth = value.getAsJsonArray("mul").get(0).getAsJsonObject();
        assertEquals("health", victimHealth.get("victim").getAsString(), "百分比收割读承伤者当前生命");
        assertEquals(2.0D, clamp.get("min").getAsDouble());
        assertEquals(12.0D, clamp.get("max").getAsDouble());
    }

    @Test
    void necroticFeederHealsAttackerByDamageShare() {
        JsonObject heal = templateRuleEffect("necrotic_feeder", 0, "heal");
        JsonObject clamp = heal.getAsJsonObject("clamp");
        JsonObject value = clamp.getAsJsonObject("value");
        JsonArray mul = value.getAsJsonArray("mul");
        assertEquals("damage", mul.get(0).getAsJsonObject().get("event").getAsString(),
                "吸血量 = 本次伤害 × 15%");
        assertEquals(1.0D, clamp.get("min").getAsDouble());
        assertEquals(8.0D, clamp.get("max").getAsDouble());
    }

    @Test
    void marginaliaCoreOnlyActsWhileRejectionIsPresent() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("marginalia_core");

        assertEquals(1, rules.size(), "共笔批注核应当正好一条规则");
        assertEquals(2, rules.get(0).effects().size(), "缓解排异＋输出抑制，两个效果");
        assertTrue(rules.get(0).condition().test(new FakeRuleContext()
                .signal(BodySignal.REJECTION, 4.5, "clinical_surgery")), "术后排异应触发");
        assertFalse(rules.get(0).condition().test(new FakeRuleContext()), "无排异时不动作");
    }

    @Test
    void antigravityPendulumOnlyCushionsFallDamage() {
        List<BodyRule> rules = TemplateTestSupport.parseTemplateRules("antigravity_pendulum");

        assertEquals(1, rules.size(), "失重悬摆应当正好一条规则");
        assertEquals(3, rules.get(0).effects().size(), "减坠伤＋输出稳定＋失重回弹，三个效果");
        assertTrue(rules.get(0).condition().test(new FakeRuleContext()
                .damageType("#minecraft:is_fall")), "坠落伤害应触发悬摆回弹");
        assertFalse(rules.get(0).condition().test(new FakeRuleContext()
                .damageType("#minecraft:is_projectile")), "非坠落伤害不应触发");
    }
}
