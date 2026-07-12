package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.ArmConfig;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * HeterograftComponent - 异质移植组件
 *
 * 实现三头六臂的概念：
 * - 支持多条手臂，每条手臂可配置不同的握持类型
 * - 主动武器臂参与攻击
 * - 虚握臂触发被动效果（如巨人独眼）
 * - 施法臂用于法术聚焦
 *
 * 名字含义：异质移植（Heterograft）指来自不同物种的移植物，
 * 暗示这些机械臂是"非人"的异质增强
 */
public class HeterograftComponent extends BaseComponent {

    public static final String TYPE = "heterograft";

    /** 臂配置列表 */
    private final List<ArmConfig> armConfigs = new ArrayList<>();

    /** 存储的物品 */
    private NonNullList<ItemStack> items;

    /** 总槽位数 */
    private int totalSlots;

    public HeterograftComponent() {
        this(4); // 默认4条臂
    }

    public HeterograftComponent(int slots) {
        this.totalSlots = slots;
        this.items = NonNullList.withSize(slots, ItemStack.EMPTY);

        // 默认配置：2个主动武器臂 + 2个虚握臂
        addDefaultArmConfigs();
    }

    /**
     * 自定义配置构造函数
     */
    public HeterograftComponent(List<ArmConfig> configs) {
        this(calculateSlotCount(configs), configs);
    }

    public HeterograftComponent(int slots, List<ArmConfig> configs) {
        this.totalSlots = Math.max(1, Math.max(slots, calculateSlotCount(configs)));
        this.items = NonNullList.withSize(totalSlots, ItemStack.EMPTY);
        this.armConfigs.addAll(configs);
        fillMissingArmConfigs();
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    // ==================== 臂配置管理 ====================

    /**
     * 设置臂的握持类型
     */
    public void setArmGripType(int slot, GripType gripType) {
        int index = armConfigIndex(slot);
        if (index >= 0) {
            ArmConfig old = armConfigs.get(index);
            armConfigs.set(index, new ArmConfig(slot, gripType, old.itemFilter()));
        }
    }

    /**
     * 获取臂的握持类型
     */
    public GripType getArmGripType(int slot) {
        ArmConfig config = armConfigForSlot(slot);
        if (config != null) {
            return config.gripType();
        }
        return GripType.WEAPON_ACTIVE;
    }

    /**
     * 获取所有臂配置
     */
    public List<ArmConfig> getArmConfigs() {
        return new ArrayList<>(armConfigs);
    }

    // ==================== 分类获取 ====================

    /**
     * 获取所有主动武器（参与攻击的）
     */
    @Nonnull
    public List<ItemStack> getActiveWeapons() {
        return collectItems(GripType::canAttack);
    }

    /**
     * 获取所有被动握持物品（触发 inventoryTick 的）
     */
    @Nonnull
    public List<ItemStack> getPassiveItems() {
        return collectItems(GripType::triggersPassive);
    }

    /**
     * 获取所有施法聚焦物品
     */
    @Nonnull
    public List<ItemStack> getCastingFocusItems() {
        return collectItems(GripType::canCast);
    }

    /**
     * 按握持类型谓词收集非空物品（三类分拣的公共实现，避免重复遍历逻辑）。
     */
    @Nonnull
    private List<ItemStack> collectItems(Predicate<GripType> gripMatches) {
        List<ItemStack> result = new ArrayList<>();
        for (ArmConfig config : armConfigs) {
            if (isValidSlot(config.slotIndex()) && gripMatches.test(config.gripType())) {
                ItemStack item = items.get(config.slotIndex());
                if (!item.isEmpty()) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * 获取带配置信息的物品列表
     */
    @Nonnull
    public List<HeldItemInfo> getAllHeldItems() {
        List<HeldItemInfo> result = new ArrayList<>();
        for (ArmConfig config : armConfigs) {
            if (!isValidSlot(config.slotIndex())) {
                continue;
            }
            ItemStack item = items.get(config.slotIndex());
            if (!item.isEmpty()) {
                result.add(new HeldItemInfo(item, config.slotIndex(), config.gripType()));
            }
        }
        return result;
    }

    /**
     * 握持物品信息
     */
    public record HeldItemInfo(ItemStack item, int slotIndex, GripType gripType) {}

    // ==================== 物品操作 ====================

    public int getTotalSlots() {
        return totalSlots;
    }

    @Nonnull
    public ItemStack getItem(int slot) {
        if (slot < 0 || slot >= totalSlots) {
            return ItemStack.EMPTY;
        }
        return items.get(slot);
    }

    /**
     * 设置槽位物品（检查对应臂的过滤器）
     */
    public boolean setItem(int slot, @Nonnull ItemStack stack) {
        if (slot < 0 || slot >= totalSlots) {
            return false;
        }

        // 空物品总是允许
        if (stack.isEmpty()) {
            items.set(slot, ItemStack.EMPTY);
            return true;
        }

        // 检查该臂的物品过滤器
        ArmConfig config = armConfigForSlot(slot);
        if (config != null) {
            SlotFilter filter = config.itemFilter();
            if (!filter.accepts(stack)) {
                return false;
            }
        }

        items.set(slot, stack);
        return true;
    }

    @Nonnull
    public NonNullList<ItemStack> getItems() {
        return items;
    }

    // ==================== 生命周期 ====================

    @Override
    public void tick(@Nonnull Player player) {
        if (!isActive()) return;

        // 触发被动物品的 inventoryTick
        // 模拟它们被"握持"在手中
        for (ArmConfig config : armConfigs) {
            if (isValidSlot(config.slotIndex()) && config.gripType().triggersPassive()) {
                ItemStack item = items.get(config.slotIndex());
                if (!item.isEmpty()) {
                    // 调用物品的 inventoryTick，模拟被选中状态
                    item.inventoryTick(player.level(), player, config.slotIndex(), true);
                }
            }
        }
    }

    @Override
    public void onUninstall(@Nonnull Player player) {
        if (!player.level().isClientSide) {
            // 掉落所有物品
            for (int i = 0; i < totalSlots; i++) {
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
        // 停用保留握持物品:内容随组件 NBT 持久化,重新激活后原样可用。
    }

    // ==================== NBT 序列化 ====================

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putInt("TotalSlots", totalSlots);

        // 保存臂配置
        ListTag configList = new ListTag();
        for (ArmConfig config : armConfigs) {
            configList.add(config.save());
        }
        tag.put("ArmConfigs", configList);

        // 保存物品
        ListTag itemList = new ListTag();
        for (int i = 0; i < totalSlots; i++) {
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
        totalSlots = tag.getInt("TotalSlots");
        if (totalSlots <= 0) totalSlots = 4;

        // 加载臂配置
        armConfigs.clear();
        if (tag.contains("ArmConfigs", Tag.TAG_LIST)) {
            ListTag configList = tag.getList("ArmConfigs", Tag.TAG_COMPOUND);
            for (int i = 0; i < configList.size(); i++) {
                armConfigs.add(ArmConfig.load(configList.getCompound(i)));
            }
        }

        // 如果配置为空，使用默认配置
        if (armConfigs.isEmpty()) {
            addDefaultArmConfigs();
        } else {
            totalSlots = Math.max(totalSlots, calculateSlotCount(armConfigs));
            fillMissingArmConfigs();
        }

        items = NonNullList.withSize(totalSlots, ItemStack.EMPTY);

        // 加载物品
        ListTag itemList = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < itemList.size(); i++) {
            CompoundTag itemTag = itemList.getCompound(i);
            int slot = itemTag.getInt("Slot");
            if (slot >= 0 && slot < totalSlots) {
                items.set(slot, ItemStack.parse(provider, itemTag).orElse(ItemStack.EMPTY));
            }
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        HeterograftComponent copy = new HeterograftComponent(totalSlots);
        copy.active = this.active;
        copy.armConfigs.clear();
        copy.armConfigs.addAll(this.armConfigs);
        // 物品不复制，新实例从空开始
        return copy;
    }

    // ==================== 便捷构建方法 ====================

    /**
     * 创建标准的三头六臂配置
     * 6条臂：2个主动武器 + 2个虚握 + 2个施法
     */
    public static HeterograftComponent createSixArms() {
        List<ArmConfig> configs = List.of(
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(1, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(2, GripType.PHANTOM_GRIP, SlotFilter.ANY),
                new ArmConfig(3, GripType.PHANTOM_GRIP, SlotFilter.ANY),
                new ArmConfig(4, GripType.CASTING_FOCUS, SlotFilter.ANY),
                new ArmConfig(5, GripType.CASTING_FOCUS, SlotFilter.ANY)
        );
        return new HeterograftComponent(configs);
    }

    /**
     * 创建纯战斗配置
     * 4条臂：全部主动武器
     */
    public static HeterograftComponent createCombatArms() {
        List<ArmConfig> configs = List.of(
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(1, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(2, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(3, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON)
        );
        return new HeterograftComponent(configs);
    }

    /**
     * 创建混合配置
     * 4条臂：2个主动武器 + 1个虚握 + 1个施法
     */
    public static HeterograftComponent createHybridArms() {
        List<ArmConfig> configs = List.of(
                new ArmConfig(0, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(1, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON),
                new ArmConfig(2, GripType.PHANTOM_GRIP, SlotFilter.ANY),
                new ArmConfig(3, GripType.CASTING_FOCUS, SlotFilter.ANY)
        );
        return new HeterograftComponent(configs);
    }

    private static int calculateSlotCount(List<ArmConfig> configs) {
        int maxSlot = -1;
        for (ArmConfig config : configs) {
            maxSlot = Math.max(maxSlot, config.slotIndex());
        }
        return maxSlot >= 0 ? maxSlot + 1 : 4;
    }

    private void fillMissingArmConfigs() {
        for (int slot = 0; slot < totalSlots; slot++) {
            if (armConfigForSlot(slot) == null) {
                armConfigs.add(new ArmConfig(slot, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON));
            }
        }
    }

    private void addDefaultArmConfigs() {
        for (int i = 0; i < totalSlots; i++) {
            if (i < totalSlots / 2) {
                armConfigs.add(new ArmConfig(i, GripType.WEAPON_ACTIVE, SlotFilter.WEAPON));
            } else {
                armConfigs.add(new ArmConfig(i, GripType.PHANTOM_GRIP, SlotFilter.ANY));
            }
        }
    }

    @Nullable
    private ArmConfig armConfigForSlot(int slot) {
        int index = armConfigIndex(slot);
        return index >= 0 ? armConfigs.get(index) : null;
    }

    private int armConfigIndex(int slot) {
        for (int i = 0; i < armConfigs.size(); i++) {
            if (armConfigs.get(i).slotIndex() == slot) {
                return i;
            }
        }
        return -1;
    }

    private boolean isValidSlot(int slot) {
        return slot >= 0 && slot < totalSlots;
    }
}
