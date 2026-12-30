package com.arsenalgraft.world;

import com.arsenalgraft.support.TemplateTestSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WildFieldSiteTest {
    @Test
    void everyWildPodPoolIdIsARealPublishedTemplate() {
        Set<ResourceLocation> templates = TemplateTestSupport.loadAllTemplates().stream()
                .map(template -> template.getId()).collect(Collectors.toSet());
        for (WildFieldSiteSavedData.SiteType type : WildFieldSiteSavedData.SiteType.values()) {
            assertEquals(8, WildFieldSitePlacer.podPool(type).size());
            assertTrue(templates.containsAll(WildFieldSitePlacer.podPool(type)),
                    () -> "missing pod template in " + type);
        }
    }

    @Test
    void siteIndexTracksDistanceDiscoveriesAndNbtRoundTrip() {
        WildFieldSiteSavedData data = new WildFieldSiteSavedData();
        UUID player = UUID.randomUUID();
        data.recordSite("0:0", WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY, new BlockPos(0, 70, 0));
        data.recordSite("1:0", WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS, new BlockPos(240, 70, 0));
        assertTrue(data.hasSiteWithin(new BlockPos(6, 70, 0), 12));
        assertFalse(data.hasSiteWithin(new BlockPos(30, 70, 0), 12));
        assertTrue(data.markDiscovered("0:0", player));
        assertFalse(data.markDiscovered("0:0", player));
        assertEquals(1, data.distinctDiscoveredTypes(player));
        assertTrue(data.markDiscovered("1:0", player));
        assertEquals(2, data.distinctDiscoveredTypes(player));

        CompoundTag tag = data.save(new CompoundTag(), null);
        WildFieldSiteSavedData loaded = WildFieldSiteSavedData.load(tag, null);
        assertEquals(2, loaded.allSites().size());
        assertEquals(WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS, loaded.getSector("1:0").type());
        assertEquals(2, loaded.distinctDiscoveredTypes(player));
        assertTrue(loaded.getSector("0:0").discoveredBy().contains(player));
    }

    @Test
    void nearestUndiscoveredSkipsKnownAndOutOfRangeSites() {
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        List<WildFieldSiteSavedData.SiteRecord> sites = List.of(
                new WildFieldSiteSavedData.SiteRecord("known", WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY,
                        new BlockPos(4, 70, 0), false, false, Set.of(player)),
                new WildFieldSiteSavedData.SiteRecord("far", WildFieldSiteSavedData.SiteType.AXIOM_OBELISK,
                        new BlockPos(200, 70, 0), false, false, Set.of()),
                new WildFieldSiteSavedData.SiteRecord("near", WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS,
                        new BlockPos(12, 70, 0), false, false, Set.of(other)));
        WildFieldSitePlacer.SitePing ping = WildFieldSitePlacer.nearestUndiscovered(
                sites, new BlockPos(0, 70, 0), player, 64.0D);
        assertNotNull(ping);
        assertEquals(new BlockPos(12, 70, 0), ping.pos());
        assertEquals(WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS, ping.type());
    }

    @Test
    void bodyHostKeepsSharedCombatAndRelayContracts() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String source = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/entity/BodyHostEntity.java"), StandardCharsets.UTF_8);
        assertTrue(source.contains("CombatTargeting.isAutonomousHostileTarget"));
        assertTrue(source.contains("CombatTargeting.findNearestAutonomousHostile"));
        assertTrue(source.contains("BodySignalLink.supportsStableRelay"));
        assertFalse(source.contains("private boolean isAutonomyTarget"));
        assertFalse(source.contains("supportsNeuralRelay"));
        assertFalse(source.contains("getEntitiesOfClass(Monster.class"));
    }

    @Test
    void calibrateSiteSampleFollowsPriorityFallbackAndExhaustion() {
        var data = new com.arsenalgraft.rift.conquest.ConquestSavedData();
        assertEquals(ResourceLocation.withDefaultNamespace("redstone"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY));
        assertEquals(ResourceLocation.withDefaultNamespace("lapis_lazuli"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY));
        assertEquals(null,
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY));

        assertEquals(ResourceLocation.withDefaultNamespace("gold_ingot"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS));
        assertEquals(ResourceLocation.withDefaultNamespace("magma_cream"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS));
        assertEquals(null,
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS));

        assertEquals(ResourceLocation.withDefaultNamespace("amethyst_shard"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.AXIOM_OBELISK));
        assertEquals(ResourceLocation.withDefaultNamespace("ender_pearl"),
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.AXIOM_OBELISK));
        assertEquals(null,
                WildFieldSitePlacer.calibrateSiteSample(data, WildFieldSiteSavedData.SiteType.AXIOM_OBELISK));
    }

    @Test
    void outpostExcludedWorldNamesAvoidFalsePositivesOnSnapshotWorlds() {
        assertFalse(FieldOutpostPlacer.isExcludedWorldName("24w14_snapshot"));
        assertFalse(FieldOutpostPlacer.isExcludedWorldName("my_oneshot_survival"));
        assertTrue(FieldOutpostPlacer.isExcludedWorldName("autoshot_test"));
        assertTrue(FieldOutpostPlacer.isExcludedWorldName("qa_wave_f"));
        assertTrue(FieldOutpostPlacer.isExcludedWorldName("my_validation_world"));
        assertTrue(FieldOutpostPlacer.isExcludedWorldName("blockstudio_lab"));
        assertTrue(FieldOutpostPlacer.isExcludedWorldName("arrowgrip_test"));
    }
}
