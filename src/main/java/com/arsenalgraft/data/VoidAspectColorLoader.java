package com.arsenalgraft.data;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class VoidAspectColorLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new Gson();
    private static final Map<ResourceLocation, Color> COLORS = new ConcurrentHashMap<>();
    private static final Color FALLBACK = new Color(200, 200, 255);

    public record Color(int red, int green, int blue) {
        public float rf() {
            return red / 255.0f;
        }

        public float gf() {
            return green / 255.0f;
        }

        public float bf() {
            return blue / 255.0f;
        }
    }

    public VoidAspectColorLoader() {
        super(GSON, "void_aspect");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        COLORS.clear();
        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            JsonObject root = entry.getValue().getAsJsonObject();
            if (!root.has("school_colors")) {
                continue;
            }
            JsonObject colors = root.getAsJsonObject("school_colors");
            for (Map.Entry<String, JsonElement> colorEntry : colors.entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(colorEntry.getKey());
                Color color = parseColor(colorEntry.getValue());
                if (id != null && color != null) {
                    COLORS.put(id, color);
                }
            }
        }
        ArsenalGraft.LOGGER.info("VoidAspect 颜色映射加载完成: {} 项", COLORS.size());
    }

    public static Color colorFor(@Nullable ResourceLocation schoolId, @Nullable ResourceLocation spellId) {
        if (schoolId != null) {
            Color color = COLORS.get(schoolId);
            if (color != null) {
                return color;
            }
        }
        if (spellId != null) {
            Color color = COLORS.get(ResourceLocation.fromNamespaceAndPath(spellId.getNamespace(), "default"));
            if (color != null) {
                return color;
            }
        }
        return COLORS.getOrDefault(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "default"), FALLBACK);
    }

    @Nullable
    private static Color parseColor(JsonElement element) {
        if (!element.isJsonArray()) {
            return null;
        }
        JsonArray array = element.getAsJsonArray();
        if (array.size() < 3) {
            return null;
        }
        return new Color(clamp(array.get(0).getAsInt()), clamp(array.get(1).getAsInt()),
                clamp(array.get(2).getAsInt()));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
