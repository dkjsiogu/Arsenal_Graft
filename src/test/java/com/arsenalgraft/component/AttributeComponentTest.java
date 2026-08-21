package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.AttributeComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AttributeComponentTest {

    @Test
    void canonicalizesLegacyGenericAttributeIds() {
        ResourceLocation oldId = ResourceLocation.withDefaultNamespace("generic.attack_damage");
        ResourceLocation shortId = ResourceLocation.withDefaultNamespace("attack_damage");

        // 1.21.1 注册表真实键带 generic. 前缀;数据包简写必须补全,旧式全写原样保留。
        assertEquals(oldId, AttributeComponent.canonicalAttributeId(oldId));
        assertEquals(oldId, AttributeComponent.canonicalAttributeId(shortId));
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
