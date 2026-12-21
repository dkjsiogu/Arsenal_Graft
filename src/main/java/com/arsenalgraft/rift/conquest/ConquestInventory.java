package com.arsenalgraft.rift.conquest;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 只按背包真实空位创建物品，亿级余额不会展开为亿级 ItemStack。 */
public final class ConquestInventory {
    private ConquestInventory() {}

    public static int deposit(ServerPlayer player, ResourceLocation selected) {
        var data = ConquestSavedData.get(player.server);
        data.settleAll();
        ResourceAccount account = data.account(player.getUUID()).copy();
        int count = 0;
        Set<ResourceLocation> depositedIds = new LinkedHashSet<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!MaterialPayment.fungible(stack)) continue;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (selected != null && !selected.equals(id)) continue;
            account.credit(id, stack.getCount());
            count += stack.getCount();
            depositedIds.add(id);
        }
        int damagedSampleSlot = -1;
        if (count == 0 && selected != null && selected.getNamespace().equals("minecraft")
                && !data.dimension(player.level().dimension().location()).isSeeded(selected)) {
            for (int i = 0; i < player.getInventory().items.size(); i++) {
                ItemStack stack = player.getInventory().items.get(i);
                if (!stack.isEmpty() && stack.isDamageableItem()
                        && selected.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    damagedSampleSlot = i;
                    account.credit(selected, 1);
                    count = 1;
                    depositedIds.add(selected);
                    break;
                }
            }
        }
        if (count <= 0) return 0;
        data.replaceAccount(player.getUUID(), account);
        if (damagedSampleSlot >= 0) {
            player.getInventory().items.get(damagedSampleSlot).shrink(1);
        } else {
            for (int i = 0; i < player.getInventory().items.size(); i++) {
                ItemStack stack = player.getInventory().items.get(i);
                if (MaterialPayment.fungible(stack)
                        && (selected == null || selected.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))) {
                    player.getInventory().items.set(i, ItemStack.EMPTY);
                }
            }
        }
        ResourceLocation activeDim = player.level().dimension().location();
        List<Component> newlyCalibrated = new ArrayList<>();
        for (ResourceLocation id : depositedIds) {
            if (data.seedSampleAcrossDimensions(activeDim, id)) {
                newlyCalibrated.add(BuiltInRegistries.ITEM.containsKey(id)
                        ? BuiltInRegistries.ITEM.get(id).getDescription()
                        : Component.literal(id.getPath()));
            }
        }
        if (!newlyCalibrated.isEmpty()) {
            player.serverLevel().playSound(null, player.blockPosition(),
                    SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 1.0F, 1.25F);
            ConquestRuntime.tell(player, Component.translatable(
                    "message.arsenalgraft.conquest.sample_calibrated",
                    newlyCalibrated.getFirst(), newlyCalibrated.size())
                    .withStyle(ChatFormatting.GREEN));
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        return count;
    }

    public static int withdraw(ServerPlayer player, ResourceLocation id, long requested) {
        if (requested <= 0 || !BuiltInRegistries.ITEM.containsKey(id)) return 0;
        var item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR || item == Items.ENCHANTED_BOOK) return 0;
        return give(player, id, new ItemStack(item), requested);
    }

    public static int capacity(ServerPlayer player, ItemStack item) {
        int capacity = 0;
        for (ItemStack slot : player.getInventory().items) {
            if (slot.isEmpty()) capacity += item.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(slot, item)) capacity += Math.max(0, slot.getMaxStackSize() - slot.getCount());
        }
        return capacity;
    }

    public static int give(ServerPlayer player, ResourceLocation resource, ItemStack result, long requested) {
        var data = ConquestSavedData.get(player.server);
        data.settleAll();
        int amount = (int) Math.min(Math.min(requested, data.account(player.getUUID()).count(resource)), capacity(player, result));
        if (amount <= 0 || !data.account(player.getUUID()).pay(Map.of(resource, (long) amount))) return 0;
        int remaining = amount;
        for (ItemStack slot : player.getInventory().items) {
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, result)) {
                int moved = Math.min(remaining, Math.max(0, slot.getMaxStackSize() - slot.getCount()));
                slot.grow(moved);
                remaining -= moved;
            }
        }
        for (int i = 0; i < player.getInventory().items.size() && remaining > 0; i++) {
            if (player.getInventory().items.get(i).isEmpty()) {
                int moved = Math.min(remaining, result.getMaxStackSize());
                player.getInventory().items.set(i, result.copyWithCount(moved));
                remaining -= moved;
            }
        }
        data.setDirty();
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        return amount;
    }
}
