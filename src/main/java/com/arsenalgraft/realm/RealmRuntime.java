package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 只把活动世界加入服务器；历史描述不会变成启动时的世界加载清单。 */
public final class RealmRuntime {
    public static final int MAX_ACTIVE = 8;
    public static final int IDLE_TICKS = 600;
    private static final Map<MinecraftServer, RealmRuntime> SERVERS = new IdentityHashMap<>();
    private final MinecraftServer server;
    private final Map<ResourceLocation, Active> active = new LinkedHashMap<>();
    private final RealmWarmup warmup = new RealmWarmup();
    private final RealmFabrication fabrication;
    private final RealmGates gates;
    private final RealmReturns returns;
    private final RealmControl control;
    private final RealmShaping shaping;
    private final RealmSurveyRuntime survey = new RealmSurveyRuntime();
    private long clock;

    private record Active(RealmRecord record, RealmServerLevel level, long lastUse) {
        Active touch(long now) { return new Active(record, level, now); }
    }

    private RealmRuntime(MinecraftServer server) {
        this.server = server; fabrication = new RealmFabrication(server); gates = new RealmGates(server, survey);
        returns = new RealmReturns(server);
        control = new RealmControl(server);
        shaping = new RealmShaping(server);
    }
    public RealmFabrication fabrication() { return fabrication; }
    public RealmGates gates() { return gates; }
    public RealmReturns returns() { return returns; }
    public RealmControl control() { return control; }
    public RealmShaping shaping() { return shaping; }
    RealmSurveyRuntime survey() { return survey; }

    /** 验收夹具用：把一个方块变化补记进沙盘采集器（等价于玩家放置事件），否则要等整轮重扫才反映。 */
    public void remeasure(ResourceKey<Level> key, BlockPos pos) {
        ServerLevel level = server.getLevel(key);
        if (level == null) return;
        survey.mark(level, pos);
    }

    public static RealmRuntime get(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, RealmRuntime::new);
    }

    public RealmRecord create(UUID owner, ResourceLocation source, RealmRecord.Kind kind) {
        requireServerThread();
        RealmRecord record = RealmWorldData.create(server, owner, source, kind);
        RealmSavedData data = RealmSavedData.get(server);
        data.add(record);
        data.flush(server);
        registerSource(record);
        return record;
    }

    /** 返回／重生的恢复不受新开门配额阻挡，新开门则在预算外保持等待。 */
    public RealmServerLevel wake(RealmRecord record, boolean recovery) {
        requireServerThread();
        registerSource(record);
        Active existing = active.get(record.dimension());
        if (existing != null) {
            active.put(record.dimension(), existing.touch(clock));
            return existing.level();
        }
        if (!recovery && active.size() >= MAX_ACTIVE) return null;
        PrimaryLevelData data = RealmWorldData.restore(server, record);
        RealmServerLevel level = new RealmServerLevel(server, record, data, RealmWorldData.stem(server, record));
        record.attach(level);
        server.forgeGetWorldMap().put(record.key(), level);
        server.markWorldsDirty();
        active.put(record.dimension(), new Active(record, level, clock));
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
        RealmPortalBridge.dimensionsChanged(server);
        ArsenalGraft.LOGGER.info("[realm] 唤醒 {}，活动世界 {}", record.dimension(), active.size());
        return level;
    }

    public static ServerLevel restoreDestination(MinecraftServer server, ResourceKey<Level> key) {
        ServerLevel current = server.getLevel(key);
        if (current != null) return current;
        if (!key.location().getNamespace().equals(ArsenalGraft.MODID) || !key.location().getPath().startsWith("realm/")) return null;
        RealmRecord record = RealmSavedData.get(server).get(key.location());
        return record == null ? null : get(server).wake(record, true);
    }

    /** 只读查询：某维度快照网格里对应格的内容（未勘测、世界不存在都返回 0）；实机新鲜度断言用。 */
    public int surveyCell(ResourceKey<Level> key, int x, int z) {
        ServerLevel level = server.getLevel(key);
        if (level == null) return 0;
        return RealmSurveyRuntime.gridFor(RealmSurveyStore.get(server), level).cellAt(x, z);
    }

    /** 只读查询：直接读存档里的快照网格（不要求世界处于加载状态，休眠／崩溃重启后都能读）。 */
    public int surveyStoredCell(ResourceLocation dimension, int x, int z) {
        RealmSurvey.Grid grid = RealmSurveyStore.get(server).lastKnown(dimension);
        return grid == null ? 0 : grid.cellAt(x, z);
    }

    /**
     * 只读查询：存档快照按**门内那份模型帧**（已勘测窗＋合并封顶）折算之后，某个世界坐标上的格值。
     *
     * <p>客户端收到的就是折算过的格数据，所以实机判据要拿它逐格比对；直接比原始网格会在「一格代表原网格
     * 若干格」之后必然对不上（休眠缩略图那条判据以前就是这么红的）。</p>
     */
    public int surveyStoredModelCell(ResourceLocation dimension, int x, int z) {
        RealmSurvey.Grid full = RealmSurveyStore.get(server).lastKnown(dimension);
        if (full == null) return 0;
        RealmSurvey.Grid model = RealmSandboxView.storedModelFrame(full);
        return model == null ? 0 : model.cellAt(x, z);
    }

    /**
     * 实机验收用：往存档快照里声明一格「已勘测」，返回是否真的写进去了。
     *
     * <p>夹具用它造出「业主已经远行数百格」的已勘测范围：取景（exploredWindow）、合并（merge）与下发
     * 读的都是这一份格数据，所以造出来的范围和真跑一趟等价，却不必让客户端真的跑图加载几百格区块
     * （那既慢又受地形生成影响）。</p>
     */
    public boolean declareSurveyed(ResourceLocation dimension, int x, int z, int height, int material, int tint,
                                   int light, int flags) {
        RealmSurvey.Grid grid = RealmSurveyStore.get(server).lastKnown(dimension);
        return grid != null && grid.put(x, z, RealmSurvey.pack(height, material, tint, light, flags));
    }

    /** 只读查询：该维度快照里已勘测格的真实世界跨度（格）——实机取景判据拿它跟帧跨度对照。 */
    public int surveyExploredSpan(ResourceLocation dimension) {
        RealmSurvey.Grid grid = RealmSurveyStore.get(server).lastKnown(dimension);
        if (grid == null) return 0;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = -1, maxZ = -1;
        for (int gz = 0; gz < grid.size(); gz++) for (int gx = 0; gx < grid.size(); gx++) {
            if (grid.cell(gx, gz) == 0) continue;
            if (gx < minX) minX = gx;
            if (gx > maxX) maxX = gx;
            if (gz < minZ) minZ = gz;
            if (gz > maxZ) maxZ = gz;
        }
        return maxX < 0 ? 0 : Math.max(maxX - minX, maxZ - minZ) * grid.step();
    }

    /** 只读查询：存档里该维度快照的 {步长, 边长, 原点X, 原点Z, 已勘测格数, 换网格次数}；没有则 null。 */
    public int[] surveySignature(ResourceLocation dimension) {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        RealmSurvey.Grid grid = store.lastKnown(dimension);
        if (grid == null) return null;
        return new int[]{grid.step(), grid.size(), grid.originX(), grid.originZ(), (int) grid.surveyed(),
                store.regrids(dimension)};
    }

    /** 只读查询：存档里该维度快照内容的抽样校验和（硬崩后比对用的是同一份数据）。 */
    public long surveyDigest(ResourceLocation dimension) {
        RealmSurvey.Grid grid = RealmSurveyStore.get(server).lastKnown(dimension);
        if (grid == null) return 0L;
        long hash = 1125899906842597L;
        for (int gz = 0; gz < grid.size(); gz++)
            for (int gx = 0; gx < grid.size(); gx += 7) hash = hash * 31L + grid.cell(gx, gz);
        return hash;
    }

    /** 载入时丢弃的损坏快照行数与扩张时搬过去的采样格数（崩溃一致性断言用）。 */
    public int[] surveyMaintenance() {
        RealmSurveyStore store = RealmSurveyStore.get(server);
        return new int[]{store.droppedRows(), store.migratedCells()};
    }

    /** 实机验收用：沙盘的 {构建, 复用, 投递} 累计计数，共享缓存断言取两次之差。 */
    public int[] sandboxCounters() { return gates.sandboxCounters(); }

    /** 实机验收用：把同一扇门的取样窗一次性派发给多位观看者（含假玩家替身），返回这次派发的计数。 */
    public int[] broadcastSandbox(ResourceKey<Level> target, BlockPos anchor, List<ServerPlayer> viewers) {
        ServerLevel level = server.getLevel(target);
        return level == null ? new int[]{0, 0, 0} : gates.broadcastSandbox(level, anchor, viewers);
    }

    /** 只读查询：离给定点最近的已勘测格，返回那一列地表方块的位置；找不到返回 null。 */
    public BlockPos surveyedNear(ResourceKey<Level> key, int x, int z, int radiusCells) {
        ServerLevel level = server.getLevel(key);
        if (level == null) return null;
        RealmSurvey.Grid grid = RealmSurveyRuntime.gridFor(RealmSurveyStore.get(server), level);
        int centreX = Math.floorDiv(x - grid.originX(), grid.step());
        int centreZ = Math.floorDiv(z - grid.originZ(), grid.step());
        for (int ring = 0; ring <= Math.max(0, radiusCells); ring++)
            for (int gx = centreX - ring; gx <= centreX + ring; gx++)
                for (int gz = centreZ - ring; gz <= centreZ + ring; gz++) {
                    if (Math.max(Math.abs(gx - centreX), Math.abs(gz - centreZ)) != ring) continue;
                    int cell = grid.cell(gx, gz);
                    if (!RealmSurvey.sampled(cell)) continue;
                    return new BlockPos(grid.worldX(gx), RealmSurvey.height(cell), grid.worldZ(gz));
                }
        return null;
    }

    public int activeCount() { return active.size(); }
    public boolean active(ResourceLocation dimension) { return active.containsKey(dimension); }
    public CompletableFuture<RealmServerLevel> prepare(RealmRecord record) {
        return prepare(record, false);
    }
    public CompletableFuture<RealmServerLevel> prepare(RealmRecord record, boolean recovery) {
        requireServerThread();
        return warmup.prepare(record, recovery);
    }

    public boolean sleep(ResourceLocation dimension) {
        requireServerThread();
        Active value = active.get(dimension);
        if (value == null) return true;
        if (busy(value.level())) return false;
        ServerLevel level = value.level();
        // 保存失败时不移除运行身份，重试仍使用同一份描述和区块目录。
        ((PrimaryLevelData) level.getLevelData()).setWorldBorder(level.getWorldBorder().createSettings());
        level.save(null, true, false);
        RealmSavedData.get(server).flush(server);
        if (!RealmSurveyStore.get(server).flush(server)) {
            // 不阻断休眠（世界本身已保存），但要让管理员知道：这一份沙盘快照没落盘，
            // 下次开门时门内缩略图可能回到「未勘测」。
            ArsenalGraft.LOGGER.warn("[realm] {} 的沙盘快照未能写盘：门内缩略图可能回到未勘测状态", dimension);
        }
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(level));
        try {
            level.close();
        } catch (IOException failure) {
            throw new UncheckedIOException("世界存储关闭失败 " + dimension, failure);
        }
        value.record().detach();
        server.forgeGetWorldMap().remove(value.record().key());
        server.markWorldsDirty();
        active.remove(dimension);
        RealmPortalBridge.dimensionsChanged(server);
        RealmSavedData.get(server).flush(server);
        ArsenalGraft.LOGGER.info("[realm] 已保存并关闭 {}，活动世界 {}", dimension, active.size());
        return true;
    }

    private boolean busy(ServerLevel level) {
        return !level.players().isEmpty() || gates.holds(level.dimension().location())
                || returns.holds(level.dimension().location())
                || warmup.holds(RealmSavedData.get(server).get(level.dimension().location()))
                || shaping.holds(RealmSavedData.get(server).get(level.dimension().location()))
                || ConquestRuntime.keepsDimensionActive(level);
    }

    void tick() {
        clock++;
        fabrication.tick();
        warmup.tick(server, this);
        survey.tick(server);
        gates.tick();
        returns.tick();
        shaping.tick();
        control.tick();
        if (clock % 20 != 0) return;
        for (Active value : List.copyOf(active.values())) {
            if (busy(value.level())) active.put(value.record().dimension(), value.touch(clock));
            else if (clock - value.lastUse() >= IDLE_TICKS) {
                try { sleep(value.record().dimension()); }
                catch (RuntimeException failure) {
                    active.computeIfPresent(value.record().dimension(), (id, current) -> current.touch(clock));
                    ArsenalGraft.LOGGER.error("[realm] 世界保存尚未完成，保留运行实例并延后重试 {}", value.record().dimension(), failure);
                }
            }
        }
        if (!active.isEmpty()) RealmSavedData.get(server).setDirty();
    }

    void stopping() {
        gates.stop();
        returns.stop();
        warmup.stop();
        shaping.stop();
        if (!active.isEmpty()) {
            active.values().forEach(value -> ((PrimaryLevelData) value.level().getLevelData())
                    .setWorldBorder(value.level().getWorldBorder().createSettings()));
            RealmSavedData.get(server).flush(server);
        }
    }

    static void stopped(MinecraftServer server) { SERVERS.remove(server); }

    private void requireServerThread() {
        if (!server.isSameThread()) throw new IllegalStateException("世界生命周期只能在服务器线程执行");
    }

    private void registerSource(RealmRecord record) {
        if (record.kind() == RealmRecord.Kind.HOME) return;
        var data = com.arsenalgraft.rift.conquest.ConquestSavedData.get(server);
        var dimension = data.dimension(record.dimension());
        if (dimension.source().equals(record.source()) && dimension.profile() != null) return;
        dimension.bindSource(record.source(), record.conquestProfile().isEmpty()
                ? com.arsenalgraft.rift.conquest.ConquestDimensions.get(record.source())
                : com.arsenalgraft.rift.conquest.ConquestDimensions.Profile.load(record.conquestProfile()));
        data.setDirty();
    }
}
