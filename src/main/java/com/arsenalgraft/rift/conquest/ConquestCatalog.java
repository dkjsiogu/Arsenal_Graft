package com.arsenalgraft.rift.conquest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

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
                List<String> losses = new ArrayList<>();
                if (row.has("lost_with")) row.getAsJsonArray("lost_with").forEach(value -> losses.add(value.getAsString()));
                sources.add(new Source(ResourceLocation.parse(row.get("dimension").getAsString()),
                        ResourceLocation.parse(row.get("resource").getAsString()),
                        Category.valueOf(row.get("category").getAsString().toUpperCase(java.util.Locale.ROOT)),
                        row.get("stage").getAsInt(), List.copyOf(losses),
                        row.has("weight_numerator") ? row.get("weight_numerator").getAsInt() : 1,
                        row.has("weight_denominator") ? row.get("weight_denominator").getAsInt() : 1,
                        row.get("origin").getAsString(), row.has("species") ? row.get("species").getAsString() : ""));
            }
            return List.copyOf(sources);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read conquest sources", e);
        }
    }

    public record Source(ResourceLocation dimension, ResourceLocation resource, Category category, int stage,
                         List<String> lostWith, int numerator, int denominator, String origin, String species) {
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
