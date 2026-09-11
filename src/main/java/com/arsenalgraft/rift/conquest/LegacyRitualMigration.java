package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Locale;

/** 只归还旧仪式记录的地形，不再运行有限产线；未加载节点留到自然加载后处理。 */
public final class LegacyRitualMigration {
    private LegacyRitualMigration() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        var old = RiftRitualSavedData.get(server);
        for (var entry : old.entries().entrySet()) {
            CompoundTag state = entry.getValue().copy();
            ResourceLocation dimension = ResourceLocation.tryParse(state.getString("Dimension"));
            if (dimension == null) continue;
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null) continue;
            ListTag remaining = new ListTag();
            var nodes = state.getList("Nodes", Tag.TAG_COMPOUND);
            for (Tag tag : nodes) {
                CompoundTag node = (CompoundTag) tag;
                BlockPos pos = new BlockPos(node.getInt("X"), node.getInt("Y"), node.getInt("Z"));
                if (!node.getBoolean("Depleted")) continue;
                if (!level.hasChunkAt(pos)) { remaining.add(node.copy()); continue; }
                var original = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), node.getCompound("State"));
                var current = level.getBlockState(pos);
                if (current.equals(original)) continue;
                if (!current.isAir() || !level.setBlock(pos, original, 3)) remaining.add(node.copy());
            }
            var data = ConquestSavedData.get(server);
            if (state.contains("AltarX") && data.core(entry.getKey(), dimension) == null) {
                BlockPos seed = new BlockPos(state.getInt("AltarX"), state.getInt("AltarY"), state.getInt("AltarZ"));
                var route = RiftRitualRoute.fromId(state.getString("Route").toLowerCase(Locale.ROOT));
                data.addCore(new CoreRecord(entry.getKey(), dimension, seed,
                        new CoreLayout(CoreLayout.align(seed), route, 1, dimension.getPath().equals("the_nether"), 0)));
            }
            if (remaining.isEmpty()) old.remove(entry.getKey());
            else if (remaining.size() != nodes.size()) {
                state.put("Nodes", remaining);
                old.put(entry.getKey(), state);
            }
        }
    }
}
