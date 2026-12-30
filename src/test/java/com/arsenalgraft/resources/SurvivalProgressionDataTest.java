package com.arsenalgraft.resources;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.body.BodyStage;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurvivalProgressionDataTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path DATA = ROOT.resolve("src/main/resources/data/arsenalgraft");

    @Test
    void basicGraftRecipeIsAnEarlyGameEntryPoint() throws IOException {
        JsonObject recipe = readJson(DATA.resolve("recipe/graft.json"));

        assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
        assertEquals("arsenalgraft:graft", recipe.getAsJsonObject("result").get("id").getAsString());

        Set<String> items = keyItems(recipe);
        assertTrue(items.contains("minecraft:copper_ingot"));
        assertTrue(items.contains("minecraft:iron_ingot"));
        assertTrue(items.contains("minecraft:coal"));
        assertFalse(items.contains("minecraft:redstone"), "first graft chip must be craftable before redstone mining");
        JsonObject unlock = readJson(DATA.resolve("advancement/recipes/misc/graft.json"));
        assertTrue(unlock.getAsJsonObject("criteria").has("has_coal"), "recipe book must unlock at the same early milestone");
        assertFalse(items.contains("minecraft:echo_shard"), "first graft chip must not require ancient-city loot");
        for (String name : List.of("cataclysm_conduit", "gravitic_lattice", "arcane_incarnation")) {
            JsonObject template = readJson(DATA.resolve("arsenal_modifications/" + name + ".json"));
            BodyStage stage = BodyStage.valueOf(template.getAsJsonObject("body").get("stage").getAsString().toUpperCase(java.util.Locale.ROOT));
            List<GraftTier> progression = List.of(GraftTier.BASIC, GraftTier.BASIC, GraftTier.RESONANT, GraftTier.AXIOM, GraftTier.AXIOM);
            for (int level = 1; level <= progression.size(); level++) {
                assertEquals(progression.get(level - 1), GraftTier.requiredFor(ResourceLocation.parse("arsenalgraft:" + name), stage, level),
                        name + " 的自然回投及高阶芯片门槛");
            }
            assertEquals(GraftTier.requiredFor(stage), GraftTier.requiredFor(ResourceLocation.parse("other_mod:" + name), stage, 1));
        }
    }

    @Test
    void graftRecipesHaveRecipeBookUnlocks() throws IOException {
        // 芯片阶梯:每个配方产出**自己那一级**的芯片。
        // 旧设计里 graft_resonant 产出 graft×6,是产量升级——终局循环给你更多同样的芯片,
        // 不改变你能装什么。现在它是品级升级,是打开 late 内容的钥匙(见 GraftTier)。
        Map<String, String> expectedResults = Map.of(
                "graft", "arsenalgraft:graft",
                "graft_arcane", "arsenalgraft:graft",
                "graft_resonant", "arsenalgraft:graft_resonant",
                "graft_axiom", "arsenalgraft:graft_axiom"
        );

        for (Map.Entry<String, String> entry : expectedResults.entrySet()) {
            String id = entry.getKey();
            JsonObject recipe = readJson(DATA.resolve("recipe/" + id + ".json"));
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals(entry.getValue(), result.get("id").getAsString(),
                    () -> id + " 配方产出的芯片品级不对");
            assertTrue(result.get("count").getAsInt() > 0, () -> id + " 配方产量必须为正");

            JsonObject advancement = readJson(DATA.resolve("advancement/recipes/misc/" + id + ".json"));
            JsonArray rewards = advancement.getAsJsonObject("rewards").getAsJsonArray("recipes");
            assertTrue(jsonStringArrayContains(rewards, "arsenalgraft:" + id),
                    () -> id + " recipe unlock advancement does not reward its recipe");
        }
    }

    @Test
    void graftLootModifiersAppendStructureAndBossSources() throws IOException {
        JsonObject index = readJson(ROOT.resolve(
                "src/main/resources/data/neoforge/loot_modifiers/global_loot_modifiers.json"));
        assertFalse(index.get("replace").getAsBoolean(), "Arsenal must append loot, not replace other modifiers");

        JsonArray entries = index.getAsJsonArray("entries");
        Map<String, String> expectedTargets = Map.of(
                "abandoned_mineshaft_graft", "minecraft:chests/abandoned_mineshaft",
                "trial_chambers_graft", "minecraft:chests/trial_chambers/reward",
                "ancient_city_graft", "minecraft:chests/ancient_city",
                "end_city_graft", "minecraft:chests/end_city_treasure",
                "nether_bridge_graft", "minecraft:chests/nether_bridge",
                "wither_graft", "minecraft:entities/wither"
        );

        for (Map.Entry<String, String> entry : expectedTargets.entrySet()) {
            String modifierName = entry.getKey();
            String modifierId = "arsenalgraft:" + modifierName;
            assertTrue(jsonStringArrayContains(entries, modifierId),
                    () -> "global loot modifier index does not include " + modifierId);

            JsonObject modifier = readJson(DATA.resolve("loot_modifiers/" + modifierName + ".json"));
            assertEquals("neoforge:add_table", modifier.get("type").getAsString());
            assertEquals("arsenalgraft:injections/" + modifierName,
                    modifier.get("table").getAsString());

            JsonObject condition = modifier.getAsJsonArray("conditions").get(0).getAsJsonObject();
            assertEquals("neoforge:loot_table_id", condition.get("condition").getAsString());
            assertEquals(entry.getValue(), condition.get("loot_table_id").getAsString());

            JsonObject injectedTable = readJson(DATA.resolve("loot_table/injections/" + modifierName + ".json"));
            assertTrue(lootTableDropsGraft(injectedTable),
                    () -> modifierName + " injection table must be able to drop graft chips");
        }
    }

    @Test
    void bodyGraftingAdvancementUsesTranslatedCopy() throws IOException {
        JsonObject root = readJson(DATA.resolve("advancement/body_grafting/root.json"));
        JsonObject display = root.getAsJsonObject("display");

        assertEquals("arsenalgraft:graft", display.getAsJsonObject("icon").get("id").getAsString());
        assertEquals("advancements.arsenalgraft.root.title",
                display.getAsJsonObject("title").get("translate").getAsString());
        assertEquals("advancements.arsenalgraft.root.description",
                display.getAsJsonObject("description").get("translate").getAsString());

        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");
        assertTrue(zh.contains("advancements.arsenalgraft.root.title"));
        assertTrue(zh.contains("advancements.arsenalgraft.root.description"));
        assertTrue(en.contains("advancements.arsenalgraft.root.title"));
        assertTrue(en.contains("advancements.arsenalgraft.root.description"));
    }

    @Test
    void bodyGraftingMilestonesAreManualServerProgression() throws IOException {
        List<String> milestones = List.of("configured_modification");
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");

        for (String milestone : milestones) {
            JsonObject advancement = readJson(DATA.resolve("advancement/body_grafting/" + milestone + ".json"));
            JsonObject display = advancement.getAsJsonObject("display");
            String title = "advancements.arsenalgraft." + milestone + ".title";
            String description = "advancements.arsenalgraft." + milestone + ".description";

            assertEquals(title, display.getAsJsonObject("title").get("translate").getAsString());
            assertEquals(description, display.getAsJsonObject("description").get("translate").getAsString());
            assertTrue(zh.contains(title));
            assertTrue(zh.contains(description));
            assertTrue(en.contains(title));
            assertTrue(en.contains(description));

            JsonObject criteria = advancement.getAsJsonObject("criteria");
            assertTrue(criteria.has("done"), () -> milestone + " must use the service-awarded criterion");
            assertEquals("minecraft:impossible",
                    criteria.getAsJsonObject("done").get("trigger").getAsString());
        }
    }

    private static JsonObject readJson(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Set<String> keyItems(JsonObject recipe) {
        Set<String> items = new TreeSet<>();
        JsonObject key = recipe.getAsJsonObject("key");
        for (String symbol : key.keySet()) {
            items.add(key.getAsJsonObject(symbol).get("item").getAsString());
        }
        return items;
    }

    private static boolean jsonStringArrayContains(JsonArray array, String expected) {
        for (int i = 0; i < array.size(); i++) {
            if (expected.equals(array.get(i).getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean lootTableDropsGraft(JsonObject table) {
        JsonArray pools = table.getAsJsonArray("pools");
        for (int poolIndex = 0; poolIndex < pools.size(); poolIndex++) {
            JsonArray entries = pools.get(poolIndex).getAsJsonObject().getAsJsonArray("entries");
            for (int entryIndex = 0; entryIndex < entries.size(); entryIndex++) {
                JsonObject entry = entries.get(entryIndex).getAsJsonObject();
                if ("minecraft:item".equals(entry.get("type").getAsString())
                        && "arsenalgraft:graft".equals(entry.get("name").getAsString())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<String> languageKeys(String language) throws IOException {
        JsonObject root = readJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/" + language + ".json"));
        return new TreeSet<>(root.keySet());
    }
}
