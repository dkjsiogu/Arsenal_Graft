package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * InventoryComponent - 物品栏组件
 *
 * 为改造提供额外的物品存储空间
 */
public class InventoryComponent extends BaseComponent {

    public static final String TYPE = "inventory";
    public static final int MAX_SLOT_COUNT = 54;

    /** 物品栏内容 */
    private NonNullList<ItemStack> items;

    /** 槽位数量 */
    private int slotCount;

    /** 槽位类型 */
    private SlotType slotType;

    /** 物品过滤器 */
    private SlotFilter slotFilter;

    public InventoryComponent(int slotCount, SlotType slotType, SlotFilter slotFilter) {
        this.slotCount = clampSlotCount(slotCount);
        this.slotType = slotType;
        this.slotFilter = slotFilter;
        this.items = NonNullList.withSize(this.slotCount, ItemStack.EMPTY);
    }

    public InventoryComponent(int slotCount, SlotType slotType) {
        this(slotCount, slotType, SlotFilter.ANY);
    }

    /**
     * 默认构造函数（用于组件工厂）
     */
    public InventoryComponent() {
        this(9, SlotType.INTERNAL, SlotFilter.ANY);
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    // ==================== 物品操作 ====================

    public int getSlotCount() {
        return slotCount;
    }

    public SlotType getSlotType() {
        return slotType;
    }

    public SlotFilter getSlotFilter() {
        return slotFilter;
    }

    public void applyTemplateShape(@Nonnull InventoryComponent template) {
        slotType = template.slotType;
        slotFilter = template.slotFilter;
        ensureSlotCountAtLeast(template.slotCount);
    }

    public void ensureSlotCountAtLeast(int minSlotCount) {
        int target = clampSlotCount(minSlotCount);
        if (target <= slotCount) {
            return;
        }
        NonNullList<ItemStack> resized = NonNullList.withSize(target, ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) {
            resized.set(i, items.get(i));
        }
        items = resized;
        slotCount = target;
    }

    /**
     * 检查物品是否可以放入此物品栏
     */
    public boolean isItemValid(@Nonnull ItemStack stack) {
        return slotFilter.accepts(stack);
    }

    @Nonnull
    public ItemStack getItem(int slot) {
        if (slot < 0 || slot >= slotCount) {
            return ItemStack.EMPTY;
        }
        return items.get(slot);
    }

    /**
     * 设置槽位物品（会检查过滤器）
     * @return 是否设置成功
     */
    public boolean setItem(int slot, @Nonnull ItemStack stack) {
        if (slot < 0 || slot >= slotCount) {
            return false;
        }
        // 空物品总是允许（用于清空槽位）
        if (stack.isEmpty() || isItemValid(stack)) {
            items.set(slot, stack);
            return true;
        }
        return false;
    }

    /**
     * 强制设置槽位物品（不检查过滤器，用于加载NBT）
     */
    public void setItemUnchecked(int slot, @Nonnull ItemStack stack) {
        if (slot >= 0 && slot < slotCount) {
            items.set(slot, stack);
        }
    }

    @Nonnull
    public NonNullList<ItemStack> getItems() {
        return items;
    }

    public void clear() {
        for (int i = 0; i < slotCount; i++) {
            items.set(i, ItemStack.EMPTY);
        }
    }

    public boolean isEmpty() {
        for (ItemStack item : items) {
            if (!item.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onUninstall(@Nonnull Player player) {
        if (!player.level().isClientSide) {
            for (int i = 0; i < slotCount; i++) {
                ItemStack stack = items.get(i);
                if (!stack.isEmpty()) {
                    player.drop(stack, true);
                    items.set(i, ItemStack.EMPTY);
                }
            }
        }
    }

    @Override
    public void onDeactivate(@Nonnull Player player) {
        // 停用保留物品:内容随组件 NBT 持久化,重新激活后原样可用。
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putInt("SlotCount", slotCount);
        tag.putString("SlotType", slotType.getId());
        tag.putString("SlotFilter", slotFilter.getId());

        ListTag itemList = new ListTag();
        for (int i = 0; i < slotCount; i++) {
            ItemStack stack = items.get(i);
            if (!stack.isEmpty()) {
                CompoundTag itemTag = new CompoundTag();
                itemTag.putInt("Slot", i);
                itemList.add(stack.save(provider, itemTag));
            }
        }
        tag.put("Items", itemList);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        int count = tag.getInt("SlotCount");
        if (count > 0) {
            slotCount = clampSlotCount(count);
            items = NonNullList.withSize(slotCount, ItemStack.EMPTY);
        }
        if (tag.contains("SlotType")) {
            slotType = SlotType.fromId(tag.getString("SlotType"));
        }
        if (tag.contains("SlotFilter")) {
            slotFilter = SlotFilter.fromId(tag.getString("SlotFilter"));
        }

        ListTag itemList = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < itemList.size(); i++) {
            CompoundTag itemTag = itemList.getCompound(i);
            int slot = itemTag.getInt("Slot");
            if (slot >= 0 && slot < items.size()) {
                // 使用 unchecked 方法，因为加载时物品已经在那里了
                setItemUnchecked(slot, ItemStack.parse(provider, itemTag).orElse(ItemStack.EMPTY));
            }
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        InventoryComponent copy = new InventoryComponent(slotCount, slotType, slotFilter);
        copy.active = this.active;
        return copy;
    }

    private static int clampSlotCount(int count) {
        return Math.max(1, Math.min(MAX_SLOT_COUNT, count));
    }
}
