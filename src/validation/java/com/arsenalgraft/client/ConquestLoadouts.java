package com.arsenalgraft.client;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** 受控原料夹具；不扩大安装上限，制造和逐级升级均实际付款。 */
final class ConquestLoadouts {
    private ConquestLoadouts() {}

    static List<String> templates(String route, int stage) {
        String override = System.getProperty("arsenalgraft.conquestBattleTemplates", "");
        if (!override.isBlank()) return List.of(override.split(","));
        List<String> mods = new ArrayList<>(List.of("reinforced_arm", "reinforced_arm", "ironhide_plating", "scarred_bone_graft"));
        if (stage >= 2) mods.addAll(List.of("combat_intelligence", "mechanical_arm", "aether_phase_engine", "thermal_boiler_core", "kinetic_reservoir", "bulwark_core"));
        if (stage < 3) return mods;
        mods.addAll(List.of("blood_pump_heart", "root_weave", "shield_arm", "cooling_module"));
        if (route.equals("mechanical")) {
            mods.addAll(List.of("mechanical_arm", "hydraulic_compressor", "hydraulic_pulverizer"));
            if (stage >= 4) mods.addAll(List.of("heterograft_six_arms", "kinetic_momentum_matrix", "governor_amplifier"));
            if (stage >= 5) {
                mods.remove("governor_amplifier");
                mods.addAll(List.of("kinetic_resonator", "kinetic_overdrive", "momentum_loop_lattice"));
            }
        } else if (route.equals("flesh")) {
            mods.remove("aether_phase_engine"); mods.remove("thermal_boiler_core"); mods.remove("kinetic_reservoir");
            mods.addAll(List.of("heterograft_combat", "heterograft_combat", "predator_marking", "necrotic_feeder", "wound_opener",
                    "grudge_spine", "vengeful_suture", "blood_rage_gland"));
            if (stage >= 4) { mods.add("heterograft_six_arms"); mods.add("bleeding_edge"); }
            if (stage >= 5) { mods.remove("blood_rage_gland"); mods.addAll(List.of("blood_bastion", "bastion_resonator")); }
        } else {
            mods.addAll(List.of("heterograft_combat", "predator_marking", "necrotic_feeder", "vengeful_suture"));
            if (stage >= 4) mods.addAll(List.of("heterograft_six_arms", "executioner_contract", "bleeding_edge"));
            if (stage >= 5) {
                mods.remove("executioner_contract");
                mods.addAll(List.of("kinetic_resonator", "blood_bastion", "arcane_warframe"));
            }
        }
        return List.copyOf(mods);
    }

    static void equip(ServerPlayer player, String route, int stage) {
        var own = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        own.clearAllModifications(player);
        com.arsenalgraft.body.PlayerBodySignalRuntime.cleanupPlayer(player.getUUID());
        com.arsenalgraft.combat.CombatIntelligenceController.cleanupPlayer(player.getUUID());
        var sword = stage <= 2 ? Items.IRON_SWORD : stage <= 4 ? Items.DIAMOND_SWORD : Items.NETHERITE_SWORD;
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(sword));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COOKED_BEEF, 32));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(stage <= 2 ? Items.IRON_HELMET : Items.DIAMOND_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(stage <= 2 ? Items.IRON_CHESTPLATE : Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(stage <= 2 ? Items.IRON_LEGGINGS : Items.DIAMOND_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(stage <= 2 ? Items.IRON_BOOTS : Items.DIAMOND_BOOTS));
        for (String name : templates(route, stage)) {
            var account = ConquestSavedData.get(player.server).account(player.getUUID());
            var template = ModificationRegistry.getTemplate(id(name));
            if (template == null) throw new IllegalStateException("单模组模板不可用：" + name);
            template.getRequirements().forEach(cost -> account.credit(cost.itemId(), cost.count()));
            var tier = GraftTier.requiredFor(template, 1);
            account.credit(BuiltInRegistries.ITEM.getKey(tier.item()), template.getChipCost());
            var payment = MaterialPayment.prepare(player, template.getRequirements(), tier, template.getChipCost());
            InstalledModification mod = payment == null ? null : payment.execute(() -> ModificationRegistry.grantModification(player, template.getId()));
            if (mod == null) throw new IllegalStateException("构筑安装失败：" + route + " S" + stage + " " + name);
            for (var component : mod.getComponents().values()) {
                if (component instanceof InventoryComponent inventory) {
                    for (int slot = 0; slot < inventory.getSlotCount(); slot++) inventory.setItem(slot, new ItemStack(sword));
                }
                if (component instanceof HeterograftComponent arms) {
                    for (int slot = 0; slot < arms.getTotalSlots(); slot++) arms.setItem(slot, new ItemStack(sword));
                }
            }
            if (name.equals("aether_phase_engine")) {
                int target = Math.min(5, stage - 1);
                while (mod.getLevel() < target) {
                    int next = mod.getLevel() + 1;
                    var upgradeAccount = ConquestSavedData.get(player.server).account(player.getUUID());
                    var price = template.getLevelable().requirementsFor(next);
                    price.forEach(cost -> upgradeAccount.credit(cost.itemId(), cost.count()));
                    upgradeAccount.credit(BuiltInRegistries.ITEM.getKey(GraftTier.requiredFor(template, next).item()),
                            template.getLevelable().upgradeChipCost(template.getChipCost(), next));
                    if (own.upgradeModification(player, mod.getSlotId()) == null) throw new IllegalStateException("逐级升级失败：" + next);
                }
            }
        }
        com.arsenalgraft.combat.MechanicalArmWeaponCache.invalidate(player.getUUID());
        com.arsenalgraft.network.ModificationDataSync.sync(player, "隔离构筑测量");
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20);
    }

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arsenalgraft", name); }
}
