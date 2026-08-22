package com.arsenalgraft.data;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.component.ComponentFactory;
import com.arsenalgraft.component.IModificationComponent;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 改造数据加载器 - 从 JSON 数据包加载改造模板
 *
 * 数据包路径: data/<namespace>/arsenal_modifications/<name>.json
 */
public class ModificationDataLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public ModificationDataLoader() {
        super(GSON, "arsenal_modifications");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager, ProfilerFiller profiler) {
        ArsenalGraft.LOGGER.info("加载改造数据包...");

        ModificationRegistry.clearAll();

        int loaded = 0;
        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement json = entry.getValue();

            try {
                ModificationTemplate template = parseTemplate(id, json.getAsJsonObject());
                if (template != null) {
                    ModificationRegistry.registerTemplate(template);
                    loaded++;
                    ArsenalGraft.LOGGER.debug("加载改造模板: {}", id);
                }
            } catch (Exception e) {
                ArsenalGraft.LOGGER.error("解析改造模板 {} 失败: {}", id, e.getMessage());
            }
        }

        ArsenalGraft.LOGGER.info("改造数据包加载完成: {} 个模板", loaded);
    }

    /**
     * 解析改造模板 JSON
     *
     * 示例 JSON:
     * {
     *   "displayName": "强化手臂",
     *   "description": "提供额外的攻击力",
     *   "slotType": "HAND",
     *   "maxInstallCount": 2,
     *   "requiresAxiomCore": false,
     *   "components": [
     *     {
     *       "type": "attribute",
     *       "modifiers": {
     *         "minecraft:attack_damage": {
     *           "amount": 2.0,
     *           "operation": "ADDITION"
     *         }
     *       }
     *     }
     *   ]
     * }
     */
    public static ModificationTemplate parseTemplate(ResourceLocation id, JsonObject json) {
        Component displayName = parseText(json, "displayName", "displayNameKey",
                com.arsenalgraft.api.ModificationText.nameKey(id),
                com.arsenalgraft.api.ModificationText.prefersProjectLanguageKey(id));
        Component description = parseText(json, "description", "descriptionKey",
                com.arsenalgraft.api.ModificationText.descriptionKey(id),
                com.arsenalgraft.api.ModificationText.prefersProjectLanguageKey(id));
        SlotType slotType = SlotType.fromId(json.get("slotType").getAsString());
        int maxInstallCount = json.has("maxInstallCount") ? json.get("maxInstallCount").getAsInt() : 1;
        int chipCost = json.has("chipCost") ? json.get("chipCost").getAsInt() : 1;
        List<TemplateRequirement> requirements = parseRequirements(json);
        boolean requiresAxiomCore = json.has("requiresAxiomCore") && json.get("requiresAxiomCore").getAsBoolean();
        List<String> requiredMods = parseRequiredMods(json, requiresAxiomCore);

        ModificationTemplate.Builder builder = ModificationTemplate.builder(id)
                .displayName(displayName)
                .description(description)
                .slotType(slotType)
                .maxInstallCount(maxInstallCount)
                .chipCost(chipCost)
                .requirements(requirements)
                .requiresAxiomCore(requiresAxiomCore)
                .requiresMods(requiredMods)
                .bodyProfile(parseBodyProfile(json))
                .tags(parseTags(json))
                .expandsSlotAll(parseExpandsSlots(json))
                .rules(com.arsenalgraft.rule.RuleParser.parseRules(id, json))
                .levelable(com.arsenalgraft.api.LevelableSpec.fromJson(
                        json.has("levelable") && json.get("levelable").isJsonObject()
                                ? json.getAsJsonObject("levelable") : null));

        // 解析组件
        if (json.has("components")) {
            JsonArray components = json.getAsJsonArray("components");
            for (JsonElement element : components) {
                IModificationComponent component = parseComponent(element.getAsJsonObject());
                if (component != null) {
                    builder.addComponent(component);
                }
            }
        }

        return builder.build();
    }

    /**
     * 解析组件 JSON
     */
    private static IModificationComponent parseComponent(JsonObject json) {
        String type = json.get("type").getAsString();
        return ComponentFactory.createFromJson(type, json);
    }

    private static ModificationBodyProfile parseBodyProfile(JsonObject json) {
        if (!json.has("body") || !json.get("body").isJsonObject()) {
            return ModificationBodyProfile.EMPTY;
        }
        return ModificationBodyProfile.fromJson(json.getAsJsonObject("body"));
    }

    private static List<String> parseTags(JsonObject json) {
        List<String> tags = new ArrayList<>();
        if (json.has("tags") && json.get("tags").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("tags")) {
                String tag = element.getAsString();
                if (tag != null && !tag.isBlank()) {
                    tags.add(tag);
                }
            }
        }
        return tags;
    }

    private static Map<SlotType, Integer> parseExpandsSlots(JsonObject json) {
        Map<SlotType, Integer> slots = new EnumMap<>(SlotType.class);
        if (json.has("expandsSlots") && json.get("expandsSlots").isJsonObject()) {
            JsonObject expands = json.getAsJsonObject("expandsSlots");
            for (var entry : expands.entrySet()) {
                SlotType slot = SlotType.fromId(entry.getKey());
                // fromId 对未知键静默回落 UNIVERSAL——拼写错误会变成"给通用槽加容量"的无意义授予,
                // 显式告警避免容量授予静默失效。
                if (slot == SlotType.UNIVERSAL && !"universal".equalsIgnoreCase(entry.getKey())) {
                    ArsenalGraft.LOGGER.warn("expandsSlots 未知槽位键 '{}',已忽略(有效: {})",
                            entry.getKey(), java.util.Arrays.stream(SlotType.values())
                                    .map(SlotType::getId).collect(java.util.stream.Collectors.joining(", ")));
                    continue;
                }
                int amount = entry.getValue().getAsInt();
                if (amount > 0) {
                    slots.put(slot, amount);
                }
            }
        }
        return slots;
    }

    private static Component parseText(JsonObject json, String literalField, String keyField,
                                String defaultKey, boolean preferProjectLangKey) {
        if (json.has(keyField)) {
            return Component.translatable(json.get(keyField).getAsString());
        }
        if (preferProjectLangKey) {
            return Component.translatable(defaultKey);
        }
        if (json.has(literalField)) {
            return Component.literal(json.get(literalField).getAsString());
        }
        return Component.translatable(defaultKey);
    }

    private static List<String> parseRequiredMods(JsonObject json, boolean requiresAxiomCore) {
        List<String> mods = new ArrayList<>();
        if (requiresAxiomCore) {
            mods.add("axiomcore");
        }
        if (json.has("requires")) {
            JsonArray requires = json.getAsJsonArray("requires");
            for (JsonElement element : requires) {
                String modId = element.getAsString();
                if (!modId.isBlank() && !mods.contains(modId)) {
                    mods.add(modId);
                }
            }
        }
        return mods;
    }

    private static List<TemplateRequirement> parseRequirements(JsonObject json) {
        List<TemplateRequirement> requirements = new ArrayList<>();
        if (!json.has("requirements")) {
            return requirements;
        }
        JsonArray array = json.getAsJsonArray("requirements");
        for (JsonElement element : array) {
            JsonObject requirement = element.getAsJsonObject();
            ResourceLocation itemId = ResourceLocation.parse(requirement.get("item").getAsString());
            int count = requirement.has("count") ? requirement.get("count").getAsInt() : 1;
            requirements.add(new TemplateRequirement(itemId, count));
        }
        return requirements;
    }
}
