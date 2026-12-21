package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.LocalText;
import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/** 全服共享施工预算；先核对终局选址，再预告、清场和生长。 */
public final class CoreBuilder {
    public static final int WARNING_TICKS = 400;
    private static final TicketType<UUID> BUILD_TICKET = TicketType.create("arsenalgraft_core_build", UUID::compareTo, 40);
    private static final int BLOCK_BUDGET = 1024;
    private static final long TIME_BUDGET_NS = 2_000_000L;
    private static final int MAX_JOBS = 4;
    private static final String NEED_PERMISSION = LocalText.encode("message.arsenalgraft.conquest.need_permission");
    private static final String OFFLINE_OWNER = LocalText.encode("message.arsenalgraft.conquest.build_owner");
    private static final Map<UUID, Job> JOBS = new LinkedHashMap<>();
    private static final java.util.Set<Refresh> REFRESH = new LinkedHashSet<>();
    private static int nextJob;
    private record Refresh(ServerLevel level, ChunkPos pos) {}

    private CoreBuilder() {}

    public static void reset() {
        JOBS.values().forEach(Job::cancel);
        JOBS.clear();
        REFRESH.clear();
        nextJob = 0;
    }

    public static void restart(CoreRecord core) {
        Job job = JOBS.remove(core.id());
        if (job != null) job.cancel();
    }

    public static void tick(MinecraftServer server, ConquestSavedData data) {
        refreshOneChunk();
        for (CoreRecord core : data.cores()) {
            if (core.ready() && core.modelRevision < com.arsenalgraft.rift.model.CoreModelAssembly.REVISION) {
                core.requested = core.layout;
                core.begin();
                data.setDirty();
            }
            if (!working(core.status())) { restart(core); continue; }
            // 撤权后必须阻止继续建核或清场，但允许已进入拆除流程的核心继续拆完并还原地形。
            if (!core.dismantling && !CoreBuildConfirmation.mayBuild(server, core)) {
                restart(core);
                core.status = CoreRecord.Status.BLOCKED;
                core.problem = NEED_PERMISSION;
                data.setDirty();
                continue;
            }
            if (!ownerAvailable(core, data, id -> server.getPlayerList().getPlayer(id) != null)) {
                restart(core);
                continue;
            }
            if (JOBS.containsKey(core.id()) || JOBS.size() >= MAX_JOBS) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, core.dimension()));
            if (level != null) JOBS.put(core.id(), new Job(core, level));
        }
        List<Job> jobs = List.copyOf(JOBS.values());
        if (jobs.isEmpty()) return;
        for (Job job : jobs) {
            job.protectPlayersAndCenterPad(data);
        }
        long deadline = System.nanoTime() + TIME_BUDGET_NS;
        int remaining = BLOCK_BUDGET, idle = 0;
        while (remaining > 0 && idle < jobs.size() && System.nanoTime() < deadline) {
            Job job = jobs.get(Math.floorMod(nextJob++, jobs.size()));
            boolean progressed = false;
            for (int turn = 0; turn < 64 && remaining > 0 && System.nanoTime() < deadline; turn++) {
                if (!working(job.core.status()) || !job.step(data)) break;
                progressed = true;
                remaining--;
                data.setDirty();
            }
            idle = progressed ? 0 : idle + 1;
        }
    }

    static boolean ownerAvailable(CoreRecord core, ConquestSavedData data, Predicate<UUID> onlineOwners) {
        if (core.status() != CoreRecord.Status.CHECKING) return true;
        boolean online = onlineOwners.test(core.owner());
        String problem = online ? "" : OFFLINE_OWNER;
        if (!core.problem.equals(problem)) {
            core.problem = problem;
            data.setDirty();
        }
        return online;
    }

    /** 清场区块即使没有观察者也要重照明，随后只给实际观察者补完整视图。 */
    private static void refreshOneChunk() {
        var iterator = REFRESH.iterator();
        if (!iterator.hasNext()) return;
        Refresh refresh = iterator.next(); iterator.remove();
        var source = refresh.level.getChunkSource();
        var chunk = source.getChunkNow(refresh.pos.x, refresh.pos.z);
        if (chunk == null) return;
        source.getLightEngine().lightChunk(chunk, false).thenAcceptAsync(ignored -> {
            if (source.getChunkNow(refresh.pos.x, refresh.pos.z) != chunk) return;
            var players = source.chunkMap.getPlayers(refresh.pos, false);
            if (players.isEmpty()) return;
            var packet = new ClientboundLevelChunkWithLightPacket(chunk, source.getLightEngine(), null, null);
            players.forEach(player -> player.connection.send(packet));
        }, refresh.level.getServer());
    }

    public static boolean working(CoreRecord.Status status) {
        return status == CoreRecord.Status.CHECKING || status == CoreRecord.Status.WARNING
                || status == CoreRecord.Status.REMOVING || status == CoreRecord.Status.CLEARING
                || status == CoreRecord.Status.BUILDING;
    }

    /** 已占据的空间排斥自然流体回灌；预览不会提前改变世界。 */
    public static boolean repelsFluid(ServerLevel level, BlockPos pos) {
        for (CoreRecord core : ConquestSavedData.get(level.getServer()).cores()) {
            if (!core.dimension().equals(level.dimension().location())) continue;
            if (core.placedCount() > 0 && core.layout().bounds().contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5)) return true;
            if ((core.status() == CoreRecord.Status.CLEARING || core.status() == CoreRecord.Status.BUILDING)
                    && core.requested().bounds().contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5)) return true;
            if (core.dismantling && core.softReplaced.containsKey(pos.asLong())) return true;
        }
        return false;
    }

    private static final class Job {
        private final CoreRecord core;
        private final ServerLevel level;
        private final CoreClearance volume;
        private final Map<BlockPos, BlockState> target = new TreeMap<>(Comparator
                .<BlockPos>comparingInt(pos -> pos.getX() >> 4).thenComparingInt(pos -> pos.getZ() >> 4)
                .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
        private final Map<ChunkPos, LevelChunk> changed = new LinkedHashMap<>();
        private Iterator<Long> removals;
        private Iterator<Map.Entry<BlockPos, BlockState>> placements;
        private Map.Entry<BlockPos, BlockState> pendingPlacement;
        private Long pendingRemoval;
        private Iterator<Long> restores;
        private Long pendingRestore;
        private int checked, sweepAt = -1;
        private long renewedAt, lastWarning = Long.MIN_VALUE;
        private ChunkPos ticket;
        private java.util.concurrent.CompletableFuture<CoreBlueprint> blueprint;
        private Iterator<Map.Entry<BlockPos, CoreBlueprint.Part>> parts;
        private boolean prepared;
        private CoreDestruction.Sweep sweep;

        private Job(CoreRecord core, ServerLevel level) {
            this.core = core;
            this.level = level;
            volume = new CoreClearance(core.requested());
            if (!core.dismantling) {
                CoreLayout layout = core.requested;
                blueprint = java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> CoreBlueprint.create(layout), net.minecraft.Util.backgroundExecutor());
                // 区块末尾的实体清理尚未持久化时，重做该小段是幂等的。
                if (core.status() == CoreRecord.Status.CLEARING && core.cleared > 0
                        && core.cleared % volume.chunkVolume() == 0) sweepAt = core.cleared - 1;
            } else prepared = true;
        }

        private boolean step(ConquestSavedData data) {
            if (!prepared) return prepare();
            return switch (core.status()) {
                case CHECKING -> check(data);
                case WARNING -> warn(data.clock());
                case REMOVING -> remove();
                case CLEARING -> clear();
                case BUILDING -> build();
                default -> false;
            };
        }

        /** 末地虚空与高空升阶保护：保留中枢与种核 3×3 安全垫直到新甲板覆盖，并缓降／拉回失足跌向虚空的玩家。 */
        private void protectPlayersAndCenterPad(ConquestSavedData data) {
            if (core.dismantling || !prepared) return;
            CoreRecord.Status status = core.status();
            if (status != CoreRecord.Status.REMOVING && status != CoreRecord.Status.CLEARING
                    && status != CoreRecord.Status.BUILDING) {
                return;
            }
            if (core.builtStage() > 0) {
                ensureCenterSafetyPad(data);
            }
            AABB watch = core.requested().bounds().inflate(4.0D);
            double deckMinY = core.requested().bounds().minY;
            int voidFloor = level.getMinBuildHeight() + 8;
            for (ServerPlayer player : level.players()) {
                if (!player.isAlive() || player.isSpectator()) continue;
                boolean inHorizontalBounds = player.getX() >= watch.minX && player.getX() <= watch.maxX
                        && player.getZ() >= watch.minZ && player.getZ() <= watch.maxZ;
                if (!inHorizontalBounds) continue;
                if (player.getY() >= deckMinY - 36.0D && player.getY() <= watch.maxY + 4.0D) {
                    MobEffectInstance existing = player.getEffect(MobEffects.SLOW_FALLING);
                    if (existing == null || existing.getDuration() < 60) {
                        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, true, false, true));
                    }
                }
                boolean fallingIntoVoid = !player.onGround() && player.getY() < voidFloor
                        && hasDeepDropBelow(player.blockPosition());
                boolean fellThroughDeck = !player.onGround()
                        && player.getY() < deckMinY - 1.5D && player.getY() >= deckMinY - 36.0D
                        && hasDeepDropBelow(player.blockPosition());
                if (fallingIntoVoid || fellThroughDeck) {
                    ensureCenterSafetyPad(data);
                    Vec3 safe = core.requested().arrival(0);
                    player.resetFallDistance();
                    player.setDeltaMovement(Vec3.ZERO);
                    player.teleportTo(level, safe.x, safe.y, safe.z, player.getYRot(), player.getXRot());
                }
            }
        }

        private boolean hasDeepDropBelow(BlockPos feet) {
            int floor = Math.max(level.getMinBuildHeight(), feet.getY() - 14);
            for (int y = feet.getY(); y >= floor; y--) {
                BlockPos check = new BlockPos(feet.getX(), y, feet.getZ());
                if (!level.hasChunkAt(check)) return false;
                BlockState state = level.getBlockState(check);
                if (!state.isAir() && !state.getCollisionShape(level, check).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        private void ensureCenterSafetyPad(ConquestSavedData data) {
            BlockPos hubFloor = core.requested().node(0).below();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos pad = hubFloor.offset(dx, 0, dz);
                    if (pad.equals(core.seed) || !level.hasChunkAt(pad)) continue;
                    BlockState current = level.getBlockState(pad);
                    if (!current.isAir()) continue;
                    BlockState wanted = target.get(pad);
                    if (wanted == null) continue;
                    level.setBlock(pad, wanted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    core.placed.put(pad.asLong(), BuiltInRegistries.BLOCK.getKey(wanted.getBlock()));
                    data.setDirty();
                }
            }
        }

        private boolean isSafetyPadFloor(BlockPos pos) {
            if (core.dismantling) return false;
            BlockPos hubFloor = core.requested().node(0).below();
            if (pos.getY() == hubFloor.getY()
                    && Math.abs(pos.getX() - hubFloor.getX()) <= 1
                    && Math.abs(pos.getZ() - hubFloor.getZ()) <= 1) {
                return true;
            }
            BlockPos seedFloor = core.seed.below();
            return pos.getY() == seedFloor.getY()
                    && Math.abs(pos.getX() - seedFloor.getX()) <= 1
                    && Math.abs(pos.getZ() - seedFloor.getZ()) <= 1;
        }

        private boolean onCenterSafeZone(net.minecraft.world.entity.Entity player) {
            if (core.dismantling || core.builtStage() <= 0) return false;
            BlockPos hub = core.requested().node(0);
            boolean nearHub = Math.abs(player.getX() - (hub.getX() + 0.5D)) <= 3.5D
                    && Math.abs(player.getZ() - (hub.getZ() + 0.5D)) <= 3.5D
                    && player.getY() >= hub.getY() - 2.0D && player.getY() <= hub.getY() + 6.0D;
            boolean nearSeed = Math.abs(player.getX() - (core.seed.getX() + 0.5D)) <= 3.5D
                    && Math.abs(player.getZ() - (core.seed.getZ() + 0.5D)) <= 3.5D
                    && player.getY() >= core.seed.getY() - 2.0D && player.getY() <= core.seed.getY() + 6.0D;
            return nearHub || nearSeed;
        }

        private boolean prepare() {
            if (!blueprint.isDone()) return false;
            if (parts == null) {
                try { parts = blueprint.join().blocks().entrySet().iterator(); }
                catch (java.util.concurrent.CompletionException error) {
                    com.arsenalgraft.ArsenalGraft.LOGGER.error("核心蓝图计算失败：{}", core.id(), error);
                    block(LocalText.encode("message.arsenalgraft.conquest.build_blueprint"));
                    return false;
                }
            }
            if (parts.hasNext()) {
                var entry = parts.next();
                if (!entry.getKey().equals(core.seed))
                    target.put(entry.getKey(), ArsenalBlocks.corePart(core.requested.route(), entry.getValue()).defaultBlockState());
            } else { prepared = true; blueprint = null; parts = null; }
            return true;
        }

        private boolean check(ConquestSavedData data) {
            var terminal = core.requested().terminal();
            var bounds = terminal.bounds();
            if (!core.destructionApproved()) { core.begin(); return false; }
            if (checked == 0) {
                if (bounds.minY < level.getMinBuildHeight() || bounds.minY + 24 > level.getMaxBuildHeight()) {
                    block(LocalText.encode("message.arsenalgraft.conquest.build_height")); return false;
                }
                for (CoreRecord other : data.cores()) {
                    if (other.id().equals(core.id()) || !other.dimension().equals(core.dimension())) continue;
                    if (other.placedCount() > 0 && other.layout().terminal().bounds().intersects(bounds)
                            || !other.dismantling && working(other.status()) && other.requested().terminal().bounds().intersects(bounds)) {
                        block(LocalText.encode("message.arsenalgraft.conquest.build_overlap")); return false;
                    }
                }
            }
            if (checked >= terminal.width() * terminal.width()) {
                core.status = CoreRecord.Status.WARNING;
                core.warningUntil = data.clock() + (core.builtStage() > 0 ? 40 : WARNING_TICKS);
                core.problem = "";
                announce(LocalText.encode("message.arsenalgraft.conquest.build_warning"));
                return true;
            }
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(core.owner());
            if (owner == null) return false;
            // 原版出生点保护与世界边界只依赖 X/Z；逐列检查覆盖完整三维范围。
            BlockPos pos = new BlockPos((int) bounds.minX + checked % terminal.width(),
                    (int) bounds.minY, (int) bounds.minZ + checked / terminal.width());
            if (!level.mayInteract(owner, pos)) {
                block(LocalText.encode("message.arsenalgraft.conquest.build_border", pos.toShortString())); return false;
            }
            checked++;
            return true;
        }

        private boolean warn(long clock) {
            if (clock >= core.warningUntil) {
                if (!permissionToProceed()) return true;
                announce(LocalText.encode("message.arsenalgraft.conquest.build_started"));
                core.status = CoreRecord.Status.REMOVING;
                return true;
            }
            long seconds = (core.warningUntil - clock + 19) / 20;
            if (seconds <= 5 && seconds != lastWarning) {
                lastWarning = seconds;
                announce(LocalText.encode("message.arsenalgraft.conquest.build_countdown", seconds));
            }
            return false;
        }

        private void announce(String message) {
            for (ServerPlayer player : level.players()) {
                if (!core.requested().bounds().inflate(64).contains(player.position())) continue;
                ConquestRuntime.tell(player, LocalText.decode(message));
                player.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.8f, 0.7f);
            }
        }

        private boolean remove() {
            if (removals == null) removals = core.placed.keySet().iterator();
            if (pendingRemoval == null && removals.hasNext()) pendingRemoval = removals.next();
            if (pendingRemoval == null) {
                if (core.dismantling && !core.softReplaced.isEmpty()) return restoreNext();
                if (!core.dismantling && !permissionToProceed()) return true;
                refreshClients(); release();
                core.layout = core.requested;
                core.modelRevision = 0;
                core.status = core.dismantling ? CoreRecord.Status.RETIRED : CoreRecord.Status.CLEARING;
                return true;
            }
            BlockPos pos = BlockPos.of(pendingRemoval);
            BlockState wanted = target.get(pos);
            if (wanted != null && (BuiltInRegistries.BLOCK.getKey(wanted.getBlock()).equals(core.placed.get(pendingRemoval))
                    || isSafetyPadFloor(pos))) {
                pendingRemoval = null;
                return true;
            }
            if (!loaded(pos)) return false;
            if (owned(pos, level.getBlockState(pos))) erase(pos);
            removals.remove();
            pendingRemoval = null;
            return true;
        }

        /** 逐个位置还原软替换的地形:逐区块持票加载,远处区块不会被漏掉,也不会一帧改完整个体积。 */
        private boolean restoreNext() {
            if (pendingRestore == null) {
                if (restores == null || !restores.hasNext()) restores = core.softReplaced.keySet().stream()
                        .sorted(Comparator.<Long>comparingInt(key -> BlockPos.getX(key) >> 4)
                                .thenComparingInt(key -> BlockPos.getZ(key) >> 4)
                                .thenComparingInt(BlockPos::getY))
                        .iterator();
                pendingRestore = restores.next();
            }
            BlockPos pos = BlockPos.of(pendingRestore);
            if (!loaded(pos)) return false;
            var saved = core.softReplaced.remove(pendingRestore);
            if (saved != null) CoreDestruction.restore(level, pos, saved);
            pendingRestore = null;
            return true;
        }

        private boolean clear() {
            if (sweepAt >= 0) {
                BlockPos pos = volume.position(sweepAt);
                if (!loaded(pos)) return false;
                if (sweep == null) sweep = new CoreDestruction.Sweep(level,
                        CoreDestruction.slice(new ChunkPos(pos), core.requested().bounds()),
                        this::onCenterSafeZone);
                if (sweep.step()) { sweep = null; sweepAt = -1; refreshClients(); }
                return true;
            }
            if (core.cleared >= volume.volume()) {
                refreshClients(); release();
                core.status = CoreRecord.Status.BUILDING;
                return true;
            }
            BlockPos pos = volume.position(core.cleared);
            if (pos.getY() >= level.getMaxBuildHeight()) {
                core.cleared++;
                if (core.cleared % volume.chunkVolume() == 0) sweepAt = core.cleared - 1;
                return true;
            }
            if (!loaded(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !pos.equals(core.seed) && !isSafetyPadFloor(pos)
                    && !(owned(pos, state) && target.containsKey(pos))) {
                clearTerrain(pos);
            }
            core.cleared++;
            if (core.cleared % volume.chunkVolume() == 0) sweepAt = core.cleared - 1;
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
                refreshClients(); release();
                return true;
            }
            BlockPos pos = pendingPlacement.getKey();
            if (pos.getY() >= level.getMaxBuildHeight()) {
                if (placements != null) placements.remove();
                pendingPlacement = null;
                return true;
            }
            if (!loaded(pos)) return false;
            BlockState wanted = pendingPlacement.getValue();
            if (!level.getBlockState(pos).equals(wanted)) {
                if (sweep == null) sweep = new CoreDestruction.Sweep(level, new net.minecraft.world.phys.AABB(pos), this::onCenterSafeZone);
                if (!sweep.step()) return true;
                sweep = null;
                BlockState current = level.getBlockState(pos);
                if (CoreDestruction.useSoftMode(core) && !owned(pos, current) && !current.is(wanted.getBlock()))
                    CoreDestruction.preserveBeforePlacement(level, pos, core);
                erase(pos);
                level.setBlock(pos, wanted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                changed.put(new ChunkPos(pos), level.getChunkAt(pos));
            }
            core.placed.put(pos.asLong(), BuiltInRegistries.BLOCK.getKey(wanted.getBlock()));
            pendingPlacement = null;
            return true;
        }

        private void clearTerrain(BlockPos pos) {
            boolean modified = CoreDestruction.useSoftMode(core)
                    ? CoreDestruction.softReplace(level, pos, core)
                    : CoreDestruction.erase(level, pos);
            if (modified) changed.put(new ChunkPos(pos), level.getChunkAt(pos));
        }

        private void erase(BlockPos pos) {
            if (CoreDestruction.erase(level, pos)) changed.put(new ChunkPos(pos), level.getChunkAt(pos));
        }

        private boolean owned(BlockPos pos, BlockState state) {
            return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(core.placed.get(pos.asLong()));
        }

        private boolean loaded(BlockPos pos) {
            ChunkPos next = new ChunkPos(pos);
            if (!next.equals(ticket)) { refreshClients(); release(); ticket = next; renewedAt = Long.MIN_VALUE; }
            long now = level.getGameTime();
            if (renewedAt == Long.MIN_VALUE || now - renewedAt >= 20) {
                level.getChunkSource().addRegionTicket(BUILD_TICKET, next, 2, core.id());
                renewedAt = now;
            }
            return level.getChunkSource().getChunkNow(next.x, next.z) != null;
        }

        private boolean permissionToProceed() {
            if (CoreBuildConfirmation.mayBuild(level.getServer(), core)) return true;
            block(NEED_PERMISSION);
            return false;
        }

        private void block(String reason) {
            core.status = CoreRecord.Status.BLOCKED;
            core.problem = reason;
            refreshClients(); release();
        }

        private void refreshClients() {
            changed.forEach((pos, chunk) -> {
                CoreDestruction.finish(chunk);
                REFRESH.add(new Refresh(level, pos));
            });
            changed.clear();
        }

        private void release() {
            if (ticket != null) level.getChunkSource().removeRegionTicket(BUILD_TICKET, ticket, 2, core.id());
            ticket = null;
        }

        private void cancel() {
            if (blueprint != null) blueprint.cancel(false);
            refreshClients(); release();
        }
    }
}
