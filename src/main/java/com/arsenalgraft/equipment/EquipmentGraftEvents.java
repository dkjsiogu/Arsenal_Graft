package com.arsenalgraft.equipment;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

/** 装备属性随真实物品生效；护甲磨损按身体承载规模折算，生命伤害仍走原管线。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class EquipmentGraftEvents {
    private EquipmentGraftEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player
                && player.containerMenu instanceof com.arsenalgraft.menu.EquipmentGraftMenu menu)
            menu.returnBeforeLogout(player);
    }

    @SubscribeEvent
    public static void attributes(ItemAttributeModifierEvent event) {
        var imprint = EquipmentGraft.read(event.getItemStack());
        if (imprint == null) return;
        int level = imprint.level();
        EquipmentSlot armor = EquipmentGraft.armorSlot(event.getItemStack());
        EquipmentSlotGroup slot = armor == null ? EquipmentSlotGroup.MAINHAND : EquipmentSlotGroup.bySlot(armor);
        if (armor != null) {
            add(event, imprint, Attributes.ARMOR, level * (imprint.route() == com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL ? 2 : 1), slot, false);
            add(event, imprint, Attributes.ARMOR_TOUGHNESS, level, slot, false);
        } else {
            List<ItemAttributeModifiers.Entry> originals = List.copyOf(event.getModifiers());
            double damage = originals.stream().filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                    && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE && entry.slot().test(EquipmentSlot.MAINHAND))
                    .mapToDouble(entry -> entry.modifier().amount()).sum();
            if (damage > 0) add(event, imprint, Attributes.ATTACK_DAMAGE, damage * EquipmentGraft.weaponGain(level), slot, false);
        }
        switch (imprint.route()) {
            case MECHANICAL -> add(event, imprint, armor == null ? Attributes.ATTACK_KNOCKBACK : Attributes.KNOCKBACK_RESISTANCE,
                    level * (armor == null ? 0.1 : 0.02), slot, false);
            case MAGIC -> add(event, imprint, ArcaneEnergy.MAX_ENERGY, level * 20, slot, false);
            case FLESH -> add(event, imprint, armor == null ? Attributes.ATTACK_SPEED : Attributes.MOVEMENT_SPEED,
                    level * (armor == null ? 0.04 : 0.01), slot, true);
        }
    }

    private static void add(ItemAttributeModifierEvent event, EquipmentGraft.Imprint imprint, Holder<Attribute> attribute,
                            double amount, EquipmentSlotGroup slot, boolean multiply) {
        event.addModifier(attribute, new AttributeModifier(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                "equipment/" + imprint.id()), amount, multiply ? AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                : AttributeModifier.Operation.ADD_VALUE), slot);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void projectileDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof AbstractArrow arrow) || arrow.getWeaponItem() == null) return;
        var imprint = EquipmentGraft.read(arrow.getWeaponItem());
        if (imprint != null) event.setAmount(event.getAmount() * (float) (1 + EquipmentGraft.weaponGain(imprint.level())));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void armorWear(ArmorHurtEvent event) {
        if (!(event.getEntity() instanceof Player) || event.getDamageSource().is(DamageTypeTags.BYPASSES_ARMOR)) return;
        for (EquipmentSlot slot : event.getArmorMap().keySet()) {
            float damage = event.getNewDamage(slot);
            if (damage > 0) event.setNewDamage(slot, scaledWear(damage, event.getEntity().getMaxHealth()));
        }
    }

    public static float scaledWear(float damage, float maximumHealth) {
        double capacity = Math.max(1, maximumHealth / CombatTuning.BASE_MAX_HEALTH);
        return damage <= 0 ? damage : Math.min(damage, (float) Math.max(1, damage / capacity));
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var imprint = EquipmentGraft.read(event.getItemStack());
        if (imprint == null) return;
        event.getToolTip().add(Component.translatable("tooltip.arsenalgraft.equip.header",
                        Component.translatable(EquipmentGraft.routeNameKey(imprint.route())), imprint.level())
                .withStyle(net.minecraft.ChatFormatting.AQUA));
        event.getToolTip().add(EquipmentGraft.benefitsComponent(event.getItemStack(), imprint.route(), imprint.level())
                .copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        if (imprint.baseDurability() > 0) event.getToolTip().add(
                Component.translatable("tooltip.arsenalgraft.equip.durability", imprint.level() + 1)
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
