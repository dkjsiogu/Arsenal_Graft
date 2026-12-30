package com.arsenalgraft.entity;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WildAnomalyEntityTest {
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
            .toAbsolutePath();

    @Test
    void fiveSpecsExposeStablePositiveDefinitions() {
        assertEquals(5, WildAnomalySpec.values().length);
        Set<String> ids = new HashSet<>();
        for (WildAnomalySpec spec : WildAnomalySpec.values()) {
            assertTrue(ids.add(spec.entityId()));
            assertTrue(spec.entityId().matches("[a-z0-9_]+"));
            assertTrue(spec.spawnEggId().endsWith("_spawn_egg"));
            assertTrue(spec.width() > 0.0F);
            assertTrue(spec.height() > 0.0F);
            assertTrue(spec.maxHealth() > 0.0D);
            assertTrue(spec.movementSpeed() > 0.0D);
            assertTrue(spec.attackDamage() > 0.0D);
            assertTrue(spec.armor() >= 0.0D);
            assertNotNull(spec.route());
            assertNotNull(spec.siteType());
        }
    }

    @Test
    void animationContractHasAllRendererStates() {
        assertEquals(List.of("IDLE", "WINDUP", "STRIKE", "POUNCE", "CAST_BEAM", "COUNTER_GRAFT"),
                List.of(WildAnomalyEntity.AnimState.values()).stream().map(Enum::name).toList());
    }

    @Test
    void biomeAffinityCoversEachEcologyAndCaveDepthGate() {
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.SCRAP_STRIDER, "windswept_hills", 90));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.SCRAP_STRIDER, "dripstone_caves", 40));
        assertFalse(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.SCRAP_STRIDER, "dripstone_caves", 64));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.OSSUARY_STALKER, "dark_forest", 70));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.OSSUARY_STALKER, "lush_caves", 35));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.OSSUARY_STALKER, "plains", 70));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.ASTROLABE_SENTINEL, "snowy_slopes", 100));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.ASTROLABE_SENTINEL, "mushroom_fields", 70));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.ASTROLABE_SENTINEL, "the_end", 70));
        assertFalse(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.ASTROLABE_SENTINEL, "desert", 70));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PYROCLAST_CRAB, "nether_wastes", 64));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PYROCLAST_CRAB, "basalt_deltas", 48));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PYROCLAST_CRAB, "crimson_forest", 72));
        assertFalse(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PYROCLAST_CRAB, "plains", 64));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PHASE_RAY, "the_end", 64));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PHASE_RAY, "end_highlands", 70));
        assertTrue(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PHASE_RAY, "small_end_islands", 60));
        assertFalse(WildAnomalyEntity.matchesBiomePath(WildAnomalySpec.PHASE_RAY, "nether_wastes", 64));
        assertTrue(WildAnomalyEntity.blockedByActiveDragon(0, 0, true));
        assertTrue(WildAnomalyEntity.blockedByActiveDragon(100, 100, true));
        assertFalse(WildAnomalyEntity.blockedByActiveDragon(200, 0, true));
        assertFalse(WildAnomalyEntity.blockedByActiveDragon(0, 0, false));
    }

    @Test
    void pyroclastCrabOverridesFireImmunity() throws IOException {
        String source = Files.readString(ROOT.resolve(
                "src/main/java/com/arsenalgraft/entity/WildAnomalyEntity.java"), StandardCharsets.UTF_8);
        assertTrue(source.contains("public boolean fireImmune()"));
        assertTrue(source.contains("spec == WildAnomalySpec.PYROCLAST_CRAB"));
    }

    @Test
    void anomalyDataResourcesExistAndParseAsJson() throws IOException {
        for (WildAnomalySpec spec : WildAnomalySpec.values()) {
            parseJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/models/item/" + spec.spawnEggId() + ".json"));
            parseJson(ROOT.resolve("src/main/resources/data/arsenalgraft/loot_table/entities/" + spec.entityId() + ".json"));
        }
        parseJson(ROOT.resolve("src/main/resources/data/arsenalgraft/neoforge/biome_modifier/wild_anomaly_spawns.json"));
        parseJson(ROOT.resolve("src/main/resources/data/arsenalgraft/neoforge/biome_modifier/nether_anomaly_spawns.json"));
        parseJson(ROOT.resolve("src/main/resources/data/arsenalgraft/neoforge/biome_modifier/end_anomaly_spawns.json"));
        parseJson(ROOT.resolve("src/main/resources/data/arsenalgraft/advancement/main/hunt_wild_anomaly.json"));
    }

    @Test
    void anomalyDataResourcesContainBalancedSpawnAndAdvancementShape() throws IOException {
        String biomeModifier = Files.readString(ROOT.resolve(
                "src/main/resources/data/arsenalgraft/neoforge/biome_modifier/wild_anomaly_spawns.json"),
                StandardCharsets.UTF_8);
        assertTrue(biomeModifier.contains("#minecraft:is_overworld"));
        for (WildAnomalySpec spec : List.of(
                WildAnomalySpec.SCRAP_STRIDER, WildAnomalySpec.OSSUARY_STALKER, WildAnomalySpec.ASTROLABE_SENTINEL)) {
            assertTrue(biomeModifier.contains("arsenalgraft:" + spec.entityId()));
        }
        String netherModifier = Files.readString(ROOT.resolve(
                "src/main/resources/data/arsenalgraft/neoforge/biome_modifier/nether_anomaly_spawns.json"),
                StandardCharsets.UTF_8);
        assertTrue(netherModifier.contains("#minecraft:is_nether"));
        assertTrue(netherModifier.contains("arsenalgraft:pyroclast_crab"));
        String endModifier = Files.readString(ROOT.resolve(
                "src/main/resources/data/arsenalgraft/neoforge/biome_modifier/end_anomaly_spawns.json"),
                StandardCharsets.UTF_8);
        assertTrue(endModifier.contains("#minecraft:is_end"));
        assertTrue(endModifier.contains("arsenalgraft:phase_ray"));
        var advancement = JsonParser.parseString(Files.readString(ROOT.resolve(
                "src/main/resources/data/arsenalgraft/advancement/main/hunt_wild_anomaly.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("arsenalgraft:main/discover_wild_site", advancement.get("parent").getAsString());
        assertEquals(1, advancement.getAsJsonArray("requirements").size());
        assertEquals(5, advancement.getAsJsonArray("requirements").get(0).getAsJsonArray().size());
        assertEquals(5, advancement.getAsJsonObject("criteria").size());
        assertTrue(advancement.getAsJsonObject("criteria").has("killed_pyroclast_crab"));
        assertTrue(advancement.getAsJsonObject("criteria").has("killed_phase_ray"));
    }

    @Test
    void dimensionalCounterGraftAdaptsToDominantPlayerRoute() {
        var templates = com.arsenalgraft.support.TemplateTestSupport.loadAllTemplates();
        var mech = templates.stream()
                .map(t -> t.getBodyProfile().route())
                .filter(r -> r == com.arsenalgraft.body.BodyRoute.MECHANICAL)
                .limit(3).toList();
        var flesh = templates.stream()
                .map(t -> t.getBodyProfile().route())
                .filter(r -> r == com.arsenalgraft.body.BodyRoute.FLESH)
                .limit(3).toList();
        var magic = templates.stream()
                .map(t -> t.getBodyProfile().route())
                .filter(r -> r == com.arsenalgraft.body.BodyRoute.MAGIC)
                .limit(3).toList();

        assertEquals(WildAnomalyEntity.CounterModule.NONE,
                WildAnomalyEntity.selectCounterForRoutes(List.of(), WildAnomalySpec.SCRAP_STRIDER, false));
        assertEquals(WildAnomalyEntity.CounterModule.NONE,
                WildAnomalyEntity.selectCounterForRoutes(
                        List.of(com.arsenalgraft.body.BodyRoute.GENERAL, com.arsenalgraft.body.BodyRoute.SURVIVAL),
                        WildAnomalySpec.SCRAP_STRIDER, false));
        assertEquals(WildAnomalyEntity.CounterModule.SHATTER_CLAMP,
                WildAnomalyEntity.selectCounterForRoutes(mech.subList(0, 1), WildAnomalySpec.ASTROLABE_SENTINEL, false));
        assertEquals(WildAnomalyEntity.CounterModule.SHATTER_CLAMP,
                WildAnomalyEntity.selectCounterForRoutes(mech, WildAnomalySpec.ASTROLABE_SENTINEL, false));
        assertEquals(WildAnomalyEntity.CounterModule.CLOT_NEEDLE,
                WildAnomalyEntity.selectCounterForRoutes(flesh, WildAnomalySpec.SCRAP_STRIDER, false));
        assertEquals(WildAnomalyEntity.CounterModule.ARCANE_DAMPENER,
                WildAnomalyEntity.selectCounterForRoutes(magic, WildAnomalySpec.OSSUARY_STALKER, false));
        assertEquals(WildAnomalyEntity.CounterModule.ARCANE_DAMPENER,
                WildAnomalyEntity.selectCounterForRoutes(List.of(), WildAnomalySpec.ASTROLABE_SENTINEL, true));
    }

    @Test
    void counterOrganTemplatesExistForEveryActiveCounterModule() {
        var templates = com.arsenalgraft.support.TemplateTestSupport.loadAllTemplates().stream()
                .collect(java.util.stream.Collectors.toMap(
                        com.arsenalgraft.api.ModificationTemplate::getId, t -> t));
        assertEquals("arsenalgraft:counter_shatter_clamp",
                WildAnomalyEntity.counterOrganTemplate(WildAnomalyEntity.CounterModule.SHATTER_CLAMP).toString());
        assertEquals("arsenalgraft:counter_clot_needle",
                WildAnomalyEntity.counterOrganTemplate(WildAnomalyEntity.CounterModule.CLOT_NEEDLE).toString());
        assertEquals("arsenalgraft:counter_arcane_dampener",
                WildAnomalyEntity.counterOrganTemplate(WildAnomalyEntity.CounterModule.ARCANE_DAMPENER).toString());
        assertEquals("arsenalgraft:counter_wing_shear",
                WildAnomalyEntity.counterOrganTemplate(WildAnomalyEntity.CounterModule.WING_SHEAR).toString());
        for (WildAnomalyEntity.CounterModule module : List.of(
                WildAnomalyEntity.CounterModule.SHATTER_CLAMP,
                WildAnomalyEntity.CounterModule.CLOT_NEEDLE,
                WildAnomalyEntity.CounterModule.ARCANE_DAMPENER,
                WildAnomalyEntity.CounterModule.WING_SHEAR)) {
            var template = templates.get(WildAnomalyEntity.counterOrganTemplate(module));
            assertNotNull(template, "Missing shipped counter organ template for " + module);
            assertEquals(3, template.getLevelable().maxLevel(),
                    "Counter organ must support real Lv.1..3 growth: " + module);
            assertTrue(template.getLevelable().canUpgrade(),
                    "Counter organ must declare upgrade steps: " + module);
            var attr = (com.arsenalgraft.component.impl.AttributeComponent)
                    template.getComponent(com.arsenalgraft.component.impl.AttributeComponent.TYPE);
            assertNotNull(attr, "Counter organ must carry attribute component: " + module);
            assertTrue(attr.scalesWithLevel(), "Counter organ attributes must scale with level: " + module);
        }
        // Check all 8 original native active-skill organs + counter_wing_shear have levelable >= 3
        for (String id : List.of("grudge_spine", "hex_core_prismatic_eye", "high_density_musculature",
                "hunter_ear", "kinetic_reservoir", "reinforced_arm", "return_compass_heart",
                "territory_pleura", "counter_wing_shear")) {
            var template = templates.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("arsenalgraft", id));
            assertNotNull(template, "Missing active skill organ: " + id);
            assertTrue(template.getLevelable().maxLevel() >= 3 && template.getLevelable().canUpgrade(),
                    "Active skill organ must have real levelable >= 3: " + id);
        }
        // Wing shear detection & beam fairness checks
        assertEquals(WildAnomalyEntity.CounterModule.WING_SHEAR,
                WildAnomalyEntity.defaultCounterFor(WildAnomalySpec.PHASE_RAY));
        assertTrue(WildAnomalyEntity.shouldSelectWingShear(true, true, false, false));
        assertTrue(WildAnomalyEntity.shouldSelectWingShear(true, false, true, false));
        assertTrue(WildAnomalyEntity.shouldSelectWingShear(true, false, false, true));
        assertFalse(WildAnomalyEntity.shouldSelectWingShear(true, false, false, false));
        assertFalse(WildAnomalyEntity.shouldSelectWingShear(false, true, true, true));
        assertTrue(WildAnomalyEntity.isBeamHitValid(true, 14.5D, true));
        assertFalse(WildAnomalyEntity.isBeamHitValid(true, 14.6D, true));
        assertFalse(WildAnomalyEntity.isBeamHitValid(true, 8.0D, false));
        assertFalse(WildAnomalyEntity.isBeamHitValid(false, 4.0D, true));
    }

    private static void parseJson(Path path) throws IOException {
        assertTrue(Files.exists(path), "Missing anomaly resource: " + path);
        JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
    }
}
