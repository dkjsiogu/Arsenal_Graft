package com.arsenalgraft.rift.conquest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.TreeMap;

/** 软清场前方块的完整状态（方块 ID＋属性字符串＋方块实体内容），还原时保留朝向、含水、门的上下半与容器物品；旧存档无属性则回落到默认状态。 */
record SoftReplacedState(ResourceLocation block, Map<String, String> properties, @Nullable CompoundTag contents) {

    private static final String KEY_BLOCK = "Block";
    private static final String KEY_PROPERTIES = "Properties";
    private static final String KEY_CONTENTS = "Contents";

    SoftReplacedState {
        properties = Map.copyOf(new TreeMap<>(properties));
        contents = contents == null ? null : contents.copy();
    }

    SoftReplacedState(ResourceLocation block, Map<String, String> properties) {
        this(block, properties, null);
    }

    SoftReplacedState withContents(CompoundTag stored) {
        return new SoftReplacedState(block, properties, stored);
    }

    static SoftReplacedState of(ResourceLocation block) {
        return new SoftReplacedState(block, Map.of());
    }

    static SoftReplacedState of(BlockState state) {
        Map<String, String> values = new TreeMap<>();
        for (Property<?> property : state.getProperties()) {
            values.put(property.getName(), valueName(state, property));
        }
        return new SoftReplacedState(BuiltInRegistries.BLOCK.getKey(state.getBlock()), values);
    }

    BlockState toState() {
        Block target = BuiltInRegistries.BLOCK.get(block);
        BlockState state = target.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            String raw = properties.get(property.getName());
            if (raw != null) state = withValue(state, property, raw);
        }
        return state;
    }

    CompoundTag saveHeader() {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_BLOCK, block.toString());
        if (!properties.isEmpty()) {
            CompoundTag values = new CompoundTag();
            properties.forEach(values::putString);
            tag.put(KEY_PROPERTIES, values);
        }
        if (contents != null) tag.put(KEY_CONTENTS, contents.copy());
        return tag;
    }

    static SoftReplacedState loadHeader(CompoundTag tag) {
        ResourceLocation block = ResourceLocation.parse(tag.getString(KEY_BLOCK));
        Map<String, String> values = new TreeMap<>();
        if (tag.contains(KEY_PROPERTIES, Tag.TAG_COMPOUND)) {
            CompoundTag stored = tag.getCompound(KEY_PROPERTIES);
            for (String key : stored.getAllKeys()) values.put(key, stored.getString(key));
        }
        return new SoftReplacedState(block, values,
                tag.contains(KEY_CONTENTS, Tag.TAG_COMPOUND) ? tag.getCompound(KEY_CONTENTS) : null);
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static <T extends Comparable<T>> BlockState withValue(BlockState state, Property<T> property, String raw) {
        return property.getValue(raw).map(value -> state.setValue(property, value)).orElse(state);
    }
}
