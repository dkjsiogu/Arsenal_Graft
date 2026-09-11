package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 全服共享施工预算，先检查新址再撤旧构件，无法访问的区段单独等待。 */
public final class CoreBuilder {
    private static final TicketType<UUID> BUILD_TICKET = TicketType.create("arsenalgraft_core_build", UUID::compareTo, 40);
    private static final int BLOCK_BUDGET = 1024;
    private static final long TIME_BUDGET_NS = 2_000_000L;
    private static final Map<UUID, Job> JOBS = new LinkedHashMap<>();
    private static final int MAX_JOBS = 4;
    private static final java.util.Set<Refresh> REFRESH = new LinkedHashSet<>();
    private record Refresh(ServerLevel level, ChunkPos pos) {}

    private CoreBuilder() {}

    public static void reset() {
        JOBS.values().forEach(Job::cancel);
        JOBS.clear();
        REFRESH.clear();
    }

    public static void restart(CoreRecord core) {
        Job job = JOBS.remove(core.id());
        if (job != null) job.cancel();
    }

    public static void tick(MinecraftServer server, ConquestSavedData data) {
        refreshOneChunk();
        long deadline = System.nanoTime() + TIME_BUDGET_NS;
        int remaining = BLOCK_BUDGET;
        for (CoreRecord core : data.cores()) {
            if (core.ready() && core.modelRevision < com.arsenalgraft.rift.model.CoreModelAssembly.REVISION) {
                core.requested = core.layout;
                core.begin();
                data.setDirty();
            }
            if (!working(core.status())) {
                Job old = JOBS.remove(core.id());
                if (old != null) old.cancel();
                continue;
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, core.dimension()));
            if (level == null) continue;
            if (!JOBS.containsKey(core.id()) && JOBS.size() >= MAX_JOBS) continue;
            Job job = JOBS.computeIfAbsent(core.id(), ignored -> new Job(core, level));
            while (remaining > 0 && System.nanoTime() < deadline && working(core.status())) {
                if (!job.step(data)) break;
                remaining--;
                data.setDirty();
            }
            if (remaining <= 0 || System.nanoTime() >= deadline) break;
        }
    }

    /** 非活动区块不会获得原版方块增量包；逐区块补齐重塑和拆除后的完整视图。 */
    private static void refreshOneChunk() {
        var iterator = REFRESH.iterator();
        if (!iterator.hasNext()) return;
        Refresh refresh = iterator.next(); iterator.remove();
        var source = refresh.level.getChunkSource();
        var chunk = source.getChunkNow(refresh.pos.x, refresh.pos.z);
        if (chunk == null || source.chunkMap.getPlayers(refresh.pos, false).isEmpty()) return;
        source.getLightEngine().lightChunk(chunk, false).thenAcceptAsync(ignored -> {
            if (source.getChunkNow(refresh.pos.x, refresh.pos.z) != chunk) return;
            var packet = new ClientboundLevelChunkWithLightPacket(chunk, source.getLightEngine(), null, null);
            source.chunkMap.getPlayers(refresh.pos, false).forEach(player -> player.connection.send(packet));
        }, refresh.level.getServer());
    }

    private static boolean working(CoreRecord.Status status) {
        return status == CoreRecord.Status.CHECKING || status == CoreRecord.Status.REMOVING
                || status == CoreRecord.Status.BUILDING;
    }

    private static final class Job {
        private final CoreRecord core;
        private final ServerLevel level;
        private final Map<BlockPos, BlockState> target = new LinkedHashMap<>();
        private final List<BlockPos> checks = new ArrayList<>();
        private Iterator<Long> removals;
        private Iterator<Map.Entry<BlockPos, BlockState>> placements;
        private Map.Entry<BlockPos, BlockState> pendingPlacement;
        private Long pendingRemoval;
        private int checked;
        private ChunkPos ticket;
        private java.util.concurrent.CompletableFuture<CoreBlueprint> blueprint;
        private Iterator<Map.Entry<BlockPos, CoreBlueprint.Part>> parts;
        private Iterator<BlockPos> clearance;
        private boolean prepared;
        private final java.util.Set<ChunkPos> changed = new LinkedHashSet<>();

        private Job(CoreRecord core, ServerLevel level) {
            this.core = core;
            this.level = level;
            if (!core.dismantling) {
                CoreLayout layout = core.requested;
                blueprint = java.util.concurrent.CompletableFuture.supplyAsync(() -> CoreBlueprint.create(layout), net.minecraft.Util.backgroundExecutor());
            } else prepared = true;
        }

        private boolean step(ConquestSavedData data) {
            if (!prepared) return prepare();
            return switch (core.status()) {
                case CHECKING -> check(data);
                case REMOVING -> remove();
                case BUILDING -> build();
                default -> false;
            };
        }

        private boolean prepare() {
            if (!blueprint.isDone()) return false;
            if (parts == null) {
                CoreBlueprint ready;
                try {
                    ready = blueprint.join();
                } catch (java.util.concurrent.CompletionException error) {
                    com.arsenalgraft.ArsenalGraft.LOGGER.error("核心蓝图计算失败：{}", core.id(), error);
                    block("蓝图计算失败，请重新预览后展开");
                    return false;
                }
                parts = ready.blocks().entrySet().iterator();
                clearance = ready.clearance().iterator();
            }
            if (parts.hasNext()) {
                var entry = parts.next();
                if (!entry.getKey().equals(core.seed)) {
                    target.put(entry.getKey(), ArsenalBlocks.corePart(core.requested.route(), entry.getValue()).defaultBlockState());
                    checks.add(entry.getKey());
                }
            } else if (clearance.hasNext()) checks.add(clearance.next());
            else { prepared = true; blueprint = null; parts = null; clearance = null; }
            return true;
        }

        private boolean check(ConquestSavedData data) {
            if (checked == 0) {
                for (CoreRecord other : data.cores()) {
                    if (!other.id().equals(core.id()) && other.dimension().equals(core.dimension())
                            && (other.placedCount() > 0 && other.layout().bounds().intersects(core.requested.bounds())
                            || working(other.status()) && other.requested().bounds().intersects(core.requested.bounds()))) {
                        block("新址与另一座核心重叠");
                        return false;
                    }
                }
            }
            if (checked >= checks.size()) {
                core.status = CoreRecord.Status.REMOVING;
                return true;
            }
            BlockPos pos = checks.get(checked);
            if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()) {
                block("高度超出维度范围：" + pos.toShortString());
                return false;
            }
            if (!loaded(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !pos.equals(core.seed) && !owned(pos, state)) {
                block("施工受阻：" + pos.toShortString() + " · " + state.getBlock().getName().getString());
                return false;
            }
            checked++;
            return true;
        }

        private boolean remove() {
            if (removals == null) removals = List.copyOf(core.placed.keySet()).iterator();
            if (pendingRemoval == null && removals.hasNext()) pendingRemoval = removals.next();
            if (pendingRemoval == null) {
                core.layout = core.requested;
                core.modelRevision = 0;
                core.status = core.dismantling ? CoreRecord.Status.RETIRED : CoreRecord.Status.BUILDING;
                if (core.dismantling) { refreshClients(); release(); }
                return true;
            }
            BlockPos pos = BlockPos.of(pendingRemoval);
            BlockState wanted = target.get(pos);
            if (wanted != null && BuiltInRegistries.BLOCK.getKey(wanted.getBlock()).equals(core.placed.get(pendingRemoval))) {
                pendingRemoval = null;
                return true;
            }
            if (!loaded(pos)) return false;
            if (owned(pos, level.getBlockState(pos))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                changed.add(new ChunkPos(pos));
            }
            core.placed.remove(pendingRemoval);
            pendingRemoval = null;
            return true;
        }

        private boolean build() {
            if (placements == null) placements = target.entrySet().iterator();
            if (pendingPlacement == null && placements.hasNext()) pendingPlacement = placements.next();
            if (pendingPlacement == null) {
                core.status = CoreRecord.Status.READY;
                core.builtStage = core.layout.stage();
                core.modelRevision = com.arsenalgraft.rift.model.CoreModelAssembly.REVISION;
                core.problem = "";
                refreshClients();
                release();
                return true;
            }
            BlockPos pos = pendingPlacement.getKey();
            if (!loaded(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !owned(pos, state)) {
                block("施工途中出现阻挡：" + pos.toShortString());
                return false;
            }
            BlockState wanted = pendingPlacement.getValue();
            if (!state.equals(wanted) && level.players().stream().anyMatch(player -> player.isAlive()
                    && !player.isSpectator() && player.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos)))) {
                core.problem = "请让出施工位置：" + pos.toShortString();
                return false;
            }
            if (!state.equals(wanted)) {
                level.setBlock(pos, wanted, 3);
                changed.add(new ChunkPos(pos));
            }
            core.placed.put(pos.asLong(), BuiltInRegistries.BLOCK.getKey(wanted.getBlock()));
            pendingPlacement = null;
            return true;
        }

        private boolean owned(BlockPos pos, BlockState state) {
            return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(core.placed.get(pos.asLong()));
        }

        private boolean loaded(BlockPos pos) {
            if (level.hasChunkAt(pos)) return true;
            ChunkPos next = new ChunkPos(pos);
            if (!next.equals(ticket)) {
                release();
                ticket = next;
            }
            level.getChunkSource().addRegionTicket(BUILD_TICKET, next, 2, core.id());
            return false;
        }

        private void block(String reason) {
            core.status = CoreRecord.Status.BLOCKED;
            core.problem = reason;
            refreshClients();
            release();
        }

        private void refreshClients() {
            changed.forEach(pos -> REFRESH.add(new Refresh(level, pos)));
            changed.clear();
        }

        private void release() {
            if (ticket != null) level.getChunkSource().removeRegionTicket(BUILD_TICKET, ticket, 2, core.id());
            ticket = null;
        }

        private void cancel() {
            if (blueprint != null) blueprint.cancel(false);
            refreshClients();
            release();
        }
    }
}
