package com.arsenalgraft.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * 等级化规格:模板 JSON 顶层可选字段 {@code levelable}。
 *
 * <pre>
 * "levelable": {
 *   "maxLevel": 5,
 *   "growth": 1.5,
 *   "upgrades": [
 *     { "level": 2, "requirements": [ { "item": "minecraft:iron_ingot", "count": 8 } ] }
 *   ]
 * }
 * </pre>
 *
 * 缺省为不可升级({@code maxLevel=1})。等级提升由
 * {@link com.arsenalgraft.capability.PlayerModificationData#upgradeModification} 执行:
 * 校验满级、材料门槛与 graft 芯片,成功后推进 {@code InstalledModification#setLevel}。
 */
public record LevelableSpec(int maxLevel, double growth, List<UpgradeStep> upgrades) {

    public static final LevelableSpec NONE = new LevelableSpec(1, 1.0, List.of());

    public LevelableSpec {
        maxLevel = Math.max(1, Math.min(5, maxLevel));
        growth = growth > 0 ? growth : 1.0;
        upgrades = List.copyOf(upgrades);
    }

    public boolean canUpgrade() {
        return maxLevel > 1;
    }

    /** 升到指定等级所需的材料门槛;没有显式条目时返回空表。 */
    @Nonnull
    public List<TemplateRequirement> requirementsFor(int targetLevel) {
        for (UpgradeStep step : upgrades) {
            if (step.level() == targetLevel) {
                return step.requirements();
            }
        }
        return List.of();
    }

    /** 升到 targetLevel 所需的 graft 芯片数:安装价 × (targetLevel - 1)。 */
    public int upgradeChipCost(int baseChipCost, int targetLevel) {
        return Math.max(0, baseChipCost * (targetLevel - 1));
    }

    public static LevelableSpec fromJson(JsonObject json) {
        if (json == null) {
            return NONE;
        }
        int maxLevel = json.has("maxLevel") ? json.get("maxLevel").getAsInt() : 1;
        double growth = json.has("growth") ? json.get("growth").getAsDouble() : 1.5;
        List<UpgradeStep> steps = new java.util.ArrayList<>();
        if (json.has("upgrades") && json.get("upgrades").isJsonArray()) {
            for (JsonElement e : json.getAsJsonArray("upgrades")) {
                if (e.isJsonObject()) {
                    JsonObject step = e.getAsJsonObject();
                    int level = step.has("level") ? step.get("level").getAsInt() : 2;
                    List<TemplateRequirement> reqs = new java.util.ArrayList<>();
                    if (step.has("requirements") && step.get("requirements").isJsonArray()) {
                        JsonArray arr = step.getAsJsonArray("requirements");
                        for (JsonElement r : arr) {
                            if (r.isJsonObject()) {
                                JsonObject ro = r.getAsJsonObject();
                                String item = ro.has("item") ? ro.get("item").getAsString() : "";
                                long count = ro.has("count") ? ro.get("count").getAsLong() : 1;
                                net.minecraft.resources.ResourceLocation itemId = net.minecraft.resources.ResourceLocation.tryParse(item);
                                if (itemId != null) {
                                    reqs.add(new TemplateRequirement(itemId, count));
                                }
                            }
                        }
                    }
                    steps.add(new UpgradeStep(level, List.copyOf(reqs)));
                }
            }
        }
        return new LevelableSpec(maxLevel, growth, steps);
    }

    public record UpgradeStep(int level, List<TemplateRequirement> requirements) {
        public UpgradeStep {
            requirements = List.copyOf(requirements);
        }
    }
}
