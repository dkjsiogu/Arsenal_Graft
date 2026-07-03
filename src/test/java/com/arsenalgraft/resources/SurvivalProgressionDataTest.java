package com.arsenalgraft.resources;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
        assertTrue(items.contains("minecraft:redstone"));
        assertFalse(items.contains("minecraft:echo_shard"), "first graft chip must not require ancient-city loot");
    }

    @Test
    void graftRecipesHaveRecipeBookUnlocks() throws IOException {
        Map<String, Integer> expectedCounts = Map.of(
                "graft", 1,
                "graft_arcane", 2,
                "graft_resonant", 6
        );

        for (Map.Entry<String, Integer> entry : expectedCounts.entrySet()) {
            String id = entry.getKey();
            JsonObject recipe = readJson(DATA.resolve("recipe/" + id + ".json"));
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("arsenalgraft:graft", result.get("id").getAsString());
            assertEquals(entry.getValue(), result.get("count").getAsInt());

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
    void modificationTemplatesDeclareSpecificMaterialRequirements() throws IOException {
        Path templatesDir = DATA.resolve("arsenal_modifications");
        try (Stream<Path> files = Files.list(templatesDir)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                JsonObject template = readJson(file);
                assertTrue(template.has("requirements"), () -> file.getFileName() + " lacks template requirements");
                JsonArray requirements = template.getAsJsonArray("requirements");
                assertFalse(requirements.isEmpty(), () -> file.getFileName() + " requirements must not be empty");
                for (int i = 0; i < requirements.size(); i++) {
                    JsonObject requirement = requirements.get(i).getAsJsonObject();
                    assertTrue(requirement.get("count").getAsInt() > 0,
                            () -> file.getFileName() + " has non-positive requirement count");
                    String item = requirement.get("item").getAsString();
                    assertTrue(item.startsWith("minecraft:"),
                            () -> file.getFileName() + " must use real survival items, got " + item);
                    assertFalse("arsenalgraft:graft".equals(item),
                            () -> file.getFileName() + " must keep graft chip cost in chipCost");
                }
            }
        }

        assertTrue(requirementItems("reinforced_arm").contains("minecraft:iron_ingot"));
        assertTrue(requirementItems("shield_arm").contains("minecraft:shield"));
        assertTrue(requirementItems("void_aspect").contains("minecraft:ender_pearl"));
        assertTrue(requirementItems("bone_stethoscope_array").contains("minecraft:sculk_sensor"));
        assertTrue(requirementItems("variable_neural_stack").contains("minecraft:comparator"));
        assertTrue(requirementItems("inertial_flywheel_spine").contains("minecraft:minecart"));
        assertTrue(requirementItems("copper_lamp_memory_lung").contains("minecraft:copper_bulb"));
        assertTrue(requirementItems("neural_signal_relay").contains("minecraft:redstone"));
        assertTrue(requirementItems("heterograft_six_arms").contains("minecraft:echo_shard"));
        assertTrue(requirementItems("arcane_warframe").contains("minecraft:nether_star"));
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
        List<String> milestones = List.of(
                "installed_modification",
                "configured_modification",
                "overloaded_body",
                "stabilized_body"
        );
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

    private static Set<String> requirementItems(String template) throws IOException {
        JsonArray requirements = readJson(DATA.resolve("arsenal_modifications/" + template + ".json"))
                .getAsJsonArray("requirements");
        Set<String> items = new TreeSet<>();
        for (int i = 0; i < requirements.size(); i++) {
            items.add(requirements.get(i).getAsJsonObject().get("item").getAsString());
        }
        return items;
    }

    private static Set<String> languageKeys(String language) throws IOException {
        JsonObject root = readJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/" + language + ".json"));
        return new TreeSet<>(root.keySet());
    }
}
