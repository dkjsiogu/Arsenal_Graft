package com.arsenalgraft.body;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 放大器类目表加载器:读 data/arsenalgraft/arsenal_amplifier_classes/amplifier_classes.json,
 * 填充 {@link AmplifierClassRegistry}。仿 SynergyDataLoader 形态。
 */
public final class AmplifierClassDataLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();

    public AmplifierClassDataLoader() {
        super(GSON, "arsenal_amplifier_classes");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<String, AmplifierClass> classes = new LinkedHashMap<>();
        for (var entry : data.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            AmplifierClass clazz = parseClass(entry.getKey().getPath(), entry.getValue().getAsJsonObject());
            if (clazz != null) {
                classes.put(clazz.id(), clazz);
            }
        }
        if (!classes.isEmpty()) {
            AmplifierClassRegistry.accept(classes);
        }
    }

    /** 程序化加载入口:直接喂"资源位置 → JSON 文件",填充注册表(测试/数据包注入用)。 */
    public static void loadData(Map<ResourceLocation, JsonElement> data) {
        new AmplifierClassDataLoader().apply(data, null, null);
    }

    private static AmplifierClass parseClass(String id, JsonObject json) {
        Set<String> buses = parseStrings(json.get("buses"));
        Set<String> routes = parseStrings(json.get("routes"));
        if (buses.isEmpty() && routes.isEmpty()) {
            return null;
        }
        return new AmplifierClass(id, buses, routes);
    }

    private static Set<String> parseStrings(JsonElement element) {
        Set<String> values = new LinkedHashSet<>();
        if (element == null || !element.isJsonArray()) {
            return values;
        }
        for (JsonElement item : element.getAsJsonArray()) {
            if (item.isJsonPrimitive()) {
                values.add(item.getAsString());
            }
        }
        return values;
    }
}
