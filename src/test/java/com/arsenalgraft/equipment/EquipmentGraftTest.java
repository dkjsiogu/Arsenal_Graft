package com.arsenalgraft.equipment;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 装备实例、报价边界、外部组件与实际属性事件共用的回归。 */
class EquipmentGraftTest {
    @Test
    void upgradesAndRepairKeepIdentityAndOtherComponentsAcrossItemSave() {
        McBootstrap.ensureBootstrap();
        ItemStack original = new ItemStack(Items.IRON_SWORD);
        original.set(DataComponents.CUSTOM_NAME, Component.literal("旧伙伴"));
        CompoundTag foreign = new CompoundTag(); foreign.putString("OtherModOwner", "retained");
        original.set(DataComponents.CUSTOM_DATA, CustomData.of(foreign));
        original.setDamageValue(125);
        ItemStack first = EquipmentGraft.apply(original, EquipmentGraft.quote(original, RiftRitualRoute.MECHANICAL, false));
        assertNotNull(first);
        assertNull(EquipmentGraft.read(original));
        var identity = EquipmentGraft.read(first).id();
        double worn = first.getDamageValue() / (double) first.getMaxDamage();
        var upgraded = EquipmentGraft.apply(first, EquipmentGraft.quote(first, RiftRitualRoute.MECHANICAL, false));
        assertEquals(identity, EquipmentGraft.read(upgraded).id());
        assertEquals(worn, upgraded.getDamageValue() / (double) upgraded.getMaxDamage(), 0.002);
        assertEquals(original.get(DataComponents.CUSTOM_NAME), upgraded.get(DataComponents.CUSTOM_NAME));
        assertEquals("retained", upgraded.get(DataComponents.CUSTOM_DATA).copyTag().getString("OtherModOwner"));
        ItemStack restored = ItemStack.parse(McBootstrap.provider(), upgraded.save(McBootstrap.provider())).orElseThrow();
        assertTrue(ItemStack.matches(upgraded, restored));
        var repaired = EquipmentGraft.apply(restored, EquipmentGraft.quote(restored, RiftRitualRoute.MECHANICAL, true));
        assertEquals(identity, EquipmentGraft.read(repaired).id());
        assertEquals(0, repaired.getDamageValue());
        assertFalse(MaterialPayment.fungible(repaired), "已改造的物品不能折入普通材料余额");
    }

    @Test
    void attributeEventKeepsForeignModifiersAndDoesNotStackRepeatedQueries() {
        McBootstrap.ensureBootstrap();
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        var foreignId = ResourceLocation.parse("other_mod:blade");
        var original = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(foreignId, 10, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.LUCK, new AttributeModifier(foreignId, 2, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build();
        sword.set(DataComponents.ATTRIBUTE_MODIFIERS, original);
        var upgraded = EquipmentGraft.apply(sword, EquipmentGraft.quote(sword, RiftRitualRoute.FLESH, false));
        var event = new ItemAttributeModifierEvent(upgraded, original);
        EquipmentGraftEvents.attributes(event);
        assertTrue(event.getModifiers().containsAll(original.modifiers()));
        double bonus = event.getModifiers().stream().filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                && !entry.modifier().id().equals(foreignId)).mapToDouble(entry -> entry.modifier().amount()).sum();
        assertEquals(1.5, bonus, 1e-6);
        var once = event.build();
        EquipmentGraftEvents.attributes(event);
        assertEquals(once, event.build());
        assertEquals(original, upgraded.get(DataComponents.ATTRIBUTE_MODIFIERS));
        assertEquals(5, EquipmentGraftEvents.scaledWear(500, 2000));
        assertEquals(1, EquipmentGraftEvents.scaledWear(500, 14000));
        assertEquals(0, EquipmentGraftEvents.scaledWear(0, 14000));
        assertEquals(0.5F, EquipmentGraftEvents.scaledWear(0.5F, 14000));
        assertEquals(5, EquipmentGraftEvents.scaledWear(5, 20));
    }

    @Test
    void staleQuotesUnsupportedItemsAndLevelSkipsCannotMutateEquipment() {
        McBootstrap.ensureBootstrap();
        assertNull(EquipmentGraft.quote(new ItemStack(Items.STONE), RiftRitualRoute.MAGIC, false));
        ItemStack armor = new ItemStack(Items.IRON_CHESTPLATE);
        assertNull(EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, true));
        var first = EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false);
        assertNull(EquipmentGraft.apply(armor, new EquipmentGraft.Quote(first.route(), 6, first.materials(), GraftTier.BASIC, 0, false)));
        armor = EquipmentGraft.apply(armor, first);
        assertNull(EquipmentGraft.apply(armor, first));
        assertEquals(RiftRitualRoute.MAGIC, EquipmentGraft.quote(armor, RiftRitualRoute.MECHANICAL, false).route());
        var id = EquipmentGraft.read(armor).id();
        while (EquipmentGraft.read(armor).level() < EquipmentGraft.MAX_LEVEL)
            armor = EquipmentGraft.apply(armor, EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false));
        assertNull(EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false));
        assertEquals(id, EquipmentGraft.read(armor).id());
    }
}
