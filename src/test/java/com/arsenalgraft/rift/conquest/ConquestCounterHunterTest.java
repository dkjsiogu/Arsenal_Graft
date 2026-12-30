package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.entity.WildAnomalyEntity;
import com.arsenalgraft.entity.WildAnomalySpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConquestCounterHunterTest {

    @Test
    void specForCounterMapsEveryModuleAndOuterDimensionToSculptedHunters() {
        assertEquals(WildAnomalySpec.SCRAP_STRIDER,
                ConquestBattle.specForCounter(WildAnomalyEntity.CounterModule.SHATTER_CLAMP));
        assertEquals(WildAnomalySpec.OSSUARY_STALKER,
                ConquestBattle.specForCounter(WildAnomalyEntity.CounterModule.CLOT_NEEDLE));
        assertEquals(WildAnomalySpec.ASTROLABE_SENTINEL,
                ConquestBattle.specForCounter(WildAnomalyEntity.CounterModule.ARCANE_DAMPENER));
        assertEquals(WildAnomalySpec.SCRAP_STRIDER,
                ConquestBattle.specForCounter(WildAnomalyEntity.CounterModule.NONE));
        assertEquals(WildAnomalySpec.SCRAP_STRIDER,
                ConquestBattle.specForCounter(null));
        assertEquals(WildAnomalySpec.PYROCLAST_CRAB,
                ConquestBattle.specForCounter(DimensionalEcology.Kind.NETHER, WildAnomalyEntity.CounterModule.CLOT_NEEDLE));
        assertEquals(WildAnomalySpec.PHASE_RAY,
                ConquestBattle.specForCounter(DimensionalEcology.Kind.END, WildAnomalyEntity.CounterModule.SHATTER_CLAMP));
        assertEquals(WildAnomalySpec.PHASE_RAY,
                ConquestBattle.specForCounter(WildAnomalyEntity.CounterModule.WING_SHEAR));
        assertEquals(WildAnomalySpec.PHASE_RAY,
                ConquestBattle.defaultSpecForEcology(DimensionalEcology.Kind.END));
        assertEquals(WildAnomalySpec.PYROCLAST_CRAB,
                ConquestBattle.defaultSpecForEcology(DimensionalEcology.Kind.NETHER));
        assertEquals(WildAnomalySpec.SCRAP_STRIDER,
                ConquestBattle.defaultSpecForEcology(DimensionalEcology.Kind.OVERWORLD));
    }

    @Test
    void shouldSpawnCounterHunterAcrossMainDimensionsFromStageOne() {
        for (DimensionalEcology.Kind kind : java.util.List.of(
                DimensionalEcology.Kind.OVERWORLD, DimensionalEcology.Kind.NETHER, DimensionalEcology.Kind.END)) {
            assertTrue(ConquestBattle.shouldSpawnConquestCounterHunter(kind, 1, false));
            assertTrue(ConquestBattle.shouldSpawnConquestCounterHunter(kind, 2, false));
            assertTrue(ConquestBattle.shouldSpawnConquestCounterHunter(kind, 4, false));
            assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(kind, 1, true));
            assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(kind, 0, false));
        }
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.CUSTOM, 1, false));
        double floor = ConquestBattle.counterHunterMinHealth(100.0D, 1.5D, 1, 1.0D);
        assertEquals(202.5D, floor, 1e-6);
        assertTrue(ConquestBattle.counterHunterMinHealth(100.0D, 2.0D, 2, 1.0D) > floor);
        assertEquals(2, ConquestEvents.counterPodLevel(WildAnomalySpec.PYROCLAST_CRAB));
        assertEquals(2, ConquestEvents.counterPodLevel(WildAnomalySpec.PHASE_RAY));
        assertEquals(1, ConquestEvents.counterPodLevel(WildAnomalySpec.SCRAP_STRIDER));
        assertEquals(1, ConquestEvents.counterPodLevel(WildAnomalySpec.OSSUARY_STALKER));
        assertEquals(1, ConquestEvents.counterPodLevel(WildAnomalySpec.ASTROLABE_SENTINEL));
    }

    @Test
    void savedDataPersistsOutpostRepairFlagAndPerStageCounterPodClaims() {
        var provider = com.arsenalgraft.support.McBootstrap.provider();
        var player = java.util.UUID.randomUUID();
        var other = java.util.UUID.randomUUID();
        var overworld = net.minecraft.resources.ResourceLocation.withDefaultNamespace("overworld");

        ConquestSavedData data = new ConquestSavedData();
        assertFalse(data.isFieldOutpostTableRepaired());
        data.markFieldOutpostTableRepaired();
        assertTrue(data.isFieldOutpostTableRepaired());

        assertTrue(data.canClaimConquestCounterPod(player, overworld, 1));
        assertTrue(data.claimConquestCounterPod(player, overworld, 1));
        assertFalse(data.claimConquestCounterPod(player, overworld, 1));
        assertTrue(data.canClaimConquestCounterPod(player, overworld, 2));
        assertTrue(data.canClaimConquestCounterPod(other, overworld, 1));
        assertTrue(data.canClaimSovereignReward(player, overworld, 4));
        assertTrue(data.claimSovereignReward(player, overworld, 4));
        assertFalse(data.claimSovereignReward(player, overworld, 4));

        net.minecraft.nbt.CompoundTag tag = data.save(new net.minecraft.nbt.CompoundTag(), provider);
        ConquestSavedData restored = ConquestSavedData.load(tag, provider);
        assertTrue(restored.isFieldOutpostTableRepaired());
        assertFalse(restored.canClaimConquestCounterPod(player, overworld, 1));
        assertFalse(restored.claimConquestCounterPod(player, overworld, 1));
        assertTrue(restored.canClaimConquestCounterPod(player, overworld, 2));
        assertTrue(restored.canClaimConquestCounterPod(other, overworld, 1));
        assertFalse(restored.canClaimSovereignReward(player, overworld, 4));
        assertTrue(restored.canClaimSovereignReward(other, overworld, 4));
    }
}
