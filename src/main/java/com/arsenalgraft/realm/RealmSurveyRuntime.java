package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 只在有人待在界域里时按预算采集俯视快照；方块变更只重采对应格，采集结果随存档落盘。
 * 开拓范围越大，覆盖半径跟着长，长到边长上限后改由采样步长变粗承担（沙盘因此越看越广、也越看越粗）。 */
final class RealmSurveyRuntime {
    private static final int STEP = 4;
    private static final int RADIUS = 512;
    private static final int MAX_RADIUS = 4096;
    private static final int EXPAND_MARGIN = 96;
    private static final int COLUMNS_PER_TICK = 192;
    private static final int PASS_COOLDOWN = 100;
    private static final int FOCUS_CHUNKS = 2;
    private static final int PRIME_RADIUS = 48;

    private final Map<ResourceLocation, Job> jobs = new HashMap<>();
    private final Map<ResourceLocation, Set<Long>> pending = new HashMap<>();
    private long version;

    private static final class Job {
        private RealmSurvey.Grid grid;
        private RealmSurvey.Sampler sampler;
        private int wait;
        private boolean urgent;

        private Job(RealmSurvey.Grid grid, RealmSurvey.Sampler sampler) { this.grid = grid; this.sampler = sampler; }

        private void rebind(RealmSurvey.Grid next, RealmSurvey.ColumnSource source) {
            grid = next;
            sampler = new RealmSurvey.Sampler(next, source, COLUMNS_PER_TICK);
        }
    }

    void tick(MinecraftServer server) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmGates gates = RealmRuntime.get(server).gates();
        for (ServerLevel level : server.getAllLevels()) {
            ResourceLocation id = level.dimension().location();
            if (!realm(id)) continue;
            Job job = jobs.get(id);
            if (job == null) {
                if (level.players().isEmpty() && !pending.containsKey(id) && !gates.holds(id)) continue;
                job = open(store, level);
                jobs.put(id, job);
            }
            RealmSurvey.Grid grid = gridFor(store, level);
            if (job.grid != grid) {
                job.rebind(grid, source(store, level));
                prime(level, level.getSharedSpawnPos());
            }
            focus(store, level, job);
            drain(store, level, job);
            if (job.wait > 0) {
                job.wait--;
                // 冷却期只重采「被标记过的格」（方块变更、开门那片、玩家走过还没采完的），不做全扫。
                if (job.sampler.pending() > 0 && job.sampler.advancePriority() > 0) changed(store, job);
                continue;
            }
            // 没人在界域里时也要把已经排队的格采完，否则方块变更会一直卡在队列里；门还开着的那一侧继续扫。
            if (!level.players().isEmpty() || job.sampler.pending() > 0 || gates.holds(id)) {
                if (job.sampler.advance() > 0) changed(store, job);
            }
            if (job.sampler.done()) {
                job.sampler.restart();
                job.wait = PASS_COOLDOWN;
            }
        }
    }

    /** 优先把玩家周围已加载区块里还没勘测过的格补上（只读已加载区块，绝不加载或生成地形）。 */
    private static void focus(RealmSurveyStore store, ServerLevel level, Job job) {
        RealmSurvey.Grid grid = gridFor(store, level);
        for (ServerPlayer player : level.players()) {
            int chunkX = player.getBlockX() >> 4, chunkZ = player.getBlockZ() >> 4;
            for (int ox = -FOCUS_CHUNKS; ox <= FOCUS_CHUNKS; ox++)
                for (int oz = -FOCUS_CHUNKS; oz <= FOCUS_CHUNKS; oz++) {
                    if (level.getChunkSource().getChunkNow(chunkX + ox, chunkZ + oz) == null) continue;
                    for (int x = 0; x < 16; x += STEP) for (int z = 0; z < 16; z += STEP) {
                        int worldX = ((chunkX + ox) << 4) + x, worldZ = ((chunkZ + oz) << 4) + z;
                        int index = grid.indexOf(worldX, worldZ);
                        if (index >= 0 && grid.cellAt(worldX, worldZ) == 0) job.sampler.mark(index);
                    }
                }
        }
    }

    /** 开门时先把门后那片标记出来：只标记，采样仍只读已加载区块，绝不加载或生成地形。 */
    void prime(ServerLevel level, BlockPos centre) {
        RealmSurveyStore store = RealmSurveyStore.get(level.getServer());
        RealmSurvey.Grid grid = gridFor(store, level);
        Set<Long> marks = pending.computeIfAbsent(level.dimension().location(), ignored -> new LinkedHashSet<>());
        // 由中心向外排：第一批采到的就是窗口正中，万一要发半窗也仍然居中。
        int cx = grid.worldX(Math.floorDiv(centre.getX() - grid.originX(), STEP));
        int cz = grid.worldZ(Math.floorDiv(centre.getZ() - grid.originZ(), STEP));
        add(marks, grid, cx, cz);
        for (int radius = STEP; radius <= PRIME_RADIUS; radius += STEP) {
            for (int offset = -radius; offset <= radius; offset += STEP) {
                add(marks, grid, cx + offset, cz - radius);
                add(marks, grid, cx + offset, cz + radius);
                if (offset > -radius && offset < radius) {
                    add(marks, grid, cx - radius, cz + offset);
                    add(marks, grid, cx + radius, cz + offset);
                }
            }
        }
    }

    private static void add(Set<Long> marks, RealmSurvey.Grid grid, int x, int z) {
        if (grid.indexOf(x, z) >= 0) marks.add(columnKey(x, z));
    }

    /** 方块变更只标记对应格，不做全区重扫；下一次推进（含冷却期）优先重采它。 */
    void mark(ServerLevel level, BlockPos pos) {
        pending.computeIfAbsent(level.dimension().location(), ignored -> new LinkedHashSet<>())
                .add(columnKey(pos.getX(), pos.getZ()));
    }

    /** 取出并清除「刚变更」标记：界面据此立刻下发，而不用等到下一个固定节奏。 */
    boolean urgent(ResourceLocation dimension) {
        Job job = jobs.get(dimension);
        if (job == null || !job.urgent) return false;
        job.urgent = false;
        return true;
    }

    void clear() { jobs.clear(); pending.clear(); }

    /**
     * 覆盖半径＝玩家开拓到多远再留一圈余量，按成倍档位往上跳（512／1024／2048／4096），上限封顶；
     * 半径一过阈值，步长自动变粗、边长不越上限。半径只由「人走到哪」与「已经铺开的档位」决定，
     * 不拿「已采到的格子有多远」反过来喂自己，否则网格会自己把自己越推越大。
     */
    static RealmSurvey.Grid gridFor(RealmSurveyStore store, ServerLevel level) {
        ResourceLocation id = level.dimension().location();
        BlockPos spawn = level.getSharedSpawnPos();
        RealmSurvey.Grid existing = store.lastKnown(id);
        int radius = existing == null ? RADIUS : Math.max(RADIUS, existing.span() / 2);
        int reach = 0;
        for (ServerPlayer player : level.players())
            reach = Math.max(reach, Math.max(Math.abs(player.getBlockX() - spawn.getX()),
                    Math.abs(player.getBlockZ() - spawn.getZ())));
        int wanted = Math.max(RADIUS, reach + EXPAND_MARGIN);
        while (radius < wanted && radius < MAX_RADIUS) radius = Math.min(MAX_RADIUS, radius * 2);
        int step = RealmSurvey.stepFor(radius, STEP);
        int size = RealmSurvey.sizeFor(radius, step);
        return store.grid(id, step, size, spawn.getX() - radius, spawn.getZ() - radius);
    }

    private static RealmSurvey.ColumnSource source(RealmSurveyStore store, ServerLevel level) {
        return (x, z) -> RealmSurveySource.column(level, x, z, store.materials());
    }

    /** 快照内容的版本号：任何一格被重采到新值就 +1，沙盘据此判断「这份窗还是不是同一份」。 */
    long version() { return version; }

    private void changed(RealmSurveyStore store, Job job) {
        store.setDirty();
        job.urgent = true;
        version++;
    }

    private boolean drain(RealmSurveyStore store, ServerLevel level, Job job) {
        Set<Long> marks = pending.remove(level.dimension().location());
        if (marks == null) return false;
        RealmSurvey.Grid grid = gridFor(store, level);
        boolean marked = false;
        for (long key : marks) {
            int index = grid.indexOf(unpackX(key), unpackZ(key));
            if (index >= 0 && job.sampler.mark(index)) marked = true;
        }
        return marked;
    }

    private static Job open(RealmSurveyStore store, ServerLevel level) {
        RealmSurvey.Grid grid = gridFor(store, level);
        return new Job(grid, new RealmSurvey.Sampler(grid, source(store, level), COLUMNS_PER_TICK));
    }

    private static long columnKey(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }
    private static int unpackX(long key) { return (int) (key >> 32); }
    private static int unpackZ(long key) { return (int) key; }

    private static boolean realm(ResourceLocation id) {
        return id.getNamespace().equals(ArsenalGraft.MODID) && id.getPath().startsWith("realm/");
    }

    /** 挖掉或放下方块时标记对应采样格；只认界域维度，其余维度零开销。 */
    @net.neoforged.fml.common.EventBusSubscriber(modid = ArsenalGraft.MODID)
    public static final class Changes {
        private Changes() {}

        @net.neoforged.bus.api.SubscribeEvent
        public static void broken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
            mark(event.getLevel(), event.getPos());
        }

        @net.neoforged.bus.api.SubscribeEvent
        public static void placed(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
            mark(event.getLevel(), event.getPos());
        }

        private static void mark(net.minecraft.world.level.LevelAccessor accessor, BlockPos pos) {
            if (!(accessor instanceof ServerLevel level) || !realm(level.dimension().location())) return;
            MinecraftServer server = level.getServer();
            if (server == null) return;
            RealmRuntime.get(server).survey().mark(level, pos);
        }
    }
}
