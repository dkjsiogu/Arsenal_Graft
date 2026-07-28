package com.arsenalgraft.rift;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 软数值合同:满配结构必须精确等于历史平衡值(1.0×),缺件按公式衰减。
 * autoshot 验收场景全满配,这组断言保证生存化不动既有平衡。
 */
class RiftRitualStructureTuningTest {

    private static RiftRitualStructure structure(int vessels, int pipelines, int boundaries,
                                                 int maintenance, int stabilizers) {
        int hosts = 2;
        return new RiftRitualStructure(25,
                vessels + pipelines + boundaries + hosts + maintenance + stabilizers,
                vessels, pipelines, boundaries, hosts, maintenance, stabilizers);
    }

    @Test
    void fullStructureMatchesLegacyBalance() {
        RiftRitualStructure full = structure(1, 4, 4, 1, 1);
        assertEquals(1.0F, full.extractionMultiplier(), 1e-6F);
        assertEquals(1.0F, full.threatMultiplier(), 1e-6F);
        assertEquals(1.0F, full.claimMultiplier(), 1e-6F);
        assertEquals(1.0F, full.maintenanceMultiplier(), 1e-6F);
        assertTrue(full.hasStabilizer());
        assertTrue(full.completeStronghold());
    }

    @Test
    void bareAltarIsSlowAndDangerous() {
        RiftRitualStructure bare = RiftRitualStructure.NONE;
        assertEquals(0.4F, bare.extractionMultiplier(), 1e-6F);
        assertEquals(1.5F, bare.threatMultiplier(), 1e-6F);
        assertEquals(0.5F, bare.claimMultiplier(), 1e-6F);
        assertEquals(0.5F, bare.maintenanceMultiplier(), 1e-6F);
        assertFalse(bare.hasStabilizer());
    }

    @Test
    void partialStructureScalesLinearly() {
        RiftRitualStructure half = structure(0, 2, 2, 0, 0);
        assertEquals(0.7F, half.extractionMultiplier(), 1e-6F);
        assertEquals(1.25F, half.threatMultiplier(), 1e-6F);
        assertEquals(0.5F, half.claimMultiplier(), 1e-6F);
        assertEquals(0.5F, half.maintenanceMultiplier(), 1e-6F);
    }

    @Test
    void extraNodesBeyondStandardSlotsDoNotOvershoot() {
        RiftRitualStructure overbuilt = structure(8, 8, 8, 4, 4);
        assertEquals(1.0F, overbuilt.extractionMultiplier(), 1e-6F);
        assertEquals(1.0F, overbuilt.threatMultiplier(), 1e-6F);
        assertEquals(1.0F, overbuilt.claimMultiplier(), 1e-6F);
        assertEquals(1.0F, overbuilt.maintenanceMultiplier(), 1e-6F);
    }

    @Test
    void dimensionYieldFollowsRiskLadder() {
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(
                ResourceLocation.withDefaultNamespace("overworld")), 1e-6F);
        assertEquals(1.25F, RiftRitualRuntime.dimensionYieldMultiplier(
                ResourceLocation.withDefaultNamespace("the_nether")), 1e-6F);
        assertEquals(1.5F, RiftRitualRuntime.dimensionYieldMultiplier(
                ResourceLocation.withDefaultNamespace("the_end")), 1e-6F);
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(
                ResourceLocation.fromNamespaceAndPath("somemod", "custom_dim")), 1e-6F);
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(null), 1e-6F);
    }

    @Test
    void maintenanceRepairScalesWithMultiplier() {
        // 满配 = 现状 MAINTAIN_REPAIR(0.54);无维护台减半。
        assertEquals(Math.max(0.0F, 1.0F - 0.54F),
                RiftRitualRuntime.maintainedDamage(1.0F, 1.0F), 1e-6F);
        assertEquals(Math.max(0.0F, 1.0F - 0.27F),
                RiftRitualRuntime.maintainedDamage(1.0F, 0.5F), 1e-6F);
        assertEquals(RiftRitualRuntime.maintainedDamage(0.8F),
                RiftRitualRuntime.maintainedDamage(0.8F, 1.0F), 1e-6F);
    }
}
