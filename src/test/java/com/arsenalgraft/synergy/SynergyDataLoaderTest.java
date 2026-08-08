package com.arsenalgraft.synergy;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 协同数据加载:内置 synergies.json 是"规则 id -> 规则对象"的映射格式,
 * 必须被解析进注册表(历史缺陷:顶层映射被当单条规则解析,注册表恒空,协同全失效)。
 * 数据包追加的"单条规则"文件(顶层含 requires)也要能识别。
 */
class SynergyDataLoaderTest {

    private static final String SHIPPED_JSON = """
            {
              "kinetic_overdrive": {
                "requires": ["kinetic", "multihit"],
                "attribute": "minecraft:attack_damage",
                "amount": 0.15,
                "operation": "MULTIPLY_BASE",
                "descriptionKey": "synergy.arsenalgraft.kinetic_overdrive"
              },
              "rapid_cycle": {
                "requires": ["kinetic", "sustain"],
                "attribute": "minecraft:attack_speed",
                "amount": 0.10,
                "operation": "MULTIPLY_BASE",
                "descriptionKey": "synergy.arsenalgraft.rapid_cycle"
              },
              "arcane_kinetic_fusion": {
                "requires": ["arcane", "kinetic"],
                "attribute": "minecraft:attack_damage",
                "amount": 0.10,
                "operation": "MULTIPLY_BASE",
                "descriptionKey": "synergy.arsenalgraft.arcane_kinetic_fusion"
              },
              "predator_senses": {
                "requires": ["sensing", "kinetic"],
                "attribute": "minecraft:attack_speed",
                "amount": 0.08,
                "operation": "MULTIPLY_BASE",
                "descriptionKey": "synergy.arsenalgraft.predator_senses"
              },
              "flesh_revitalization": {
                "requires": ["flesh", "sustain"],
                "attribute": "minecraft:max_health",
                "amount": 4.0,
                "operation": "ADDITION",
                "descriptionKey": "synergy.arsenalgraft.flesh_revitalization"
              },
              "economy_of_force": {
                "requires": ["economy", "kinetic"],
                "attribute": "minecraft:attack_damage",
                "amount": 0.08,
                "operation": "MULTIPLY_BASE",
                "descriptionKey": "synergy.arsenalgraft.economy_of_force"
              }
            }
            """;

    @AfterEach
    void clearRegistry() {
        SynergyRegistry.clear();
    }

    @Test
    void shippedSynergiesFileYieldsAllRules() {
        Map<ResourceLocation, JsonElement> data = Map.of(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "synergies"),
                JsonParser.parseString(SHIPPED_JSON));

        new SynergyDataLoader().apply(data, null, null);

        assertEquals(6, SynergyRegistry.all().size(), "内置 6 条协同规则必须全部进入注册表");
        SynergyRule rule = SynergyRegistry.byId(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "kinetic_overdrive"));
        assertNotNull(rule);
        assertEquals(Set.of("kinetic", "multihit"), rule.requires());
        assertEquals(AttributeModifier.Operation.ADD_MULTIPLIED_BASE, rule.operation());
    }

    @Test
    void singleRuleFileParsesAsOneRule() {
        Map<ResourceLocation, JsonElement> data = Map.of(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "custom_rule"),
                JsonParser.parseString("""
                        {
                          "requires": ["kinetic", "multihit"],
                          "attribute": "minecraft:attack_damage",
                          "amount": 0.15,
                          "operation": "MULTIPLY_BASE"
                        }
                        """));

        new SynergyDataLoader().apply(data, null, null);

        assertEquals(1, SynergyRegistry.all().size());
        assertNotNull(SynergyRegistry.byId(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "custom_rule")));
    }

    @Test
    void malformedRuleIsSkippedNotFatal() {
        Map<ResourceLocation, JsonElement> data = Map.of(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "synergies"),
                JsonParser.parseString("""
                        {
                          "kinetic_overdrive": {
                            "requires": ["kinetic", "multihit"],
                            "attribute": "minecraft:attack_damage",
                            "amount": 0.15
                          },
                          "broken_rule": {
                            "amount": 0.5
                          }
                        }
                        """));

        new SynergyDataLoader().apply(data, null, null);

        assertEquals(1, SynergyRegistry.all().size(), "缺 requires 的规则跳过,不影响其他规则");
        assertNull(SynergyRegistry.byId(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "broken_rule")));
    }

    @Test
    void reloadReplacesPreviousRules() {
        Map<ResourceLocation, JsonElement> data = Map.of(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "synergies"),
                JsonParser.parseString(SHIPPED_JSON));
        new SynergyDataLoader().apply(data, null, null);
        assertEquals(6, SynergyRegistry.all().size());

        Map<ResourceLocation, JsonElement> second = Map.of(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "custom_rule"),
                JsonParser.parseString("""
                        {
                          "requires": ["kinetic"],
                          "attribute": "minecraft:attack_damage",
                          "amount": 0.1
                        }
                        """));
        new SynergyDataLoader().apply(second, null, null);

        assertEquals(1, SynergyRegistry.all().size(), "reload 是替换语义,旧规则不该残留");
    }
}
