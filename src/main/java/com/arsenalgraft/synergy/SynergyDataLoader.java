package com.arsenalgraft.synergy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 协同规则数据加载器:读 data/arsenalgraft/arsenal_synergies/synergies.json,
 * 填充 {@link SynergyRegistry}。服务端效果与客户端 UI 各注册一份。
 */
public final class SynergyDataLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();

    public SynergyDataLoader() {
        super(GSON, "arsenal_synergies");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, SynergyRule> rules = new LinkedHashMap<>();
        for (var entry : data.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            JsonObject object = entry.getValue().getAsJsonObject();
            if (object.has("requires") && object.get("requires").isJsonArray()) {
                // 单规则文件:id 取文件路径末段(去目录与 .json),避免 id 含路径/扩展名。
                String path = entry.getKey().getPath();
                int slash = path.lastIndexOf('/');
                String name = (slash >= 0 ? path.substring(slash + 1) : path)
                        .replace(".json", "");
                ResourceLocation singleId = ResourceLocation.fromNamespaceAndPath(
                        entry.getKey().getNamespace(), name);
                SynergyRule rule = parseRule(singleId, object);
                if (rule != null) {
                    rules.put(rule.id(), rule);
                }
            } else {
                for (String key : object.keySet()) {
                    JsonElement element = object.get(key);
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath(
                            entry.getKey().getNamespace(), key);
                    SynergyRule rule = parseRule(id, element.getAsJsonObject());
                    if (rule != null) {
                        rules.put(rule.id(), rule);
                    }
                }
            }
        }
        SynergyRegistry.accept(rules);
    }

    /** 程序化加载入口：直接喂"资源位置 → JSON 文件"，填充注册表（测试/数据包注入用）。 */
    public static void loadData(Map<ResourceLocation, JsonElement> data) {
        new SynergyDataLoader().apply(data, null, null);
    }

    private static SynergyRule parseRule(ResourceLocation id, JsonObject json) {
        if (!json.has("requires") || !json.get("requires").isJsonArray()) {
            return null;
        }
        List<String> requires = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("requires")) {
            requires.add(element.getAsString());
        }
        // 缺 attribute 的规则在 SynergyBehavior 里会 NPE(ResourceLocation.parse(null)),
        // 与"缺 requires"一样按坏规则跳过。
        if (!json.has("attribute") || json.get("attribute").getAsString().isBlank()) {
            return null;
        }
        String attribute = json.get("attribute").getAsString();
        double amount = json.has("amount") ? json.get("amount").getAsDouble() : 0.0;
        AttributeModifier.Operation operation = json.has("operation")
                ? parseOperation(json.get("operation").getAsString()) : AttributeModifier.Operation.ADD_VALUE;
        String descriptionKey = json.has("descriptionKey")
                ? json.get("descriptionKey").getAsString() : "synergy.arsenalgraft." + id.getPath();
        return new SynergyRule(id, Set.copyOf(requires), attribute, amount, operation, descriptionKey);
    }

    private static AttributeModifier.Operation parseOperation(String name) {
        return switch (name == null ? "" : name.toUpperCase(java.util.Locale.ROOT)) {
            case "ADDITION", "ADD_VALUE" -> AttributeModifier.Operation.ADD_VALUE;
            case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            default -> AttributeModifier.Operation.ADD_VALUE;
        };
    }
}
