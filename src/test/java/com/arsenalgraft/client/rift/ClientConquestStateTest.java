package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 客户端按当前维度快照显示实际可生产资源。 */
class ClientConquestStateTest {
    @Test
    void currentSupplyRespectsReservesSamplesLossesAndLivingModes() {
        var data = new ConquestSavedData();
        var world = ResourceLocation.withDefaultNamespace("overworld");
        var owner = UUID.randomUUID();
        var logs = ResourceLocation.withDefaultNamespace("oak_log");
        var diamond = ResourceLocation.withDefaultNamespace("diamond");
        var cow = ResourceLocation.parse("arsenalgraft:living/cow");
        var modes = new ListTag();
        for (int stage = 1; stage <= 6; stage++) data.victory(world, stage, List.of(owner));
        var dim = data.dimension(world);
        var sources = dim.sources();
        var before = ClientConquestState.producingResources(DimensionConquest.load(dim.snapshot()), sources, modes);
        assertTrue(before.contains(logs));
        assertFalse(before.contains(diamond));
        assertFalse(before.contains(cow));
        dim.reserve().pool(ConquestCatalog.Category.BULK).take(Long.MAX_VALUE);
        data.seedSample(world, diamond);
        modes.add(StringTag.valueOf(world + "|cow"));
        var after = ClientConquestState.producingResources(DimensionConquest.load(dim.snapshot()), sources, modes);
        assertFalse(after.contains(logs));
        assertTrue(after.contains(diamond));
        assertTrue(after.contains(cow));
        data.recordLoss(world, "diamond_vein", new CompoundTag());
        assertFalse(ClientConquestState.producingResources(dim, sources, modes).contains(diamond));
        dim.condense();
        assertTrue(ClientConquestState.producingResources(dim, sources, modes).isEmpty());
    }
}
