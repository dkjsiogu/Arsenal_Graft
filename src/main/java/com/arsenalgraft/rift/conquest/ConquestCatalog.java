package com.arsenalgraft.rift.conquest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 明确来源的产物目录；加工选择共用原料余额，不增加生产源。 */
public final class ConquestCatalog {
    private static final List<Source> SOURCES = readSources();
    private static final Map<ResourceLocation, List<Source>> BY_DIMENSION = SOURCES.stream()
            .collect(java.util.stream.Collectors.groupingBy(Source::dimension));

    private ConquestCatalog() {}

    public static List<Source> sources(ResourceLocation dimension) {
        return BY_DIMENSION.getOrDefault(dimension, List.of());
    }

    public static List<Source> sources() {
        return SOURCES;
    }

    public static JsonElement readData(String name) {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ConquestCatalog.class.getResourceAsStream(
                "/data/arsenalgraft/conquest/" + name + ".json")), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read conquest data: " + name, e);
        }
    }

    private static List<Source> readSources() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(ConquestCatalog.class.getResourceAsStream(
                "/data/arsenalgraft/conquest/sources.json")), StandardCharsets.UTF_8)) {
            List<Source> sources = new ArrayList<>();
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                JsonObject row = element.getAsJsonObject();
                sources.add(parseSource(row, ResourceLocation.parse(row.get("dimension").getAsString())));
            }
            return List.copyOf(sources);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read conquest sources", e);
        }
    }

    public static Source parseSource(JsonObject row, ResourceLocation dimension) {
        List<String> losses = new ArrayList<>();
        if (row.has("lost_with")) row.getAsJsonArray("lost_with").forEach(value -> losses.add(value.getAsString()));
        int stage = row.get("stage").getAsInt();
        int numerator = row.has("weight_numerator") ? row.get("weight_numerator").getAsInt() : 1;
        int denominator = row.has("weight_denominator") ? row.get("weight_denominator").getAsInt() : 1;
        if (stage < 1 || stage > 6 || numerator <= 0 || denominator <= 0)
            throw new IllegalArgumentException("无效的来源阶段或转换比例: " + dimension);
        return new Source(dimension, ResourceLocation.parse(row.get("resource").getAsString()),
                Category.valueOf(row.get("category").getAsString().toUpperCase(java.util.Locale.ROOT)),
                stage, List.copyOf(losses), numerator, denominator, row.get("origin").getAsString(),
                row.has("species") ? row.get("species").getAsString() : "");
    }

    public record Source(ResourceLocation dimension, ResourceLocation resource, Category category, int stage,
                         List<String> lostWith, int numerator, int denominator, String origin, String species) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension.toString()); tag.putString("Resource", resource.toString());
            tag.putString("Category", category.name()); tag.putInt("Stage", stage);
            tag.putInt("Numerator", numerator); tag.putInt("Denominator", denominator);
            tag.putString("Origin", origin); tag.putString("Species", species);
            ListTag losses = new ListTag();
            lostWith.forEach(value -> losses.add(StringTag.valueOf(value)));
            tag.put("LostWith", losses);
            return tag;
        }

        public static Source load(CompoundTag tag) {
            return new Source(ResourceLocation.parse(tag.getString("Dimension")), ResourceLocation.parse(tag.getString("Resource")),
                    Category.valueOf(tag.getString("Category")), tag.getInt("Stage"),
                    tag.getList("LostWith", Tag.TAG_STRING).stream().map(Tag::getAsString).toList(),
                    tag.getInt("Numerator"), tag.getInt("Denominator"), tag.getString("Origin"), tag.getString("Species"));
        }

        public long rateEighths(int unlockedStage, Set<String> losses) {
            if (unlockedStage < stage || lostWith.stream().anyMatch(losses::contains)) return 0;
            return category.effectiveRateEighths(unlockedStage);
        }

        public boolean living() { return category == Category.LIVING || category == Category.BOSS; }
    }

    public enum Category {
        BULK(4096, 1), COMMON(256, 1), ORGANIC(1024, 2), UNCOMMON(256, 2),
        RARE(128, 3), TREASURE(8, 3), SINGULAR(1, 5),
        LIVING(8, 6), BOSS(0, 6), SPECIAL(512, 6), FLUID(8192, 6);

        private final long firstRate;
        private final int firstStage;

        Category(long firstRate, int firstStage) {
            this.firstRate = firstRate;
            this.firstStage = firstStage;
        }

        /** 以每分钟的八分之一份为单位，避免稀有物品的向上取整。 */
        public long rateEighths(int stage) {
            if (stage < firstStage) return 0;
            return firstRate << (3 * (Math.min(stage, 6) - firstStage));
        }

        public int timeDivisor() {
            return this == BOSS ? 60 : 1;
        }

        public long effectiveRateEighths(int stage) {
            return this == BOSS && stage >= 6 ? 8 : rateEighths(stage);
        }
    }
}
