package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.entity.WildAnomalyEntity;
import com.arsenalgraft.entity.WildAnomalySpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConquestCounterHunterTest {

    @Test
    void specForCounterMapsEveryModuleToMatchingSculptedHunter() {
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
    }

    @Test
    void shouldSpawnCounterHunterOnlyForOverworldStagesOneAndTwoOnce() {
        assertTrue(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 1, false));
        assertTrue(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 2, false));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 1, true));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 2, true));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 0, false));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.OVERWORLD, 3, false));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.NETHER, 1, false));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.END, 2, false));
        assertFalse(ConquestBattle.shouldSpawnConquestCounterHunter(DimensionalEcology.Kind.CUSTOM, 1, false));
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

        net.minecraft.nbt.CompoundTag tag = data.save(new net.minecraft.nbt.CompoundTag(), provider);
        ConquestSavedData restored = ConquestSavedData.load(tag, provider);
        assertTrue(restored.isFieldOutpostTableRepaired());
        assertFalse(restored.canClaimConquestCounterPod(player, overworld, 1));
        assertFalse(restored.claimConquestCounterPod(player, overworld, 1));
        assertTrue(restored.canClaimConquestCounterPod(player, overworld, 2));
        assertTrue(restored.canClaimConquestCounterPod(other, overworld, 1));
    }
}
