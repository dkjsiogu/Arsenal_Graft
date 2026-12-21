package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.Iterator;
import java.util.function.Predicate;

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
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(
                pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, Blocks.AIR.defaultBlockState(), false);
        chunk.setUnsaved(true);
        chunk.setLightCorrect(false);
        return true;
    }

    static boolean useSoftMode(CoreRecord core) {
        return com.arsenalgraft.config.ArsenalConfig.coreSoftEraseMode()
                && !core.dimension().getPath().startsWith("realm/");
    }

    static boolean isFoundationLayer(BlockPos pos, CoreLayout layout) {
        return pos.getY() <= layout.center().getY();
    }

    static boolean softReplace(ServerLevel level, BlockPos pos, CoreRecord core) {
        LevelChunk chunk = level.getChunkAt(pos);
        var current = chunk.getBlockState(pos);
        var phaseBlock = com.arsenalgraft.block.ArsenalBlocks.CORE_PHASE_BEDROCK.get();
        if (current.isAir() || current.is(phaseBlock) || chunk.getBlockEntity(pos) != null) return false;
        core.softReplaced.putIfAbsent(pos.asLong(), SoftReplacedState.of(current));
        var replacement = isFoundationLayer(pos, core.requested())
                ? phaseBlock.defaultBlockState()
                : Blocks.AIR.defaultBlockState();
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(
                pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, replacement, false);
        chunk.setUnsaved(true);
        chunk.setLightCorrect(false);
        return true;
    }

    /**
     * 核心构件落位前记下它即将压掉的东西:清场时原地保留的容器、清场后又出现的方块,连方块实体内容一起暂存,
     * 拆核时归还;随后的抹除会先清空容器,不会同时掉落一份。
     */
    static void preserveBeforePlacement(ServerLevel level, BlockPos pos, CoreRecord core) {
        LevelChunk chunk = level.getChunkAt(pos);
        var current = chunk.getBlockState(pos);
        if (current.isAir() || current.is(com.arsenalgraft.block.ArsenalBlocks.CORE_PHASE_BEDROCK.get())) return;
        var blockEntity = chunk.getBlockEntity(pos);
        if (blockEntity == null) {
            core.softReplaced.putIfAbsent(pos.asLong(), SoftReplacedState.of(current));
        } else {
            core.softReplaced.put(pos.asLong(),
                    SoftReplacedState.of(current).withContents(blockEntity.saveWithoutMetadata(level.registryAccess())));
        }
    }

    /** 把一个软替换位置还原回去;流进来的液体、积雪这类可替换方块直接盖掉,别的方块占着时不覆盖,暂存的容器内容原地掉落还给玩家。 */
    static void restore(ServerLevel level, BlockPos pos, SoftReplacedState saved) {
        var current = level.getBlockState(pos);
        var original = saved.toState();
        if (!current.canBeReplaced() && !current.is(com.arsenalgraft.block.ArsenalBlocks.CORE_PHASE_BEDROCK.get())) {
            spill(level, pos, original, saved);
            return;
        }
        level.setBlock(pos, original, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        var blockEntity = level.getBlockEntity(pos);
        if (saved.contents() != null && blockEntity != null) {
            blockEntity.loadWithComponents(saved.contents(), level.registryAccess());
            blockEntity.setChanged();
            level.sendBlockUpdated(pos, original, original, Block.UPDATE_CLIENTS);
        }
    }

    private static void spill(ServerLevel level, BlockPos pos, BlockState original, SoftReplacedState saved) {
        if (saved.contents() == null || !(original.getBlock() instanceof EntityBlock holder)) return;
        var detached = holder.newBlockEntity(pos, original);
        if (detached == null) return;
        detached.setLevel(level);
        detached.loadWithComponents(saved.contents(), level.registryAccess());
        if (detached instanceof Container container) Containers.dropContents(level, pos, container);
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
        private final Predicate<Entity> exempt;
        private final Iterator<ServerPlayer> players;
        private Iterator<Entity> entities;

        Sweep(ServerLevel level, AABB bounds) {
            this(level, bounds, entity -> false);
        }

        Sweep(ServerLevel level, AABB bounds, Predicate<Entity> exempt) {
            this.level = level; this.bounds = bounds; this.exempt = exempt;
            players = level.getEntitiesOfClass(ServerPlayer.class, bounds,
                    player -> player.isAlive() && !player.isCreative() && !player.isSpectator()
                            && !exempt.test(player)).iterator();
        }

        boolean step() {
            if (players.hasNext()) {
                ServerPlayer player = players.next();
                if (player.isAlive() && !exempt.test(player) && player.getBoundingBox().intersects(bounds))
                    player.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                return false;
            }
            if (entities == null) entities = level.getEntities((Entity) null, bounds,
                    entity -> !(entity instanceof ServerPlayer)
                            && !(entity instanceof com.arsenalgraft.entity.BodyHostEntity host && exempt.test(host))).iterator();
            if (entities.hasNext()) {
                Entity entity = entities.next();
                if (!entity.isRemoved() && entity.getBoundingBox().intersects(bounds)) {
                    if (entity instanceof com.arsenalgraft.entity.BodyHostEntity host) {
                        ConquestHostRecovery.died(host);
                    }
                    entity.discard();
                }
                return false;
            }
            return true;
        }
    }
}
