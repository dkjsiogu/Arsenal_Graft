package com.arsenalgraft.rift.conquest;

import com.google.gson.JsonElement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 九种已定献祭。执行时冻结目标集合，不随以后数据包变化扩大损失。 */
public record WorldPart(String id, ResourceLocation dimension, String name, ResourceLocation template,
                        Map<ResourceLocation, Long> costs, Set<String> blocks, Set<String> entities,
                        Set<String> products, String reward) {
    public static final Map<String, WorldPart> ALL = load();

    public int minimumLevel() { return id.equals("ancient_debris") ? 5 : 1; }

    public boolean unavailable(Set<String> losses) {
        return losses.contains(id) || id.equals("chorus_growth") && losses.contains("end_stone");
    }

    public CompoundTag frozenTargets() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Part", id);
        tag.putString("Dimension", dimension.toString());
        tag.put("Blocks", strings(blocks));
        tag.put("Entities", strings(entities));
        tag.put("Products", strings(products));
        return tag;
    }

    private static ListTag strings(Iterable<String> values) {
        ListTag tags = new ListTag();
        values.forEach(value -> tags.add(StringTag.valueOf(value)));
        return tags;
    }

    private static Map<String, WorldPart> load() {
        Map<String, WorldPart> all = new LinkedHashMap<>();
        for (JsonElement entry : ConquestCatalog.readData("sacrifices").getAsJsonArray()) {
            var row = entry.getAsJsonObject();
            String id = row.get("id").getAsString();
            Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
            row.getAsJsonObject("cost").entrySet().forEach(cost ->
                    costs.put(ResourceLocation.withDefaultNamespace(cost.getKey()), cost.getValue().getAsLong()));
            Set<String> blocks = new LinkedHashSet<>(), entities = new LinkedHashSet<>();
            row.getAsJsonArray("targets").forEach(value ->
                    (row.get("kind").getAsString().equals("species") ? entities : blocks).add(value.getAsString()));
            // 基底消失也消除依赖它的新生植物，旧库存和已经加工的建筑不追溯删除。
            if (id.equals("end_stone")) blocks.addAll(List.of("minecraft:chorus_plant", "minecraft:chorus_flower"));
            if (id.equals("soul_sand")) blocks.add("minecraft:nether_wart");
            Set<String> products = new LinkedHashSet<>(blocks);
            products.addAll(switch (id) {
                case "diamond_vein" -> List.of("minecraft:diamond");
                case "bovine_life" -> List.of("minecraft:beef", "minecraft:cooked_beef", "minecraft:milk_bucket");
                case "sculk_memory" -> List.of("minecraft:echo_shard");
                case "ancient_debris" -> List.of("minecraft:netherite_scrap", "minecraft:netherite_ingot");
                case "blaze_life" -> List.of("minecraft:blaze_rod", "minecraft:blaze_powder");
                case "end_stone", "chorus_growth" -> List.of("minecraft:chorus_fruit", "minecraft:popped_chorus_fruit");
                case "shulker_life" -> List.of("minecraft:shulker_shell");
                default -> List.of();
            });
            all.put(id, new WorldPart(id, ResourceLocation.withDefaultNamespace(row.get("dimension").getAsString()),
                    row.get("name").getAsString(), ResourceLocation.fromNamespaceAndPath("arsenalgraft", row.get("template").getAsString()),
                    Collections.unmodifiableMap(costs), Collections.unmodifiableSet(blocks),
                    Collections.unmodifiableSet(entities), Collections.unmodifiableSet(products), row.get("reward").getAsString()));
        }
        return java.util.Collections.unmodifiableMap(all);
    }
}
