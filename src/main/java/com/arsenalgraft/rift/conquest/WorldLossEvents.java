package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** 读入、跨维度、刷怪笼与自然刷新都经过同一实体加入门控。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class WorldLossEvents {
    private WorldLossEvents() {}

    @SubscribeEvent
    public static void levelLoaded(net.neoforged.neoforge.event.level.LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD))
            WorldLossRuntime.refresh(level.getServer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && WorldLossRuntime.missing(level, event.getEntity().getType())) {
            event.setCanceled(true);
            event.getEntity().discard();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useEgg(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && event.getItemStack().getItem() instanceof SpawnEggItem egg
                && WorldLossRuntime.missing(level, egg.getType(event.getItemStack()))) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void naturalSpawn(MobSpawnEvent.PositionCheck event) {
        if (event.getSpawnType() == MobSpawnType.NATURAL && event.getEntity().getType().getCategory().isFriendly()
                && event.getLevel() instanceof ServerLevel level && !naturalGrowth(level, level.random.nextFloat())) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    public static boolean naturalGrowth(ServerLevel level, float roll) {
        return naturalGrowth(level, null, roll);
    }

    public static boolean naturalGrowth(ServerLevel level, BlockPos pos, float roll) {
        int stage = WorldLossRuntime.rule(level).stage();
        if (stage < 2) return true;
        if (pos != null && !com.arsenalgraft.config.ArsenalConfig.cropSlowdownGlobal()
                && !inActiveCoreRadiation(level, pos, com.arsenalgraft.config.ArsenalConfig.cropSlowdownRadiusChunks())) {
            return true;
        }
        double chance = switch (stage) { case 2 -> 0.8; case 3 -> 0.6; case 4 -> 0.4; case 5 -> 0.2; case 6 -> 0.1; default -> 1.0; };
        return roll < chance;
    }

    public static boolean inActiveCoreRadiation(ServerLevel level, BlockPos pos, int radiusChunks) {
        if (level == null || pos == null || level.getServer() == null) return false;
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        var dim = level.dimension().location();
        for (CoreRecord core : ConquestSavedData.get(level.getServer()).cores()) {
            if (!core.ready() || !core.dimension().equals(dim)) continue;
            if (pos.getY() < core.layout().bounds().minY - 6) continue;
            BlockPos center = core.layout().center();
            int halfChunks = Math.max(1, core.layout().width() / 32) + Math.max(1, radiusChunks);
            if (Math.abs(chunkX - (center.getX() >> 4)) <= halfChunks
                    && Math.abs(chunkZ - (center.getZ() >> 4)) <= halfChunks) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void loadData(ChunkDataEvent.Load event) {
        LevelChunk chunk = levelChunk(event.getChunk());
        if (chunk == null) return;
        WorldLossRuntime.restoredVersion(chunk, event.getData().getInt("ArsenalLossVersion"));
        var missing = WorldLossRuntime.rule(chunk.getLevel()).blocks();
        if (missing.isEmpty()) return;
        // postLoadChunk 已捕获这个 ListTag；必须原地过滤，避免用被遮蔽的 AIR 构造旧方块实体。
        var entities = event.getData().getList("block_entities", Tag.TAG_COMPOUND);
        for (int index = entities.size() - 1; index >= 0; index--) {
            BlockPos pos = BlockEntity.getPosFromTag(entities.getCompound(index));
            if (chunk.isOutsideBuildHeight(pos)) continue;
            var state = chunk.getSection(chunk.getSectionIndex(pos.getY()))
                    .getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
            if (missing.contains(state.getBlock())) entities.remove(index);
        }
    }

    @SubscribeEvent
    public static void saveData(ChunkDataEvent.Save event) {
        LevelChunk chunk = levelChunk(event.getChunk());
        if (chunk != null) event.getData().putInt("ArsenalLossVersion", WorldLossRuntime.version(chunk));
    }

    @SubscribeEvent
    public static void unloaded(ChunkEvent.Unload event) {
        LevelChunk chunk = levelChunk(event.getChunk());
        if (chunk != null) WorldLossRuntime.unloaded(chunk);
    }

    private static LevelChunk levelChunk(ChunkAccess chunk) {
        return chunk instanceof LevelChunk level ? level : chunk instanceof ImposterProtoChunk wrapped ? wrapped.getWrapped() : null;
    }
}
