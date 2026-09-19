package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 数据包为来源维度提供明确的征服目录；实际世界的进度仍使用独立维度键。 */
public final class ConquestDimensions extends SimpleJsonResourceReloadListener {
    private static Map<ResourceLocation, Profile> profiles = defaults();
    private static int revision;

    public ConquestDimensions() { super(new Gson(), "conquest/dimensions"); }
    public static Profile get(ResourceLocation source) { return profiles.get(source); }
    public static Collection<Profile> all() { return List.copyOf(profiles.values()); }
    public static int revision() { return revision; }

    @Override protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Profile> next = new LinkedHashMap<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            JsonObject row = entry.getValue().getAsJsonObject();
            if (row.has("requires") && !ModList.get().isLoaded(row.get("requires").getAsString())) return;
            Profile profile = parse(row);
            if (next.putIfAbsent(profile.source(), profile) != null)
                throw new IllegalArgumentException("来源维度重复配置: " + profile.source());
        });
        profiles = Map.copyOf(next);
        revision++;
        ArsenalGraft.LOGGER.info("[conquest] 已加载 {} 个来源维度配置", profiles.size());
    }

    private static Map<ResourceLocation, Profile> defaults() {
        Map<ResourceLocation, Profile> result = new LinkedHashMap<>();
        for (String name : List.of("overworld", "the_nether", "the_end")) {
            Profile profile = parse(ConquestCatalog.readData("dimensions/" + name).getAsJsonObject());
            result.put(profile.source(), profile);
        }
        return Map.copyOf(result);
    }

    public static Profile parse(JsonObject row) {
        ResourceLocation source = ResourceLocation.parse(row.get("dimension").getAsString());
        List<ResourceLocation> enemies = new ArrayList<>();
        row.getAsJsonArray("enemies").forEach(value -> enemies.add(ResourceLocation.parse(value.getAsString())));
        if (enemies.isEmpty()) throw new IllegalArgumentException("镇守实体目录不能为空: " + source);
        List<ConquestCatalog.Source> sources = new ArrayList<>();
        if (row.has("sources")) row.getAsJsonArray("sources").forEach(value ->
                sources.add(ConquestCatalog.parseSource(value.getAsJsonObject(), source)));
        else sources.addAll(ConquestCatalog.sources(source));
        if (sources.isEmpty()) throw new IllegalArgumentException("维度资源目录不能为空: " + source);
        if (sources.stream().distinct().count() != sources.size())
            throw new IllegalArgumentException("维度资源目录存在重复来源: " + source);
        Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
        row.getAsJsonObject("seed_cost").entrySet().forEach(entry -> {
            long cost = entry.getValue().getAsLong();
            if (cost <= 0) throw new IllegalArgumentException("界种成本必须为正数");
            costs.put(ResourceLocation.parse(entry.getKey()), cost);
        });
        if (costs.isEmpty()) throw new IllegalArgumentException("界种成本不能为空");
        double difficulty = row.get("difficulty").getAsDouble();
        if (!Double.isFinite(difficulty) || difficulty <= 0) throw new IllegalArgumentException("镇守强度必须为正数");
        return new Profile(source, row.get("name_key").getAsString(), row.get("manifestation").getAsBoolean(),
                difficulty, List.copyOf(enemies), List.copyOf(sources), Map.copyOf(costs));
    }

    public record Profile(ResourceLocation source, String nameKey, boolean manifestation, double difficulty,
                          List<ResourceLocation> enemies, List<ConquestCatalog.Source> sources,
                          Map<ResourceLocation, Long> seedCost) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Source", source.toString()); tag.putString("Name", nameKey);
            tag.putBoolean("Manifestation", manifestation); tag.putDouble("Difficulty", difficulty);
            ListTag mobs = new ListTag(), resources = new ListTag();
            enemies.forEach(id -> mobs.add(StringTag.valueOf(id.toString())));
            sources.forEach(value -> resources.add(value.save()));
            tag.put("Enemies", mobs); tag.put("Sources", resources);
            CompoundTag costs = new CompoundTag();
            seedCost.forEach((id, count) -> costs.putLong(id.toString(), count));
            tag.put("SeedCost", costs);
            return tag;
        }

        public static Profile load(CompoundTag tag) {
            ResourceLocation source = ResourceLocation.parse(tag.getString("Source"));
            List<ResourceLocation> enemies = tag.getList("Enemies", Tag.TAG_STRING).stream()
                    .map(value -> ResourceLocation.parse(value.getAsString())).toList();
            List<ConquestCatalog.Source> sources = tag.getList("Sources", Tag.TAG_COMPOUND).stream()
                    .map(value -> ConquestCatalog.Source.load((CompoundTag) value)).toList();
            Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
            CompoundTag price = tag.getCompound("SeedCost");
            price.getAllKeys().forEach(id -> costs.put(ResourceLocation.parse(id), price.getLong(id)));
            return new Profile(source, tag.getString("Name"), tag.getBoolean("Manifestation"),
                    tag.getDouble("Difficulty"), enemies, sources, Map.copyOf(costs));
        }
    }
}
