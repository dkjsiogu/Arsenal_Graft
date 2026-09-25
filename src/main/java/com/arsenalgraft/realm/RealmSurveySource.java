package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

/**
 * 只从已加载区块读一列地形：拿不到区块返回 0（尚未勘测），区块在、整列无方块返回 EMPTY（已勘测且为空）。
 *
 * <p>地表取「第一个有完整碰撞面的方块」：草、花、雪层这类装饰没有碰撞面、贴图还是镂空的，
 * 画进沙盘就是一个个透出天幕的洞；水面照旧算地表（湖面就是那一格），找不到实心方块才退回第一个非空气方块。</p>
 *
 * <p><b>树叶也算地表</b>：先前起点用 {@code MOTION_BLOCKING_NO_LEAVES}、判定又只认 {@code canOcclude()}，
 * 而树叶是 {@code noOcclusion()} 的，两道过滤叠在一起 ⇒ 整片森林在沙盘里只剩「起伏的草地」。
 * 现在起点用含树叶的高度图、判定放行树叶，取样报告最上面那一层（树冠），
 * 客户端再把树叶单独拆成离地的树冠层——森林这才读得出树。</p>
 */
final class RealmSurveySource {
    private static final int DROP_SCAN = 8;

    private RealmSurveySource() {}

    static int column(ServerLevel level, int x, int z, RealmSurvey.Palette<BlockState> materials) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return 0;
        int top = surface(chunk, x, z);
        int floor = top >= chunk.getMaxBuildHeight() - 1 ? chunk.getMinBuildHeight()
                : Math.max(chunk.getMinBuildHeight(), top - DROP_SCAN);
        BlockPos first = null;
        BlockState firstState = null;
        BlockPos pos = null;
        BlockState state = null;
        for (int y = top; y >= floor; y--) {
            BlockPos candidate = new BlockPos(x, y, z);
            BlockState candidateState = chunk.getBlockState(candidate);
            if (candidateState.isAir()) continue;
            if (first == null) {
                first = candidate;
                firstState = candidateState;
            }
            if (candidateState.canOcclude() || !candidateState.getFluidState().isEmpty()
                    || candidateState.is(BlockTags.LEAVES)) {
                pos = candidate;
                state = candidateState;
                break;
            }
        }
        if (pos == null) {
            pos = first;
            state = firstState;
        }
        if (pos == null || state == null) return RealmSurvey.EMPTY;
        FluidState fluid = state.getFluidState();
        int flags = fluid.isEmpty() ? 0 : RealmSurvey.WATER;
        if (state.getLightEmission() > 0) flags |= RealmSurvey.GLOW;
        int light = Math.min(15, Math.max(0, level.getLightEngine().getRawBrightness(pos.above(), 0)));
        Holder<Biome> biome = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(pos.getY()),
                QuartPos.fromBlock(z));
        int tint = RealmSurvey.nearestTint(biome.value().getGrassColor(x, z) & 0xFFFFFF);
        return RealmSurvey.pack(pos.getY(), materials.id(state), tint, light, flags);
    }

    /**
     * 列的地表高度。区块高度图在服务端并不总是被填过（拿不到就返回最低建筑高度），
     * 这时退化为返回建筑上限、由调用方整列扫描——仍然只读已加载区块。
     */
    private static int surface(LevelChunk chunk, int x, int z) {
        int fallback = Integer.MIN_VALUE;
        for (var entry : chunk.getHeightmaps()) {
            Heightmap.Types type = entry.getKey();
            if (type != Heightmap.Types.MOTION_BLOCKING && type != Heightmap.Types.MOTION_BLOCKING_NO_LEAVES) continue;
            int top = entry.getValue().getFirstAvailable(x & 15, z & 15);
            if (top <= chunk.getMinBuildHeight()) continue;
            // 先用「含树叶」的图：叶片也是能站人的一层，采样报告最上面那层，渲染再把它单独成树冠层。
            if (type == Heightmap.Types.MOTION_BLOCKING) return top;
            fallback = top;
        }
        return fallback == Integer.MIN_VALUE ? chunk.getMaxBuildHeight() - 1 : fallback;
    }
}
