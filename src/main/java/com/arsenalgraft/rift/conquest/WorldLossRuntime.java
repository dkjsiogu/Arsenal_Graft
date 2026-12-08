package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/** 永久缺失先成为全维度读取规则，再按预算改写可访问区块。 */
public final class WorldLossRuntime {
    public static final int BLOCK_BUDGET = 4096;
    public static final long TIME_BUDGET_NS = 2_000_000;
    private static volatile MinecraftServer server;
    private static volatile Map<ResourceLocation, Rule> rules = Map.of();
    private static volatile Map<ResourceLocation, Rule> clientRules = Map.of();
    private static final Map<LevelChunk, Integer> VERSIONS = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<LevelChunk> LOADED = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<LevelChunk> NEED_LIGHT = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));
    private static final ArrayDeque<Cleanup> CLEANUP = new ArrayDeque<>();

    private WorldLossRuntime() {}

    public static Rule rule(Level level) {
        if (level.isClientSide) return clientRules.getOrDefault(level.dimension().location(), Rule.EMPTY);
        if (server != level.getServer() && level.getServer() != null && level.getServer().isSameThread()
                && level.getServer().overworld() != null) refresh(level.getServer());
        return rules.getOrDefault(level.dimension().location(), Rule.EMPTY);
    }

    public static boolean missing(Level level, BlockState state) { return rule(level).blocks.contains(state.getBlock()); }
    public static boolean missing(Level level, EntityType<?> entity) { return rule(level).entities.contains(entity); }

    public static void refresh(MinecraftServer current) {
        if (server != current) {
            VERSIONS.clear();
            LOADED.clear();
            CLEANUP.clear();
            NEED_LIGHT.clear();
        }
        server = current;
        Map<ResourceLocation, Rule> next = new HashMap<>();
        ConquestSavedData.get(current).dimensions().forEach(dimension -> next.put(dimension.dimension(), Rule.of(dimension)));
        rules = Map.copyOf(next);
        Set<LevelChunk> loaded;
        synchronized (LOADED) { loaded = Set.copyOf(LOADED); }
        for (LevelChunk chunk : loaded) {
            Rule rule = rule(chunk.getLevel());
            if (VERSIONS.getOrDefault(chunk, 0) < rule.version) CLEANUP.add(new Cleanup(chunk, rule));
        }
        for (ServerLevel level : current.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) if (missing(level, entity.getType())) entity.discard();
        }
    }

    public static void acceptClient(net.minecraft.nbt.CompoundTag snapshot) {
        Map<ResourceLocation, Rule> next = new HashMap<>();
        for (Tag tag : snapshot.getList("Dimensions", Tag.TAG_COMPOUND)) {
            DimensionConquest dimension = DimensionConquest.load((net.minecraft.nbt.CompoundTag) tag);
            next.put(dimension.dimension(), Rule.of(dimension));
        }
        clientRules = Map.copyOf(next);
    }

    public static void clearClient() { clientRules = Map.of(); }

    public static void stop() {
        server = null;
        rules = Map.of();
        VERSIONS.clear();
        LOADED.clear();
        CLEANUP.clear();
        NEED_LIGHT.clear();
    }

    public static int version(LevelChunk chunk) { return VERSIONS.getOrDefault(chunk, 0); }
    public static int queuedChunks() { return CLEANUP.size(); }
    public static void restoredVersion(LevelChunk chunk, int version) { VERSIONS.put(chunk, version); }
    public static void unloaded(LevelChunk chunk) { LOADED.remove(chunk); }

    /** 在 setLoaded(true) 之前执行，旧存档和新生成区块都不会先暴露目标方块。 */
    public static void beforeAccess(LevelChunk chunk) {
        Rule rule = rule(chunk.getLevel());
        LOADED.add(chunk);
        if (version(chunk) >= rule.version) { VERSIONS.putIfAbsent(chunk, rule.version); return; }
        boolean changed = false;
        LevelChunkSection[] sections = chunk.getSections();
        for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
            LevelChunkSection section = sections[sectionIndex];
            if (section.hasOnlyAir() || !section.maybeHas(state -> rule.blocks.contains(state.getBlock()))) continue;
            if (!section.maybeHas(state -> !state.isAir() && !rule.blocks.contains(state.getBlock()))) {
                sections[sectionIndex] = empty(section);
            } else {
                for (int index = 0; index < 4096; index++) {
                    int x = index & 15, z = index >> 4 & 15, y = index >> 8;
                    if (rule.blocks.contains(section.getBlockState(x, y, z).getBlock())) {
                        section.setBlockState(x, y, z, Blocks.AIR.defaultBlockState(), false);
                    }
                }
            }
            changed = true;
        }
        VERSIONS.put(chunk, rule.version);
        chunk.setUnsaved(true);
        if (changed) {
            finishBlocks(chunk);
            NEED_LIGHT.add(chunk);
        }
    }

    /** 区块 FULL 的 future 必须等待重照明，之后才可发送给玩家。 */
    public static CompletableFuture<ChunkAccess> ready(ChunkAccess access) {
        if (!(access instanceof LevelChunk chunk) || !NEED_LIGHT.remove(chunk)) return CompletableFuture.completedFuture(access);
        return ((ServerLevel) chunk.getLevel()).getChunkSource().getLightEngine().lightChunk(chunk, false);
    }

    public static void tick() {
        int remaining = BLOCK_BUDGET;
        long deadline = System.nanoTime() + TIME_BUDGET_NS;
        while (!CLEANUP.isEmpty() && remaining > 0 && System.nanoTime() < deadline) {
            Cleanup job = CLEANUP.peek();
            if (!LOADED.contains(job.chunk) || version(job.chunk) >= job.rule.version) { CLEANUP.remove(); continue; }
            int used = job.step(remaining);
            remaining -= used;
            if (job.done()) {
                CLEANUP.remove();
                VERSIONS.put(job.chunk, job.rule.version);
                job.chunk.setUnsaved(true);
                if (!job.modified) continue;
                finishBlocks(job.chunk);
                ServerLevel level = (ServerLevel) job.chunk.getLevel();
                level.getChunkSource().getLightEngine().lightChunk(job.chunk, false).thenAcceptAsync(ignored -> {
                    if (!level.hasChunk(job.chunk.getPos().x, job.chunk.getPos().z)) return;
                    var packet = new ClientboundLevelChunkWithLightPacket(job.chunk, level.getChunkSource().getLightEngine(), null, null);
                    level.getChunkSource().chunkMap.getPlayers(job.chunk.getPos(), false).forEach(player -> player.connection.send(packet));
                }, level.getServer());
            }
        }
    }

    private static LevelChunkSection empty(LevelChunkSection old) {
        return new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES), old.getBiomes());
    }

    private static void finishBlocks(LevelChunk chunk) {
        for (BlockPos pos : Set.copyOf(chunk.getBlockEntitiesPos())) {
            if (!chunk.getBlockState(pos).hasBlockEntity()) chunk.removeBlockEntity(pos);
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR));
        chunk.initializeLightSources();
        chunk.setLightCorrect(false);
    }

    private static final class Cleanup {
        private final LevelChunk chunk;
        private final Rule rule;
        private boolean modified;
        private int sectionIndex;
        private int index;
        Cleanup(LevelChunk chunk, Rule rule) { this.chunk = chunk; this.rule = rule; }
        boolean done() { return sectionIndex >= chunk.getSections().length; }

        int step(int available) {
            if (done()) return 0;
            var section = chunk.getSections()[sectionIndex];
            if (index == 0 && (section.hasOnlyAir() || !section.maybeHas(state -> rule.blocks.contains(state.getBlock())))) {
                sectionIndex++;
                return 0;
            }
            if (index == 0 && available >= 4096 && !section.maybeHas(state -> !state.isAir() && !rule.blocks.contains(state.getBlock()))) {
                chunk.getSections()[sectionIndex++] = empty(section);
                modified = true;
                return 4096;
            }
            int x = index & 15, z = index >> 4 & 15, y = index >> 8;
            BlockState state = section.getBlockState(x, y, z);
            if (rule.blocks.contains(state.getBlock())) {
                BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x,
                        SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(sectionIndex)) + y, chunk.getPos().getMinBlockZ() + z);
                modified |= chunk.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
            if (++index == 4096) { sectionIndex++; index = 0; }
            return 1;
        }
    }

    public record Rule(int version, int stage, Set<Block> blocks, Set<EntityType<?>> entities, Set<Item> products, Set<String> losses) {
        private static final Rule EMPTY = new Rule(0, 0, Set.of(), Set.of(), Set.of(), Set.of());
        private static Rule of(DimensionConquest dimension) {
            Set<Block> blocks = new HashSet<>();
            Set<EntityType<?>> entities = new HashSet<>();
            Set<Item> products = new HashSet<>();
            dimension.lossRecords().values().forEach(record -> {
                record.getList("Blocks", Tag.TAG_STRING).forEach(value -> blocks.add(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(value.getAsString()))));
                record.getList("Entities", Tag.TAG_STRING).forEach(value -> entities.add(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(value.getAsString()))));
                record.getList("Products", Tag.TAG_STRING).forEach(value -> products.add(BuiltInRegistries.ITEM.get(ResourceLocation.parse(value.getAsString()))));
            });
            blocks.remove(Blocks.AIR);
            products.remove(net.minecraft.world.item.Items.AIR);
            return new Rule(dimension.losses().size(), dimension.stage(), Set.copyOf(blocks), Set.copyOf(entities), Set.copyOf(products), Set.copyOf(dimension.losses()));
        }
    }
}
