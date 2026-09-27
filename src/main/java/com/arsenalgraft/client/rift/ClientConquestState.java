package com.arsenalgraft.client.rift;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** 终端使用的个人库存和公共维度快照，不在客户端推算余额。 */
public final class ClientConquestState {
    private static CompoundTag snapshot = new CompoundTag();
    private static long receivedAt;
    private static java.util.List<com.arsenalgraft.rift.conquest.ConquestCatalog.Source> sources = java.util.List.of();

    private ClientConquestState() {}

    public static void accept(CompoundTag state) {
        snapshot = state.copy();
        if (state.contains("Sources")) sources = state.getList("Sources", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                .map(tag -> com.arsenalgraft.rift.conquest.ConquestCatalog.Source.load((CompoundTag) tag)).toList();
        var level = net.minecraft.client.Minecraft.getInstance().level;
        receivedAt = level == null ? 0 : level.getGameTime();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.acceptClient(state);
        com.arsenalgraft.rift.model.CoreModelCollision.acceptClient(state);
        ConquestTerrainVisibility.accept(state);
    }
    public static CompoundTag snapshot() { return snapshot; }
    public static java.util.List<com.arsenalgraft.rift.conquest.ConquestCatalog.Source> sources() { return sources; }
    public static long clock() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return snapshot.getLong("Clock") + (level == null ? 0 : Math.max(0, level.getGameTime() - receivedAt));
    }
    public static void clear() {
        snapshot = new CompoundTag();
        receivedAt = 0;
        sources = java.util.List.of();
        com.arsenalgraft.rift.conquest.WorldLossRuntime.clearClient();
        com.arsenalgraft.rift.model.CoreModelCollision.clearClient();
        ConquestCoreRenderer.clear();
        ConquestTerrainVisibility.clear();
    }
    public static long count(ResourceLocation item) { return snapshot.getCompound("Stock").getLong(item.toString()); }

    /** 服务端下发的本人争夺行；剩余时间用客户端时钟推进，不在客户端推算归属。 */
    public record ActiveContention(ResourceLocation dimension, UUID opponent, String opponentName,
                                   long until, boolean settled, boolean resolved, boolean issued) {
        public long remainingTicks() { return Math.max(0L, until - clock()); }
    }

    public static java.util.List<ActiveContention> contentions() {
        return snapshot.getList("Contentions", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast)
                .map(row -> new ActiveContention(ResourceLocation.parse(row.getString("Dimension")),
                        row.getUUID("Opponent"), row.getString("OpponentName"), row.getLong("Until"),
                        row.getBoolean("Settled"), row.getBoolean("Resolved"), row.getBoolean("Issued")))
                .toList();
    }

    /** 维度显示名：已知三维度走语言键，其余退回路径名。 */
    public static Component dimensionName(ResourceLocation dimension) {
        String path = dimension.getPath();
        if (path.equals("overworld") || path.equals("the_nether") || path.equals("the_end")) {
            return Component.translatable("gui.arsenalgraft.conquest.dimension." + path);
        }
        return Component.literal(path);
    }

    static boolean ownsSeed(net.minecraft.core.BlockPos pos) {
        for (var entry : snapshot.getList("NearbyCores", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var core = (CompoundTag) entry;
            if (core.getLong("Seed") == pos.asLong()) return true;
        }
        return false;
    }
}
