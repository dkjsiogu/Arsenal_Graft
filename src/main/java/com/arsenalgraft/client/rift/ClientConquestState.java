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
    }
    public static CompoundTag snapshot() { return snapshot; }
    public static void clear() {
        snapshot = new CompoundTag();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.clearClient();
    }
    public static long count(ResourceLocation item) { return snapshot.getCompound("Stock").getLong(item.toString()); }
}
