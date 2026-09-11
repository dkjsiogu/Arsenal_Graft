package com.arsenalgraft.rift.conquest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/** 只按背包真实空位创建物品，亿级余额不会展开为亿级 ItemStack。 */
public final class ConquestInventory {
    private ConquestInventory() {}

    public static int deposit(ServerPlayer player, ResourceLocation selected) {
        var data = ConquestSavedData.get(player.server);
        ResourceAccount account = data.account(player.getUUID()).copy();
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!MaterialPayment.fungible(stack)) continue;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (selected != null && !selected.equals(id)) continue;
            account.credit(id, stack.getCount());
            count += stack.getCount();
        }
        data.replaceAccount(player.getUUID(), account);
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (MaterialPayment.fungible(stack) && (selected == null || selected.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))) {
                player.getInventory().items.set(i, ItemStack.EMPTY);
            }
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
