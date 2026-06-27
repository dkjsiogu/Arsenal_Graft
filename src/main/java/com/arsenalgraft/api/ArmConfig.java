package com.arsenalgraft.api;

import net.minecraft.nbt.CompoundTag;

/**
 * 单条异质臂的配置。
 *
 * 描述某个槽位的握持类型与物品过滤规则,是数据模板(JSON)、配置菜单与
 * {@code HeterograftComponent} 三者之间共享的数据契约,故置于 api 包。
 *
 * @param slotIndex  槽位索引
 * @param gripType   握持类型
 * @param itemFilter 物品过滤器
 */
public record ArmConfig(
        int slotIndex,
        GripType gripType,
        SlotFilter itemFilter
) {
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Slot", slotIndex);
        tag.putString("GripType", gripType.getId());
        tag.putString("ItemFilter", itemFilter.getId());
        return tag;
    }

    public static ArmConfig load(CompoundTag tag) {
        return new ArmConfig(
                tag.getInt("Slot"),
                GripType.fromId(tag.getString("GripType")),
                SlotFilter.fromId(tag.getString("ItemFilter"))
        );
    }
}
