package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** 返回锚点记录实际世界身份，休眠或权限撤回不会清空原来的出发地。 */
public record RealmArrival(ResourceLocation dimension, BlockPos feet) {
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", dimension.toString()); tag.putLong("Feet", feet.asLong());
        return tag;
    }
    public static RealmArrival load(CompoundTag tag) {
        return new RealmArrival(ResourceLocation.parse(tag.getString("Dimension")), BlockPos.of(tag.getLong("Feet")));
    }
}
