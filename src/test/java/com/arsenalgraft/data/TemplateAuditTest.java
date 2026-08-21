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

    @Test
    void everyTemplateHasDisplayName() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
            assertFalse(t.getDisplayName().getString().isBlank(), t.getId() + " 必须有中文名");
        }
    }

    @Test
    void everyTemplateHasCostOrRequirement() {
        for (ModificationTemplate t : TemplateTestSupport.loadAllTemplates()) {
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
            if (!t.getRules().isEmpty()) {
                sig += "|rules:" + rulesFingerprint(t.getId().getPath());
            }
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
            String rules = t.getRules().isEmpty() ? "" : rulesFingerprint(t.getId().getPath());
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
            "apply_effect", "burst_signal", "damage_area");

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
                assertTrue(requirement.get("count").getAsInt() > 0,
                        file + " has non-positive requirement count");
                String item = requirement.get("item").getAsString();
                assertTrue(item.startsWith("minecraft:"),
                        file + " must use real survival items, got " + item);
                assertFalse("arsenalgraft:graft".equals(item),
                        file + " must keep graft chip cost in chipCost");
            }
        }

        assertTrue(requirementItems("reinforced_arm").contains("minecraft:iron_ingot"));
        assertTrue(requirementItems("shield_arm").contains("minecraft:shield"));
        assertTrue(requirementItems("void_aspect").contains("minecraft:ender_pearl"));
        assertTrue(requirementItems("bone_stethoscope_array").contains("minecraft:sculk_sensor"));
        assertTrue(requirementItems("variable_neural_stack").contains("minecraft:comparator"));
        assertTrue(requirementItems("inertial_flywheel_spine").contains("minecraft:minecart"));
        assertTrue(requirementItems("copper_lamp_memory_lung").contains("minecraft:copper_bulb"));
        assertTrue(requirementItems("neural_signal_relay").contains("minecraft:redstone"));
        assertTrue(requirementItems("heterograft_six_arms").contains("minecraft:echo_shard"));
        assertTrue(requirementItems("arcane_warframe").contains("minecraft:nether_star"));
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
}
