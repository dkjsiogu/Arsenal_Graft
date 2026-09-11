package com.arsenalgraft.client.rift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** 终端使用的个人库存和公共维度快照，不在客户端推算余额。 */
public final class ClientConquestState {
    private static CompoundTag snapshot = new CompoundTag();

    private ClientConquestState() {}

    public static void accept(CompoundTag state) {
        snapshot = state.copy();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.acceptClient(state);
        com.arsenalgraft.rift.model.CoreModelCollision.acceptClient(state);
        ConquestTerrainVisibility.accept(state);
    }
    public static CompoundTag snapshot() { return snapshot; }
    public static void clear() {
        snapshot = new CompoundTag();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.clearClient();
        com.arsenalgraft.rift.model.CoreModelCollision.clearClient();
        ConquestCoreRenderer.clear();
        ConquestTerrainVisibility.clear();
    }
    public static long count(ResourceLocation item) { return snapshot.getCompound("Stock").getLong(item.toString()); }

    static boolean ownsSeed(net.minecraft.core.BlockPos pos) {
        for (var entry : snapshot.getList("NearbyCores", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var core = (CompoundTag) entry;
            if (core.getLong("Seed") == pos.asLong()) return true;
        }
        return false;
    }
}
