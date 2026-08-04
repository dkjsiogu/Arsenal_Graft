package com.arsenalgraft.data;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.support.McBootstrap;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 改造模板解析合同。
 *
 * <p>整个模组的扩展故事是"写一份 JSON",30 个内置模板全部经由这里进入注册表,
 * 但解析本身此前没有任何断言。这组测试锁的是默认值、生存闸门(chipCost / requirements /
 * requires)和 body 合同这三块——它们错了不会崩,只会让改造静默变得更便宜或更弱。
 */
class ModificationDataLoaderTest {

    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "test_graft");

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    private static ModificationTemplate parse(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        return ModificationDataLoader.parseTemplate(ID, object);
    }

    @Test
    void minimalTemplateUsesDocumentedDefaults() {
        ModificationTemplate template = parse("{\"slotType\":\"HAND\"}");

        assertEquals(SlotType.HAND, template.getSlotType());
        assertEquals(ID, template.getId());
        assertEquals(1, template.getMaxInstallCount(), "maxInstallCount 默认 1");
        assertEquals(1, template.getChipCost(), "chipCost 默认 1 —— 生存安装必须有代价");
        assertTrue(template.getRequirements().isEmpty());
        assertFalse(template.requiresAxiomCore());
        // 注意 hasRequiredMods() 语义是"所需 mod 都已加载"(空列表为真),不是"声明了依赖"。
        assertTrue(template.getRequiredMods().isEmpty());
        assertSame(ModificationBodyProfile.EMPTY, template.getBodyProfile());
    }

    @Test
    void survivalGatesAreParsed() {
        ModificationTemplate template = parse("""
                {
                  "slotType": "BACK",
                  "maxInstallCount": 3,
                  "chipCost": 6,
                  "requirements": [
                    {"item": "minecraft:echo_shard", "count": 4},
                    {"item": "minecraft:amethyst_block"}
                  ]
                }
                """);

        assertEquals(3, template.getMaxInstallCount());
        assertEquals(6, template.getChipCost());

        java.util.List<TemplateRequirement> requirements = template.getRequirements();
        assertEquals(2, requirements.size());
        assertEquals(ResourceLocation.parse("minecraft:echo_shard"), requirements.get(0).itemId());
        assertEquals(4, requirements.get(0).count());
        assertEquals(1, requirements.get(1).count(), "requirement count 默认 1");
    }

    @Test
    void axiomCoreFlagBecomesAModGate() {
        ModificationTemplate template = parse("{\"slotType\":\"HEAD\",\"requiresAxiomCore\":true}");

        assertTrue(template.requiresAxiomCore());
        assertTrue(template.getRequiredMods().contains("axiomcore"));
    }

    @Test
    void explicitRequiresMergesWithAxiomCoreWithoutDuplicates() {
        ModificationTemplate template = parse("""
                {
                  "slotType": "BACK",
                  "requiresAxiomCore": true,
                  "requires": ["irons_spellbooks", "axiomcore", "", "ars_nouveau"]
                }
                """);

        assertTrue(template.getRequiredMods().contains("irons_spellbooks"));
        assertTrue(template.getRequiredMods().contains("ars_nouveau"));
        assertTrue(template.getRequiredMods().contains("axiomcore"));
        assertFalse(template.getRequiredMods().contains(""), "空 mod id 不该进入闸门");
        assertEquals(3, template.getRequiredMods().size(), "axiomcore 不该因为重复出现两次");
    }

    @Test
    void bodyProfileIsParsedWhenPresent() {
        ModificationTemplate template = parse("""
                {
                  "slotType": "HAND",
                  "body": {
                    "route": "mechanical",
                    "stage": "mid",
                    "role": "actuator",
                    "listens": ["target_lock", "attack_request"],
                    "outputs": ["secondary_attack", "heat"]
                  }
                }
                """);

        ModificationBodyProfile profile = template.getBodyProfile();
        assertTrue(profile.hasLoadData(), "声明了 body 合同就该带上信号数据");
        assertTrue(profile.listens().contains(BodySignal.TARGET_LOCK));
        assertTrue(profile.listens().contains(BodySignal.ATTACK_REQUEST));
        assertTrue(profile.outputs().contains(BodySignal.SECONDARY_ATTACK));
        assertTrue(profile.outputs().contains(BodySignal.HEAT));
    }

    @Test
    void nonObjectBodyFallsBackToEmptyProfile() {
        assertSame(ModificationBodyProfile.EMPTY,
                parse("{\"slotType\":\"HAND\",\"body\":\"mechanical\"}").getBodyProfile());
    }

    @Test
    void componentsAreBuiltThroughTheFactory() {
        ModificationTemplate template = parse("""
                {
                  "slotType": "INTERNAL",
                  "components": [
                    {"type": "inventory", "slots": 3}
                  ]
                }
                """);

        assertFalse(template.getComponents().isEmpty(), "inventory 组件应被工厂构造出来");
    }

    /** 未知组件类型不该拖垮整个模板——工厂返回 null,模板照常注册。 */
    @Test
    void unknownComponentTypeIsSkippedInsteadOfFailingTemplate() {
        ModificationTemplate template = parse("""
                {
                  "slotType": "LEGS",
                  "components": [
                    {"type": "definitely_not_a_registered_component"}
                  ]
                }
                """);

        assertEquals(SlotType.LEGS, template.getSlotType());
        assertTrue(template.getComponents().isEmpty());
    }

    /**
     * slotType 是唯一没有默认值的必填字段。缺失时必须抛出,由 apply() 的
     * try/catch 记录并跳过这一个模板,而不是静默注册一个槽位错误的改造。
     */
    @Test
    void missingSlotTypeFailsLoudly() {
        assertThrows(Exception.class, () -> parse("{\"maxInstallCount\":2}"));
    }
}
