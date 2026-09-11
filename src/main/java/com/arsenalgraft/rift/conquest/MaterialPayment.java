package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateRequirement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** 制造、升级和宿主装配共用的服务端付款事务。 */
public final class MaterialPayment {
    private final Player player;
    private final ConquestSavedData data;
    private final ResourceAccount before;
    private final ResourceAccount after;
    private final List<ItemStack> inventoryBefore;
    private final int[] inventoryDebits;

    private MaterialPayment(Player player, ConquestSavedData data, ResourceAccount before,
                            ResourceAccount after, int[] inventoryDebits) {
        this.player = player;
        this.data = data;
        this.before = before;
        this.after = after;
        this.inventoryDebits = inventoryDebits;
        inventoryBefore = player.getInventory().items.stream().map(ItemStack::copy).toList();
    }

    /** 只规划可互换的普通物品。命名、附魔、容器内容不折成注册 ID 余额。 */
    @Nullable
    public static MaterialPayment prepare(Player player, Collection<TemplateRequirement> materials,
                                          GraftTier required, int chips) {
        ConquestSavedData data = player instanceof ServerPlayer serverPlayer
                ? ConquestSavedData.get(serverPlayer.server) : null;
        if (data != null) data.settleAll();
        ResourceAccount before = data == null ? new ResourceAccount() : data.account(player.getUUID()).copy();
        ResourceAccount after = before.copy();
        List<ItemStack> inventory = player.getInventory().items;
        int[] debits = new int[inventory.size()];
        if (!player.isCreative()) {
            Map<ResourceLocation, Long> costs = sum(materials);
            for (var cost : costs.entrySet()) {
                if (!allocate(after, inventory, debits, cost.getKey(), cost.getValue())) return null;
            }
            long remaining = chips;
            for (GraftTier tier : GraftTier.values()) {
                if (!tier.satisfies(required)) continue;
                ResourceLocation item = BuiltInRegistries.ITEM.getKey(tier.item());
                long available = available(after, inventory, debits, item);
                long take = Math.min(remaining, available);
                if (take > 0) allocate(after, inventory, debits, item, take);
                remaining -= take;
            }
            if (remaining != 0) return null;
        }
        return new MaterialPayment(player, data, before, after, debits);
    }

    public static Map<ResourceLocation, Long> sum(Collection<TemplateRequirement> requirements) {
        Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
        requirements.forEach(requirement -> costs.merge(requirement.itemId(), requirement.count(), Math::addExact));
        return costs;
    }

    public static boolean fungible(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty();
    }

    private static long available(ResourceAccount account, List<ItemStack> items, int[] debits, ResourceLocation item) {
        long amount = account.count(item);
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (fungible(stack) && item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                amount = Math.addExact(amount, stack.getCount() - debits[i]);
            }
        }
        return amount;
    }

    private static boolean allocate(ResourceAccount account, List<ItemStack> items, int[] debits,
                                    ResourceLocation item, long amount) {
        if (available(account, items, debits, item) < amount) return false;
        long fromAccount = Math.min(account.count(item), amount);
        account.pay(Map.of(item, fromAccount));
        long remaining = amount - fromAccount;
        for (int i = 0; i < items.size() && remaining > 0; i++) {
            ItemStack stack = items.get(i);
            if (fungible(stack) && item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                int take = (int) Math.min(remaining, stack.getCount() - debits[i]);
                debits[i] += take;
                remaining -= take;
            }
        }
        return true;
    }

    /** 扣费与实例变更同在服务端线程；实例拒绝时回滚全部材料。 */
    @Nullable
    public <T> T execute(Supplier<T> mutation) {
        for (int i = 0; i < inventoryDebits.length; i++) {
            if (!ItemStack.matches(player.getInventory().items.get(i), inventoryBefore.get(i))) return null;
        }
        if (data != null && !data.account(player.getUUID()).balances().equals(before.balances())) return null;
        for (int i = 0; i < inventoryDebits.length; i++) player.getInventory().items.get(i).shrink(inventoryDebits[i]);
        if (data != null) data.replaceAccount(player.getUUID(), after);
        boolean committed = false;
        try {
            T result = mutation.get();
            committed = result != null;
            return result;
        } finally {
            if (!committed) {
                for (int i = 0; i < inventoryBefore.size(); i++) {
                    player.getInventory().items.set(i, inventoryBefore.get(i).copy());
                }
                if (data != null) data.replaceAccount(player.getUUID(), before);
            }
            player.getInventory().setChanged();
        }
    }
}
