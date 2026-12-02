package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.MaterialSubstitutes;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.api.TemplateRequirement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** 制造、升级和宿主装配共用的服务端付款事务。 */
public final class MaterialPayment {
    /** 同一份缺料报告的最小重复间隔（服务端 tick）。 */
    public static final long REPEAT_TICKS = 100;

    private static final class Sent {
        private String text;
        private long tick;
    }

    private static final Map<UUID, Sent> LAST_SHORTFALL = new ConcurrentHashMap<>();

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

    /** 一次报价的缺口:缺哪一样、要多少、现在有多少。 */
    public record Shortfall(ResourceLocation item, long needed, long have) {
    }

    /**
     * 只读列出这次报价凑不齐的条目。
     *
     * <p>与 {@link #prepare} 走同一套规划循环,只把"第一次失败就返回 null"换成逐条记账,
     * 所以报出来的缺口必然就是刚才拒绝的真实原因。它跑在 {@code prepare} 已经返回 null 之后,
     * 账户那一步已经结算过,这里不再触发结算——诊断只读,不改结算语义。</p>
     */
    public static List<Shortfall> shortfall(Player player, Collection<TemplateRequirement> materials,
                                            GraftTier required, int chips) {
        List<Shortfall> gaps = new ArrayList<>();
        if (player.isCreative()) return gaps;
        ConquestSavedData data = player instanceof ServerPlayer serverPlayer
                ? ConquestSavedData.get(serverPlayer.server) : null;
        ResourceAccount account = data == null ? new ResourceAccount() : data.account(player.getUUID()).copy();
        List<ItemStack> inventory = player.getInventory().items;
        int[] debits = new int[inventory.size()];
        for (var cost : sum(materials).entrySet()) {
            long have = available(account, inventory, debits, cost.getKey());
            if (have < cost.getValue()) {
                gaps.add(new Shortfall(cost.getKey(), cost.getValue(), have));
                continue;
            }
            allocate(account, inventory, debits, cost.getKey(), cost.getValue());
        }
        long remaining = chips;
        for (GraftTier tier : GraftTier.values()) {
            if (!tier.satisfies(required)) continue;
            long take = Math.min(remaining, available(account, inventory, debits,
                    BuiltInRegistries.ITEM.getKey(tier.item())));
            if (take > 0) allocate(account, inventory, debits, BuiltInRegistries.ITEM.getKey(tier.item()), take);
            remaining -= take;
        }
        if (remaining > 0) gaps.add(new Shortfall(BuiltInRegistries.ITEM.getKey(required.item()), chips, chips - remaining));
        return gaps;
    }

    /**
     * 缺料的可读理由:标题 + 逐条「缺什么、要多少、现在有多少、这类材料从哪来」。
     *
     * <p>原来只有一句"缺少此改造所需的路线材料",玩家既不知道缺哪一样也不知道去哪找,
     * 实测直接把开荒链卡死在这里。产地提示与开局引导面板共用 {@link MaterialSources} 一张表。</p>
     */
    public static Component shortfallReport(Player player, Collection<TemplateRequirement> materials,
                                            GraftTier required, int chips) {
        MutableComponent report = Component.translatable("message.arsenalgraft.missing_template_requirements");
        for (Shortfall gap : shortfall(player, materials, required, chips)) {
            report.append("\n").append(Component.translatable("message.arsenalgraft.missing_material_line",
                    Objects.requireNonNullElse(MaterialSubstitutes.groupName(gap.item()),
                            Component.translatable(BuiltInRegistries.ITEM.get(gap.item()).getDescriptionId())),
                    gap.needed(), gap.have(),
                    Component.translatable(MaterialSources.keyFor(gap.item()))));
        }
        return report;
    }

    /**
     * 发一份缺料报告：内容与上一次完全相同且在窗口内的，直接丢弃。
     *
     * <p>报告是「标题 ＋ 逐条明细」的多行块，玩家连点两次按钮就会把同一段刷两遍，
     * 聊天区被同一提示占满。材料一旦变化，报告文本随之变化，会照常显示；
     * 窗口过期后重试也照常显示。</p>
     */
    public static void reportShortfall(Player player, Collection<TemplateRequirement> materials,
                                       GraftTier required, int chips) {
        Component report = shortfallReport(player, materials, required, chips);
        if (player instanceof ServerPlayer server) {
            String text = report.getString();
            long now = server.server.getTickCount();
            Sent last = LAST_SHORTFALL.computeIfAbsent(server.getUUID(), ignored -> new Sent());
            if (text.equals(last.text) && now - last.tick < REPEAT_TICKS) return;
            last.text = text;
            last.tick = now;
        }
        player.sendSystemMessage(report);
    }

    public static boolean fungible(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty();
    }

    private static long available(ResourceAccount account, List<ItemStack> items, int[] debits, ResourceLocation requirement) {
        long amount = 0;
        for (ResourceLocation item : MaterialSubstitutes.accepted(requirement)) {
            amount = Math.addExact(amount, availableExact(account, items, debits, item));
        }
        return amount;
    }

    private static long availableExact(ResourceAccount account, List<ItemStack> items, int[] debits, ResourceLocation item) {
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
                                    ResourceLocation requirement, long amount) {
        if (available(account, items, debits, requirement) < amount) return false;
        long owed = amount;
        for (ResourceLocation item : MaterialSubstitutes.accepted(requirement)) {
            if (owed <= 0) break;
            long fromAccount = Math.min(account.count(item), owed);
            if (fromAccount > 0) account.pay(Map.of(item, fromAccount));
            owed -= fromAccount;
            for (int i = 0; i < items.size() && owed > 0; i++) {
                ItemStack stack = items.get(i);
                if (fungible(stack) && item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    int take = (int) Math.min(owed, stack.getCount() - debits[i]);
                    debits[i] += take;
                    owed -= take;
                }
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
