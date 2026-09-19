package com.arsenalgraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/** 世界改造的当前分页快照，不跨连接或维度保留旧权限。 */
public final class ClientRealmState {
    private static CompoundTag state = new CompoundTag();
    private ClientRealmState() {}
    public static void accept(CompoundTag snapshot) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.dimension().location().toString().equals(snapshot.getString("Dimension"))) state = snapshot.copy();
    }
    public static CompoundTag get() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension().location().toString().equals(state.getString("Dimension")) ? state : new CompoundTag();
    }
    public static void clear() { state = new CompoundTag(); }
}
