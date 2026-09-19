package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.Iterator;

/** 核心的无产物消退；清场不派发玩家挖掘事件，避免触发采矿改造和额外掉落。 */
final class CoreDestruction {
    private CoreDestruction() {}

    static boolean erase(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        if (chunk.getBlockState(pos).isAir()) return false;
        var blockEntity = chunk.getBlockEntity(pos);
        if (blockEntity instanceof Container container) container.clearContent();
        chunk.removeBlockEntity(pos);
        if (blockEntity != null) level.invalidateCapabilities(pos);
        // 直接修改区段，避免容器 onRemove、掉落和整片地形的邻居级联更新。
        // 高度图、光照和观察者刷新在本区块批次结束时统一完成。
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(
                pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, Blocks.AIR.defaultBlockState(), false);
        chunk.setUnsaved(true);
        chunk.setLightCorrect(false);
        return true;
    }

    static AABB slice(ChunkPos chunk, AABB bounds) {
        return new AABB(chunk.getMinBlockX(), bounds.minY, chunk.getMinBlockZ(),
                chunk.getMaxBlockX() + 1, bounds.maxY, chunk.getMaxBlockZ() + 1);
    }

    static void finish(LevelChunk chunk) {
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR));
        chunk.initializeLightSources();
        chunk.setUnsaved(true);
        chunk.setLightCorrect(false);
    }

    /** 每次只处理一个实体；死亡产生的物品在玩家死亡流程完成后收集。 */
    static final class Sweep {
        private final ServerLevel level;
        private final AABB bounds;
        private final Iterator<ServerPlayer> players;
        private Iterator<Entity> entities;

        Sweep(ServerLevel level, AABB bounds) {
            this.level = level; this.bounds = bounds;
            players = level.getEntitiesOfClass(ServerPlayer.class, bounds,
                    player -> player.isAlive() && !player.isCreative() && !player.isSpectator()).iterator();
        }

        boolean step() {
            if (players.hasNext()) {
                ServerPlayer player = players.next();
                if (player.isAlive() && player.getBoundingBox().intersects(bounds))
                    player.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                return false;
            }
            if (entities == null) entities = level.getEntities((Entity) null, bounds,
                    entity -> !(entity instanceof ServerPlayer)).iterator();
            if (entities.hasNext()) {
                Entity entity = entities.next();
                if (!entity.isRemoved() && entity.getBoundingBox().intersects(bounds)) entity.discard();
                return false;
            }
            return true;
        }
    }
}
