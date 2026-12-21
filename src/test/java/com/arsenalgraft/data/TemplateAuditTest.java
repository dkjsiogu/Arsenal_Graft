package com.arsenalgraft.data;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.client.gui.SignalIcons;
import com.arsenalgraft.support.TemplateTestSupport;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模板与发布数据卫生审计——数据卫生测试的**单一主场**。
 *
 * <p>取代四个各自从磁盘遍历全部模板的专属类:ContractIntegrityTest / StructureHealthTest /
 * BodyContractCoverageTest / OrganContractUniquenessTest,并吸收
 * SurvivalProgressionDataTest 的模板材料门槛断言。装载统一走
 * {@link TemplateTestSupport#loadAllTemplates()},禁止再出现第二个遍历全部模板的
 * {@code @BeforeAll}(见 TestGrowthPolicyTest)。</p>
 *
 * <p>合并时删除:</p>
 * <ul>
 *   <li>两个量化审美断言(组合链≥50 / 构筑数≥10000)——它们是"内容越多越好"的产品口味,
 *       不是行为契约,删模板时会误红,加模板时永不变红;</li>
 *   <li>BodyContractCoverageTest 的两个生产者覆盖断言——其 PRODUCED_SIGNALS 账本已覆盖
 *       全部信号枚举、ALLOWLIST 恒空,实际保护退化为"输出信号必须是已知信号",
 *       而这已由 {@link #everyDeclaredSignalIsARealSignal} 与
 *       {@link TemplateTestSupport#loadAllTemplates()} 装载时
 *       {@code BodySignal.fromId} 抛异常双重覆盖。</li>
 * </ul>
 */
class TemplateAuditTest {

    // =====================================================================
    // 契约完整性(原 ContractIntegrityTest):可发现 / 可理解 / 有反馈 / 不悬空
    // =====================================================================

    /**
     * 合并自原 everyTemplateHasDisplayName / everyTemplateHasCostOrRequirement。
     * 方法数预算已满(TestGrowthPolicyTest.TEST_METHOD_BUDGET),两条同形断言共享一个名额,
     * 腾出的名额给组件类型契约闸门 {@link #everyDeclaredComponentTypeIsRegisteredAndDocumented}。
     */
    @Test
    void everyTemplateIsNamedAndPriced() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            assertFalse(t.getDisplayName().getString().isBlank(), t.getId() + " 必须有中文名");
            assertTrue(t.getChipCost() > 0 || !t.getRequirements().isEmpty(),
                    t.getId() + " 必须有 chipCost 或材料门槛(否则无法定价)");
        }
    }

    @Test
    void everyDeclaredSignalHasTranslation() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            ModificationBodyProfile p = t.getBodyProfile();
            for (BodySignal s : p.listens()) {
                assertNotNull(s.translationKey(), t.getId() + " 声明的 listens 信号缺翻译: " + s.id());
            }
            for (BodySignal s : p.outputs()) {
                assertNotNull(s.translationKey(), t.getId() + " 声明的 outputs 信号缺翻译: " + s.id());
            }
        }
    }

    @Test
    void everyDeclaredSignalIsARealSignal() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            ModificationBodyProfile p = t.getBodyProfile();
            for (BodySignal s : p.listens()) {
                assertEquals(s, BodySignal.fromId(s.id()), t.getId() + " listens " + s.id() + " 不在枚举");
            }
            for (BodySignal s : p.outputs()) {
                assertEquals(s, BodySignal.fromId(s.id()), t.getId() + " outputs " + s.id() + " 不在枚举");
            }
        }
    }

    @Test
    void everyTemplateHasInputOrOutput() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            ModificationBodyProfile p = t.getBodyProfile();
            assertTrue(!p.listens().isEmpty() || !p.outputs().isEmpty() || !p.governors().isEmpty(),
                    t.getId() + " body 契约全空(既不感知也不执行也不抑制)");
        }
    }

    @Test
    void sensorTemplatesOutputCombatSignal() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            if (t.getBodyProfile().role() != BodyOrganRole.SENSOR) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            assertTrue(p.outputs().contains(BodySignal.TARGET_LOCK)
                            || p.outputs().contains(BodySignal.THREAT_SCORE)
                            || p.outputs().contains(BodySignal.VIBRATION_MAP),
                    t.getId() + " Sensor 必须输出 target_lock/threat/vibration(否则装了无法索敌)");
        }
    }

    @Test
    void governorTemplatesRelieveTheirPressure() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            if (t.getBodyProfile().role() != BodyOrganRole.GOVERNOR) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            assertFalse(p.governors().isEmpty(), t.getId() + " Governor 必须声明 governors(削减压力)");
            assertTrue(!p.outputs().isEmpty(), t.getId() + " Governor 必须输出抑制信号(散热/压制/稳定)");
        }
    }

    @Test
    void highCostTemplatesArePowerful() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            if (t.getChipCost() < 3) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            int signalCount = p.listens().size() + p.outputs().size();
            assertTrue(signalCount >= 2 || !p.resources().isEmpty(),
                    t.getId() + " 高价(≥3)模板信号或资源过少,不值其价");
        }
    }

    // =====================================================================
    // 结构健康度(原 StructureHealthTest,量化审美断言已删):闭环与反雷同
    // =====================================================================

    @Test
    void loopHasAllRoles() {
        assertTrue(countRole(BodyOrganRole.SENSOR) >= 1, "无感知器官(战斗闭环起点缺失)");
        assertTrue(countRole(BodyOrganRole.ACTUATOR) >= 1, "无执行器官(战斗闭环终点缺失)");
        assertTrue(countRole(BodyOrganRole.RESERVOIR) >= 1, "无储库器官(蓄能环节缺失)");
        assertTrue(countRole(BodyOrganRole.GOVERNOR) >= 1, "无抑制器官(代价管理缺失)");
    }

    @Test
    void eachRouteHasPlayableContent() {
        Map<String, int[]> routes = new HashMap<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            String route = t.getBodyProfile().route().id();
            routes.computeIfAbsent(route, k -> new int[2]);
            BodyOrganRole role = t.getBodyProfile().role();
            if (role == BodyOrganRole.SENSOR) {
                routes.get(route)[0]++;
            } else if (role == BodyOrganRole.ACTUATOR || role == BodyOrganRole.CONVERTER) {
                routes.get(route)[1]++;
            }
        }
        for (Map.Entry<String, int[]> e : routes.entrySet()) {
            assertTrue(e.getValue()[0] + e.getValue()[1] > 0,
                    "路线 " + e.getKey() + " 既无感知也无执行(无法参与玩法)");
        }
    }

    @Test
    void noPerceptualOatmeal() {
        Map<String, List<ModificationTemplate>> bySignature = new HashMap<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            ModificationBodyProfile p = t.getBodyProfile();
            if (p.listens().isEmpty() && p.outputs().isEmpty() && t.getRules().isEmpty()) {
                continue;
            }
            String sig = p.listens().stream().map(BodySignal::id).sorted().toList()
                    + "->" + p.outputs().stream().map(BodySignal::id).sorted().toList()
                    + "|" + t.getComponents().keySet().stream().sorted().toList();
            // 规则驱动模板(词条系)的机制差异在 rules 里,body 骨架天然同形;
            // 把规则程序本身并入签名,才不会被"都听 attack_request"误判成换皮。
            sig += "|behavior:" + behaviorFingerprint(t);
            bySignature.computeIfAbsent(sig, k -> new ArrayList<>()).add(t);
        }
        List<String> duplicates = new ArrayList<>();
        for (Map.Entry<String, List<ModificationTemplate>> e : bySignature.entrySet()) {
            if (e.getValue().size() > 1) {
                duplicates.add(e.getValue().stream().map(t -> t.getId().getPath()).toList()
                        + " 共享信号流 " + e.getKey());
            }
        }
        assertTrue(duplicates.isEmpty(),
                "感知雷同模板组(信号流签名相同 = 换皮不换机制):\n" + String.join("\n", duplicates));
    }

    @Test
    void feedbackDensityMeetsThreshold() {
        int withFeedback = 0;
        List<ModificationTemplate> templates = TemplateTestSupport.loadAllTemplates();
        for (ModificationTemplate t : templates) {
            ModificationBodyProfile p = t.getBodyProfile();
            boolean bodyFeedback = p.outputs().stream().anyMatch(SignalIcons::isCombatFeedback);
            // 词条系的战斗反馈走规则效果(damage/heal/scale_damage…),不走身体输出信号。
            boolean ruleFeedback = ruleEffectKeys(t.getId().getPath()).stream()
                    .anyMatch(RULE_COMBAT_FEEDBACK::contains);
            if (bodyFeedback || ruleFeedback) {
                withFeedback++;
            }
        }
        assertTrue(withFeedback >= templates.size() / 2,
                "带战斗反馈的模板过少: " + withFeedback + "/" + templates.size() + " < 半");
    }

    // =====================================================================
    // 契约签名唯一(原 OrganContractUniquenessTest):防消费者跨激活
    // =====================================================================

    @Test
    void eachTemplateBodySignatureIsUnique() {
        Map<Signature, List<String>> bySignature = new HashMap<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            ModificationBodyProfile p = t.getBodyProfile();
            if (p == ModificationBodyProfile.EMPTY) {
                continue;
            }
            // 规则驱动模板的"行为契约"还包括规则程序本身:词条系 body 骨架同形,
            // 只按 body 门槛签名判重会把 13 件机制各异的词条误判为跨激活撞车。
            String rules = behaviorFingerprint(t);
            bySignature.computeIfAbsent(new Signature(p, rules), k -> new ArrayList<>())
                    .add(t.getId().getPath());
        }
        List<String> collisions = new ArrayList<>();
        for (Map.Entry<Signature, List<String>> entry : bySignature.entrySet()) {
            if (entry.getValue().size() > 1) {
                collisions.add(entry.getValue() + " 共享签名 " + entry.getKey());
            }
        }
        assertTrue(collisions.isEmpty(),
                "以下模板 body 契约签名重复——消费者行为(肺囊/骨离合/回响膜/磁石脐/恐惧回声/翼膜)"
                        + "按完整签名门槛唯一匹配,撞车会导致跨激活:\n" + String.join("\n", collisions));
    }

    /** 只保留门槛相关的签名维度;规则模板额外带规则程序指纹。 */
    private record Signature(com.arsenalgraft.body.BodyRoute route, com.arsenalgraft.body.BodyStage stage,
                             BodyOrganRole role, List<BodySignal> listens, List<BodySignal> outputs,
                             String rulesFingerprint) {
        Signature(ModificationBodyProfile profile, String rulesFingerprint) {
            this(profile.route(), profile.stage(), profile.role(),
                    profile.listens(), profile.outputs(), rulesFingerprint);
        }
    }

    private static String behaviorFingerprint(ModificationTemplate template) {
        String fingerprint = template.getRules().isEmpty() ? "" : rulesFingerprint(template.getId().getPath());
        // 原生术式按 kind 分派真实实体行为；数值不同不能作为机制差异。
        if (template.getComponents().get(com.arsenalgraft.component.impl.ArcaneArtComponent.TYPE)
                instanceof com.arsenalgraft.component.impl.ArcaneArtComponent art) {
            fingerprint += "|arcane_art:" + art.kind();
        }
        return fingerprint;
    }

    /** 规则程序指纹:取模板 JSON 从 {@code rules} 字段起的原文(含空白差异,够判重且稳定)。 */
    private static String rulesFingerprint(String templateName) {
        String raw = TemplateTestSupport.templateJsonRaw(templateName);
        int rulesAt = raw.indexOf("\"rules\"");
        return rulesAt >= 0 ? raw.substring(rulesAt) : "";
    }

    /** 算作"战斗反馈"的规则效果键:对伤害/生命/事件强度产生可感知改变的效果。 */
    private static final java.util.Set<String> RULE_COMBAT_FEEDBACK = java.util.Set.of(
            "damage", "heal", "scale_damage", "set_damage",
            "armor_pierce", "convert_damage", "add_bonus", "multiply_event",
            "apply_effect", "burst_signal", "damage_area",
            "blade_wave", "ground_slam", "steam_blast", "chain_arc",
            "pulse_ring", "deflect_field", "bleed_stack", "guillotine_execute",
            "siphon_buff", "grant_absorption", "spend_health");

    /** 某个模板全部规则效果键的并集。 */
    private static java.util.Set<String> ruleEffectKeys(String templateName) {
        java.util.Set<String> keys = new TreeSet<>();
        JsonObject template = TemplateTestSupport.templateJson(templateName);
        if (!template.has("rules")) {
            return keys;
        }
        for (JsonElement ruleElement : template.getAsJsonArray("rules")) {
            JsonArray then = ruleElement.getAsJsonObject().getAsJsonArray("then");
            for (JsonElement effectElement : then) {
                keys.addAll(effectElement.getAsJsonObject().keySet());
            }
        }
        return keys;
    }

    // =====================================================================
    // 材料门槛(原 SurvivalProgressionDataTest 的模板遍历部分)
    // =====================================================================

    @Test
    void modificationTemplatesDeclareSpecificMaterialRequirements() {
        for (String file : templateFileNames()) {
            JsonObject template = TemplateTestSupport.templateJson(file);
            assertTrue(template.has("requirements"), file + " lacks template requirements");
            JsonArray requirements = template.getAsJsonArray("requirements");
            assertFalse(requirements.isEmpty(), file + " requirements must not be empty");
            for (int i = 0; i < requirements.size(); i++) {
                JsonObject requirement = requirements.get(i).getAsJsonObject();
                assertTrue(requirement.get("count").getAsLong() > 0,
                        file + " has non-positive requirement count");
                String item = requirement.get("item").getAsString();
                assertTrue(item.startsWith("minecraft:"),
                        file + " must use real survival items, got " + item);
                assertFalse("arsenalgraft:graft".equals(item),
                        file + " must keep graft chip cost in chipCost");
            }
        }

        assertTrue(requirementItems("reinforced_arm").contains("minecraft:iron_ingot"));
        assertTrue(requirementItems("shield_arm").contains("minecraft:iron_ingot"));
        assertTrue(requirementItems("void_aspect").contains("minecraft:ender_pearl"));
        assertTrue(requirementItems("bone_stethoscope_array").contains("minecraft:leather"));
        assertTrue(requirementItems("variable_neural_stack").contains("minecraft:shulker_shell"));
        assertTrue(requirementItems("inertial_flywheel_spine").contains("minecraft:netherite_scrap"));
        assertTrue(requirementItems("copper_lamp_memory_lung").contains("minecraft:amethyst_shard"));
        assertTrue(requirementItems("neural_signal_relay").contains("minecraft:redstone"));
        assertTrue(requirementItems("heterograft_six_arms").contains("minecraft:netherite_scrap"));
        assertTrue(requirementItems("arcane_warframe").contains("minecraft:dragon_breath"));
    }

    // =====================================================================
    // 组件类型契约闸门(2026-09 审查整改)
    // =====================================================================

    /**
     * 组件类型两个方向都不许静默失效:模板声明了就必须已注册,已注册了就必须写进契约文档。
     *
     * <p>历史缺口:模板里 {@code type} 打错时 {@code ComponentFactory.createFromJson} 只 warn 并返回 null,
     * 组件静默消失;新增组件类型时 {@code COMPONENTS.md} 的清单靠人记得改,漂移无人发现
     * (attribute / effect 两类曾长期缺席)。</p>
     */
    @Test
    void everyDeclaredComponentTypeIsRegisteredAndDocumented() {
        TreeSet<String> declared = new TreeSet<>();
        for (String file : templateFileNames()) {
            JsonObject template = TemplateTestSupport.templateJson(file);
            if (!template.has("components")) {
                continue;
            }
            for (JsonElement element : template.getAsJsonArray("components")) {
                String type = element.getAsJsonObject().get("type").getAsString();
                declared.add(type);
                assertTrue(com.arsenalgraft.component.ComponentFactory.isRegistered(type),
                        "模板 " + file + " 声明了未注册的组件类型 " + type + "(装载时会被静默跳过)");
            }
        }
        assertFalse(declared.isEmpty(), "没有任何模板声明组件,本闸门失去意义");

        String contract;
        try {
            contract = java.nio.file.Files.readString(
                    TemplateTestSupport.projectRoot().resolve("COMPONENTS.md"),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException("读不到组件契约文档 COMPONENTS.md", e);
        }
        // 只认 "## Modification Components" 章节里的顶层条目("- `type`"),不能全篇 contains:
        // 正文别处也会出现 `attribute` / `effect`,那会让闸门恒绿。
        int sectionStart = contract.indexOf("## Modification Components");
        assertTrue(sectionStart >= 0, "COMPONENTS.md 缺少 ## Modification Components 章节,本闸门失去锚点");
        int sectionEnd = contract.indexOf("\n## ", sectionStart + 1);
        String section = sectionEnd > sectionStart
                ? contract.substring(sectionStart, sectionEnd) : contract.substring(sectionStart);
        // 以模板实际发布的类型为准,不遍历 ComponentFactory.getRegisteredTypes():测试会往静态
        // 注册表里塞临时类型(InstalledModificationSerializationTest 的 test_throwing_deserialize),
        // 那类名字不应该被要求写进契约文档。
        for (String type : declared) {
            assertTrue(section.contains("\n- `" + type + "`"),
                    "组件类型 " + type + " 已随模板发布但未写进 COMPONENTS.md 的 Modification Components 清单");
        }
    }

    // ==================== 工具 ====================

    private int countRole(BodyOrganRole role) {
        int count = 0;
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            if (t.getBodyProfile().role() == role) {
                count++;
            }
        }
        return count;
    }

    private static List<String> templateFileNames() {
        List<String> names = new ArrayList<>();
        try (var stream = java.nio.file.Files.list(TemplateTestSupport.templatesDir())) {
            for (var file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                names.add(file.getFileName().toString().replace(".json", ""));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return names;
    }

    private static java.util.Set<String> requirementItems(String template) {
        JsonArray requirements = TemplateTestSupport.templateJson(template)
                .getAsJsonArray("requirements");
        java.util.Set<String> items = new TreeSet<>();
        for (JsonElement element : requirements) {
            items.add(element.getAsJsonObject().get("item").getAsString());
        }
        return items;
    }

    // =====================================================================
    // 契约不悬空的两条新闸门(2026-08-21)
    //
    // 原有断言查的是"契约非空"与"声明的信号真实存在",查不出下面两种悬空:
    //   ① 装饰契约:listens 有值,但既不 outputs、又没有 rules、也没有行为组件
    //      —— 工坊卡片的"条件"行是假的,玩家读到的机制不存在;
    //   ② 信号自环:一个信号只有产它的那一个模板在消费
    //      —— 违反 body-philosophy.md 铁律 8(新信号须能被 ≥2 个器官消费),
    //         adding-body-organs.md §0.4 管这个叫"死胡同"。
    // 两条都只读磁盘上发布的数据,不在测试里另抄一份账本。
    // =====================================================================

    @Test
    void declaredListensMustBeHonouredSomewhere() {
        String mainSource = mainSourceBlob();
        // 登记制而不是启发式:早期版本用"模板 id 是否出现在主源码里"当逃生门,结果
        // static_carapace 因为出现在 MonsterRuleBuilds 的精英构筑清单里而被误判为已兑现——
        // id 出现在一份 loadout 名单里,完全不能证明它的 listens 被谁读了。
        // 现在只认这张表,且每条都必须指出兑现它的类;类名写错或被删就红。
        for (Map.Entry<String, String> entry : JAVA_HONOURED_LISTENS.entrySet()) {
            assertTrue(mainSource.contains("class " + entry.getValue()),
                    "登记的兑现类不存在: " + entry.getValue()
                            + "(模板 " + entry.getKey() + ")——类被删或改名时请同步这张表。");
            assertTrue(templateFileNames().contains(entry.getKey()),
                    "登记的模板不存在: " + entry.getKey() + "——模板被删时请同步这张表。");
        }
        List<String> decorative = new ArrayList<>();
        for (String name : templateFileNames()) {
            JsonObject json = TemplateTestSupport.templateJson(name);
            JsonObject body = json.getAsJsonObject("body");
            if (body == null || !body.has("listens") || body.getAsJsonArray("listens").isEmpty()) {
                continue;
            }
            boolean outputs = body.has("outputs") && !body.getAsJsonArray("outputs").isEmpty();
            boolean governs = body.has("governors") && !body.getAsJsonObject("governors").isEmpty();
            boolean rules = json.has("rules") && !json.getAsJsonArray("rules").isEmpty();
            boolean behaviourComponent = false;
            if (json.has("components")) {
                for (JsonElement element : json.getAsJsonArray("components")) {
                    String type = element.getAsJsonObject().get("type").getAsString();
                    // attribute 是纯数值组件,不构成"兑现 listens 的行为"。
                    if (!"attribute".equals(type)) {
                        behaviourComponent = true;
                    }
                }
            }
            if (!outputs && !governs && !rules && !behaviourComponent
                    && !JAVA_HONOURED_LISTENS.containsKey(name)) {
                decorative.add(name);
            }
        }
        assertTrue(decorative.isEmpty(),
                "这些模板声明了 listens 却无人兑现(工坊卡片的条件行是假的): " + decorative + "\n"
                        + "三选一:补 rules 让 listens 真的被读;删掉 listens;"
                        + "或者行为确实是 Java 原语——登记到 JAVA_HONOURED_LISTENS"
                        + "并写出兑现它的类名(登记动作本身就是一次人工审查)。");
    }

    /**
     * 由 Java 行为兑现 {@code listens} 的模板:模板 id → 兑现它的类。
     *
     * <p>这批模板的 body 契约只有 listens(无 outputs / 无 governors / 无 rules /
     * 无行为组件),行为写在 Java 里:前五个按模板 id 门控,
     * {@code impact_overdrive_core} 按契约门控(匹配 listens 里的
     * STORED_IMPACT + ATTACK_REQUEST,不写 id)。两种都不该被判成装饰契约。</p>
     *
     * <p>长期方向见 {@code BehaviorMigrationDebtTest}:这些行为迁进规则语言后,
     * 对应条目应当从这张表里删掉。</p>
     */
    private static final Map<String, String> JAVA_HONOURED_LISTENS = Map.of(
            "arcane_echo_membrane", "ArcaneEchoMembraneBehavior",
            "assimilated_myelin", "AssimilatedMyelinBehavior",
            "lodestone_navel", "LodestoneNavelBehavior",
            "pneumatic_lung_sac", "PneumaticLungSacBehavior",
            "wing_membrane_scapula", "WingMembraneScapulaBehavior"
    );

    @Test
    void producedSignalsMustHaveASecondConsumer() {
        Map<String, java.util.Set<String>> producers = new HashMap<>();
        Map<String, java.util.Set<String>> consumers = new HashMap<>();
        for (String name : templateFileNames()) {
            JsonObject json = TemplateTestSupport.templateJson(name);
            JsonObject body = json.getAsJsonObject("body");
            if (body != null) {
                for (JsonElement element : optionalArray(body, "outputs")) {
                    producers.computeIfAbsent(element.getAsString(), key -> new TreeSet<>()).add(name);
                }
                for (JsonElement element : optionalArray(body, "listens")) {
                    consumers.computeIfAbsent(element.getAsString(), key -> new TreeSet<>()).add(name);
                }
            }
            for (String signal : signalsReadByRules(json)) {
                consumers.computeIfAbsent(signal, key -> new TreeSet<>()).add(name);
            }
            for (String signal : signalsWrittenByRules(json)) {
                producers.computeIfAbsent(signal, key -> new TreeSet<>()).add(name);
            }
        }
        java.util.Set<String> javaConsumed = javaConsumedSignals();
        java.util.Set<String> orphans = new TreeSet<>();
        List<String> detail = new ArrayList<>();
        for (Map.Entry<String, java.util.Set<String>> entry : producers.entrySet()) {
            String signal = entry.getKey();
            if (javaConsumed.contains(signal)) {
                continue;
            }
            java.util.Set<String> signalConsumers = consumers.getOrDefault(signal, java.util.Set.of());
            // 自环 = 唯一的消费者就是产它的那个模板;零消费者同样算。
            boolean selfLoopOnly = signalConsumers.size() < 2
                    && entry.getValue().containsAll(signalConsumers);
            if (selfLoopOnly) {
                orphans.add(signal);
                detail.add(signal + "(产: " + entry.getValue() + " / 消费者: " + signalConsumers + ")");
            }
        }
        java.util.Set<String> unexpected = new TreeSet<>(orphans);
        unexpected.removeAll(KNOWN_SELF_LOOP_SIGNALS);
        assertTrue(unexpected.isEmpty(),
                "这些信号是自环(只有产它的模板在消费),违反涌现红线: " + detail + "\n"
                        + "给它找第二个消费者(最好挂在另一条挂载点上),"
                        + "或删掉信号降级成模板内部状态。"
                        + "确认暂时留债时加进 KNOWN_SELF_LOOP_SIGNALS 并写理由。");
        java.util.Set<String> fixed = new TreeSet<>(KNOWN_SELF_LOOP_SIGNALS);
        fixed.removeAll(orphans);
        assertTrue(fixed.isEmpty(),
                "这些信号已经不是自环了,请从 KNOWN_SELF_LOOP_SIGNALS 删掉(债只能减不能挂): " + fixed);
    }

    /**
     * 已知自环信号的**只减不增**债务清单。
     *
     * <p>它们都由 MINE 总线或环境感知类 Java 器官写入,但至今没有第二个读它的器官——
     * 违反 body-philosophy.md 铁律 8(新信号须能被 ≥2 个器官消费)与
     * adding-body-organs.md §0.4「产出没有第二个消费者就是死胡同」。
     * 这批是本次收敛之前就存在的存量债,不是新引入的:2026-08-21 补闸门时如实记录,
     * 并由下面的"已修复必须删条目"断言保证它只能变短。</p>
     *
     * <p>各条现状:{@code tidal_flow} / {@code sealed_terrain} /
     * {@code diagnostic_trace} 只被写入方自己写,没有任何别的器官读;{@code phase_charge}
     * 由奥术摄取环与压力熔炉产出却无人读。({@code kinetic_output} 不在此列——它虽然只有
     * 一个消费者,但那是追风晶格,与产它的液压破碎机不是同一个器官,属于"接线偏薄"
     * 而不是自环。{@code environment_anchor} 已于 2026-10 由地脉根网的第二条消费者
     * ——恐惧回声(危险 + 锚定的姿态翻转)兑现,从这份债里删掉。)</p>
     */
    private static final java.util.Set<String> KNOWN_SELF_LOOP_SIGNALS = java.util.Set.of(
            "tidal_flow",
            "sealed_terrain",
            "phase_charge",
            "diagnostic_trace"
    );

    /** 规则树里被读的信号:if/表达式的 signal、consume_signal、burst_signal、count.organs_*。 */
    private static java.util.Set<String> signalsReadByRules(JsonObject template) {
        java.util.Set<String> found = new TreeSet<>();
        collectSignals(template.get("rules"), found, false);
        return found;
    }

    /** 规则树里被写的信号:emit_signal / add_signal。 */
    private static java.util.Set<String> signalsWrittenByRules(JsonObject template) {
        java.util.Set<String> found = new TreeSet<>();
        collectSignals(template.get("rules"), found, true);
        return found;
    }

    private static void collectSignals(JsonElement node, java.util.Set<String> found, boolean writes) {
        if (node == null || node.isJsonNull()) {
            return;
        }
        if (node.isJsonArray()) {
            for (JsonElement element : node.getAsJsonArray()) {
                collectSignals(element, found, writes);
            }
            return;
        }
        if (!node.isJsonObject()) {
            return;
        }
        JsonObject object = node.getAsJsonObject();
        for (String key : List.of("emit_signal", "add_signal")) {
            if (writes && object.has(key) && object.get(key).isJsonObject()) {
                JsonObject payload = object.getAsJsonObject(key);
                if (payload.has("signal")) {
                    found.add(payload.get("signal").getAsString());
                }
            }
        }
        if (!writes) {
            for (String key : List.of("consume_signal", "burst_signal")) {
                if (object.has(key) && object.get(key).isJsonObject()) {
                    JsonObject payload = object.getAsJsonObject(key);
                    if (payload.has("signal")) {
                        found.add(payload.get("signal").getAsString());
                    }
                }
            }
            if (object.has("signal")) {
                JsonElement signal = object.get("signal");
                if (signal.isJsonPrimitive() && !object.has("amount")) {
                    found.add(signal.getAsString());
                } else if (signal.isJsonObject() && signal.getAsJsonObject().has("id")) {
                    found.add(signal.getAsJsonObject().get("id").getAsString());
                }
            }
            if (object.has("signal_sources") && object.get("signal_sources").isJsonPrimitive()) {
                found.add(object.get("signal_sources").getAsString());
            }
            if (object.has("count") && object.get("count").isJsonObject()) {
                JsonObject count = object.getAsJsonObject("count");
                for (String key : List.of("organs_wired", "organs_listening", "organs_outputting")) {
                    if (count.has(key)) {
                        found.add(count.get(key).getAsString());
                    }
                }
            }
        }
        for (String key : object.keySet()) {
            collectSignals(object.get(key), found, writes);
        }
    }

    /**
     * 主源码里被 Java **读取**的信号。
     *
     * <p>只认真正的读 API(`BodySignalNetwork.read/pulses/has` 与规则上下文的 `signal(...)`),
     * 不认"BodySignal.X 在源码里出现过"——早期版本用后者当逃生门,结果 biomass 因为
     * {@code FleshDevourMineOrgan} 把它当 {@code currencySignal()} **写入**而被判成"有消费者",
     * 自环闸门因此恒绿。写入方不是消费方。</p>
     */
    private static java.util.Set<String> javaConsumedSignals() {
        String source = mainSourceBlob();
        java.util.Set<String> consumed = new TreeSet<>();
        for (BodySignal signal : BodySignal.values()) {
            String token = "BodySignal." + signal.name();
            for (String reader : List.of("read(", "pulses(", "has(", "signal(")) {
                if (source.contains(reader + token)) {
                    consumed.add(signal.id());
                    break;
                }
            }
        }
        return consumed;
    }

    private static String mainSourceBlob() {
        if (mainSourceCache != null) {
            return mainSourceCache;
        }
        java.nio.file.Path root = TemplateTestSupport.projectRoot().resolve("src/main/java");
        StringBuilder builder = new StringBuilder();
        try (var stream = java.nio.file.Files.walk(root)) {
            for (var file : stream.filter(java.nio.file.Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java")).toList()) {
                builder.append(java.nio.file.Files.readString(file,
                        java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        mainSourceCache = builder.toString();
        return mainSourceCache;
    }

    private static String mainSourceCache;

    private static Iterable<JsonElement> optionalArray(JsonObject object, String field) {
        return object.has(field) ? object.getAsJsonArray(field) : new JsonArray();
    }

    /**
     * 机械动力链:每一支转化器都必须为它产出的中间形态付出废热。
     *
     * <p>这是这条链的热力学红线。少了它,转化就是白嫖:功率进去、蒸汽出来、没有代价,
     * 那么"装几支转化器"就不再是取舍,`cooling_module` 这类散热改造也失去存在理由。
     * 用契约(listens aether_power + outputs heat)而不是模板名单来判定,
     * 这样以后新加的转化器自动被这条规则管住。</p>
     */
    @Test
    void everyPowerConverterVentsHeat() {
        List<String> offenders = new ArrayList<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            var profile = t.getBodyProfile();
            if (!profile.listens().contains(BodySignal.AETHER_POWER)) {
                continue;
            }
            if (!profile.outputs().contains(BodySignal.HEAT)) {
                offenders.add(t.getId().getPath());
            }
        }
        assertTrue(offenders.isEmpty(),
                "这些改造抽取以太相功率却不排废热,违反动力链的热力学代价: " + offenders);
    }

    /**
     * 机械动力链:抽功率的改造必须真的产出某种中间形态,不能把功率吞掉就没了。
     *
     * <p>{@code aether_power} 是流量不是储量,吞掉即蒸发。一个只吃不吐的改造在玩法上
     * 等于"凭空削弱你的引擎",而且因为没有产出信号,涌现红线那条规则也管不到它。</p>
     */
    @Test
    void everyPowerConverterProducesAnIntermediate() {
        List<String> offenders = new ArrayList<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            var profile = t.getBodyProfile();
            if (!profile.listens().contains(BodySignal.AETHER_POWER)) {
                continue;
            }
            boolean produces = profile.outputs().stream()
                    .anyMatch(sig -> sig != BodySignal.HEAT && sig != BodySignal.AETHER_POWER);
            if (!produces) {
                offenders.add(t.getId().getPath());
            }
        }
        assertTrue(offenders.isEmpty(),
                "这些改造抽取以太相功率却不产出任何中间形态,等于凭空削弱引擎: " + offenders);
    }

    /**
     * 机制换皮检测:抹掉**常数与信号名**之后,任何两个模板的规则骨架都不能相同。
     *
     * <p>这条补的是 {@link #noPerceptualOatmeal()} 的盲区。那条按 listens/outputs 的
     * <b>信号名</b>区分机制——于是"同一台机器换个信号名"能完美绕过它。2026-08-24 的
     * 机械动力链就是这么溜过去的:三支转化器全是
     * {@code if 功率够 && 储备没满 && 没过热 → 抽功率、加储备、加热},三个终端全是
     * {@code if 储备够 → 消耗、给个效果},只有常数与信号名不同,而测试全绿。</p>
     *
     * <p>立这条的时候实测:72 个带规则的模板 → 72 种骨架,零重复。也就是说
     * "每个模板有自己的机制形状"本来就是这个仓库的既有标准,这里只是把它变成机器闸���。</p>
     *
     * <p>真撞上这条时,正确的反应是<b>给新模板一个不同的机制</b>(不同的触发条件、
     * 不同的消耗形态、不同的输入种类),而不是调几个数字绕过去——那正是它要拦的东西。</p>
     */
    @Test
    void noMechanicalReskin() {
        Map<String, List<String>> bySkeleton = new HashMap<>();
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            if (t.getRules().isEmpty()) {
                continue;
            }
            String name = t.getId().getPath();
            bySkeleton.computeIfAbsent(ruleSkeleton(name), k -> new ArrayList<>()).add(name);
        }
        List<String> duplicates = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : bySkeleton.entrySet()) {
            if (e.getValue().size() > 1) {
                duplicates.add(e.getValue() + "\n      骨架: " + abbreviate(e.getKey()));
            }
        }
        assertTrue(duplicates.isEmpty(),
                "机制换皮(抹掉常数与信号名后规则骨架相同 = 同一台机器换了个涂装):\n"
                        + String.join("\n", duplicates)
                        + "\n给它一个不同的**机制**(触发条件/消耗形态/输入种类),不要靠改数字绕过。");
    }

    /** 规则 JSON 抹掉全部数字、信号名与 source 后的结构骨架。 */
    private static String ruleSkeleton(String templateName) {
        JsonObject template = TemplateTestSupport.templateJson(templateName);
        if (!template.has("rules")) {
            return "";
        }
        String raw = stripComments(template.getAsJsonArray("rules").toString());
        return raw.replaceAll("-?\\d+\\.?\\d*", "N")
                .replaceAll("\"signal\":\"[a-z_]+\"", "\"signal\":\"S\"")
                .replaceAll("\"source\":\"[^\"]*\"", "\"source\":\"X\"");
    }

    /** 去掉 _comment 字段:注释是给人看的,不该参与机制比对。 */
    private static String stripComments(String rulesJson) {
        return rulesJson.replaceAll("\"_comment\":\"(\\\\.|[^\"\\\\])*\",?", "");
    }

    private static String abbreviate(String s) {
        return s.length() <= 160 ? s : s.substring(0, 160) + "…";
    }
}
