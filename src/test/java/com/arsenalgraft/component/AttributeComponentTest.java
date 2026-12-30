package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.AttributeComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeComponentTest {

    @Test
    void savedWoundsSurviveVanillaHealthClampingAndTransientAttributeRebuild() {
        var tag = new CompoundTag();
        float original = 1103.8173F;
        com.arsenalgraft.combat.CombatSurvivalScaling.saveHealthFraction(tag, original, 1344);
        float loaded = com.arsenalgraft.combat.CombatSurvivalScaling.loadHealthFraction(tag, 420, 420);
        assertEquals(original, com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(loaded, 420, 1344), 0.001F);
        com.arsenalgraft.combat.CombatSurvivalScaling.saveHealthFraction(tag, 0, 1344);
        assertEquals(0, com.arsenalgraft.combat.CombatSurvivalScaling.loadHealthFraction(tag, 420, 0));
        assertEquals(123, com.arsenalgraft.combat.CombatSurvivalScaling.loadHealthFraction(new CompoundTag(), 420, 123));
        for (float invalid : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -1, 2}) {
            tag.putFloat("ArsenalGraftHealthFraction", invalid);
            assertEquals(123, com.arsenalgraft.combat.CombatSurvivalScaling.loadHealthFraction(tag, 420, 123));
        }
    }

    @Test
    void healthScalingPreservesWoundsInBothDirectionsAndFoodKeepsItsVanillaFraction() {
        for (float maximum : new float[]{20, 140, 13271, 5272744}) {
            for (float fraction : new float[]{0, 0.25F, 0.8F, 1}) {
                float wound = maximum * fraction;
                float increased = com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(wound, maximum, maximum * 3);
                float restored = com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(increased, maximum * 3, maximum);
                assertEquals(wound, restored, Math.max(0.0001F, maximum * 0.000001F), "反复拆装不能治疗或伤害");
            }
            assertEquals(0.05F, com.arsenalgraft.combat.CombatSurvivalScaling.foodHealing(maximum, 1) / maximum, 0.00001F);
        }
        assertEquals(25, com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(25, 0, 200));
        assertEquals(200, com.arsenalgraft.combat.CombatSurvivalScaling.rescaledHealth(150, 100, 200));
    }

    @Test
    void canonicalizesLegacyGenericAttributeIds() {
        ResourceLocation oldId = ResourceLocation.withDefaultNamespace("generic.attack_damage");
        ResourceLocation shortId = ResourceLocation.withDefaultNamespace("attack_damage");

        // 1.21.1 注册表真实键区分 generic.* 与 player.* 前缀。
        assertEquals(oldId, AttributeComponent.canonicalAttributeId(oldId));
        assertEquals(oldId, AttributeComponent.canonicalAttributeId(shortId));
        assertEquals(ResourceLocation.withDefaultNamespace("player.block_interaction_range"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("block_interaction_range")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.entity_interaction_range"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("entity_interaction_range")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.block_break_speed"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("block_break_speed")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.submerged_mining_speed"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("submerged_mining_speed")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.mining_efficiency"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("mining_efficiency")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.sweeping_damage_ratio"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("sweeping_damage_ratio")));
        assertEquals(ResourceLocation.withDefaultNamespace("player.sneaking_speed"),
                AttributeComponent.canonicalAttributeId(ResourceLocation.withDefaultNamespace("sneaking_speed")));
    }

    @Test
    void authoritativeReconcileRecordsStaleModifiersAndUsesFullUuid() {
        AttributeComponent legacy = new AttributeComponent();
        legacy.addModifier(ResourceLocation.withDefaultNamespace("attack_damage"), 2.0);
        legacy.addModifier(ResourceLocation.withDefaultNamespace("step_height"), 0.5);

        AttributeComponent template = new AttributeComponent();
        template.setScaleWithLevel(true);
        template.addModifier(ResourceLocation.withDefaultNamespace("attack_damage"), 4.0);

        legacy.applyTemplateScaling(template);
        assertTrue(legacy.scalesWithLevel());
        assertEquals(1, legacy.getModifiers().size());
        assertEquals(4.0, legacy.getModifiers().getFirst().amount(), 1e-6);
        assertEquals(2, legacy.staleModifierCount(), "Old entries must be queued for cleanup");

        ResourceLocation id = legacy.modifierIdFor(0, ResourceLocation.withDefaultNamespace("generic.attack_damage"));
        ResourceLocation oldId = legacy.legacyModifierIdFor(0, ResourceLocation.withDefaultNamespace("generic.attack_damage"));
        assertTrue(id.getPath().length() > oldId.getPath().length(), "Full 128-bit UUID must replace 8-char prefix");
    }

    @Test
    void addModifierStoresCanonicalAttributeId() {
        AttributeComponent component = new AttributeComponent();
        component.addModifier(ResourceLocation.withDefaultNamespace("generic.max_health"), 4.0);

        assertEquals(ResourceLocation.withDefaultNamespace("generic.max_health"),
                component.getModifiers().getFirst().attributeId());
    }

    @Test
    void deserializeMigratesLegacyAttributeIds() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", true);

        var modifiers = new net.minecraft.nbt.ListTag();
        CompoundTag modifier = new CompoundTag();
        modifier.putString("attribute", "minecraft:generic.movement_speed");
        modifier.putDouble("amount", 0.1);
        modifier.putString("operation", AttributeModifier.Operation.ADD_MULTIPLIED_BASE.name());
        modifiers.add(modifier);
        tag.put("Modifiers", modifiers);

        AttributeComponent component = new AttributeComponent();
        component.deserializeNBT(null, tag);

        assertEquals(ResourceLocation.withDefaultNamespace("generic.movement_speed"),
                component.getModifiers().getFirst().attributeId());
    }

    @Test
    void deserializeAcceptsLegacyOperationNames() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", true);

        var modifiers = new net.minecraft.nbt.ListTag();
        CompoundTag modifier = new CompoundTag();
        modifier.putString("attribute", "minecraft:attack_damage");
        modifier.putDouble("amount", 2.0);
        modifier.putString("operation", "MULTIPLY_BASE");
        modifiers.add(modifier);
        tag.put("Modifiers", modifiers);

        AttributeComponent component = new AttributeComponent();
        component.deserializeNBT(null, tag);

        assertEquals(AttributeModifier.Operation.ADD_MULTIPLIED_BASE,
                component.getModifiers().getFirst().operation());
    }
}
