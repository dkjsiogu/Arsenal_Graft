package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 按实际维度所有可能生物群系的原版怪物生成表汇总镇守单位，数据包名单作为兜底与模组生物追加。 */
public final class ConquestEnemyPool {
    private ConquestEnemyPool() {}

    public static List<EntityType<?>> forBattle(ServerLevel level, ResourceLocation dimension,
                                                 ConquestDimensions.Profile profile) {
        Set<EntityType<?>> result = new LinkedHashSet<>();
        try {
            level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
                    .map(holder -> holder.value().getMobSettings())
                    .flatMap(settings -> settings.getMobs(MobCategory.MONSTER).unwrap().stream())
                    .map(spawner -> spawner.type)
                    .filter(type -> type.getCategory() == MobCategory.MONSTER)
                    .filter(type -> BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals("minecraft"))
                    .forEach(result::add);
        } catch (RuntimeException error) {
            ArsenalGraft.LOGGER.warn("[conquest] 无法读取 {} 的生物生成表，退回数据包名单", dimension, error);
        }
        if (profile != null) {
            profile.enemies().stream().filter(BuiltInRegistries.ENTITY_TYPE::containsKey)
                    .map(BuiltInRegistries.ENTITY_TYPE::get).forEach(result::add);
        }
        Set<EntityType<?>> lost = lost(level, dimension);
        boolean raining = level.isRaining();
        List<EntityType<?>> pool = result.stream()
                .filter(type -> !lost.contains(type))
                .filter(type -> !raining || type != EntityType.ENDERMAN)
                .sorted(Comparator.comparing(type -> BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()))
                .toList();
        ArsenalGraft.LOGGER.info("[conquest] {} 镇守单位池：{} 种", dimension, pool.size());
        return pool;
    }

    private static Set<EntityType<?>> lost(ServerLevel level, ResourceLocation dimension) {
        Set<EntityType<?>> lost = new LinkedHashSet<>();
        ConquestSavedData.get(level.getServer()).dimension(dimension).lossRecords().values().forEach(record ->
                record.getList("Entities", Tag.TAG_STRING).forEach(value -> {
                    ResourceLocation id = ResourceLocation.tryParse(value.getAsString());
                    if (id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
                        lost.add(BuiltInRegistries.ENTITY_TYPE.get(id));
                    }
                }));
        return lost;
    }
}
