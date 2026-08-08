package com.arsenalgraft.synergy;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 协同解析器:requires 子集命中/缺标签不激活的纯函数断言。 */
class SynergyResolverTest {

    @AfterEach
    void clearRegistry() {
        SynergyRegistry.clear();
    }

    private static SynergyRule rule(String path, String... requires) {
        return new SynergyRule(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", path),
                Set.of(requires),
                "minecraft:attack_damage",
                0.1,
                AttributeModifier.Operation.ADD_VALUE,
                "synergy.arsenalgraft." + path);
    }

    @Test
    void requiresSubsetActivates() {
        SynergyRegistry.accept(Map.of(
                rule("kinetic_overdrive", "kinetic", "multihit").id(),
                rule("kinetic_overdrive", "kinetic", "multihit")));

        var active = SynergyResolver.resolve(Set.of("kinetic", "multihit"));

        assertEquals(1, active.size());
        assertTrue(active.stream().anyMatch(r -> r.id().getPath().equals("kinetic_overdrive")));
    }

    @Test
    void missingTagDoesNotActivate() {
        SynergyRegistry.accept(Map.of(
                rule("kinetic_overdrive", "kinetic", "multihit").id(),
                rule("kinetic_overdrive", "kinetic", "multihit")));

        var active = SynergyResolver.resolve(Set.of("kinetic"));

        assertEquals(0, active.size());
    }

    @Test
    void extraTagsStillActivate() {
        SynergyRegistry.accept(Map.of(
                rule("kinetic_overdrive", "kinetic", "multihit").id(),
                rule("kinetic_overdrive", "kinetic", "multihit")));

        var active = SynergyResolver.resolve(Set.of("kinetic", "multihit", "arcane"));

        assertEquals(1, active.size());
    }

    @Test
    void emptyTagsActivatesNothing() {
        SynergyRegistry.accept(Map.of(
                rule("kinetic_overdrive", "kinetic").id(),
                rule("kinetic_overdrive", "kinetic")));

        assertEquals(0, SynergyResolver.resolve(Set.of()).size());
    }

    @Test
    void emptyRegistryActivatesNothing() {
        assertEquals(0, SynergyResolver.resolve(Set.of("kinetic")).size());
    }
}
