package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
    private long clock;

    private record Active(RealmRecord record, RealmServerLevel level, long lastUse) {
        Active touch(long now) { return new Active(record, level, now); }
    }

    private RealmRuntime(MinecraftServer server) {
        this.server = server; fabrication = new RealmFabrication(server); gates = new RealmGates(server);
        returns = new RealmReturns(server);
        control = new RealmControl(server);
        shaping = new RealmShaping(server);
    }
    public RealmFabrication fabrication() { return fabrication; }
    public RealmGates gates() { return gates; }
    public RealmReturns returns() { return returns; }
    public RealmControl control() { return control; }
    public RealmShaping shaping() { return shaping; }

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
        RealmPortalBridge.beforeRemoving(server, level);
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
        return !level.players().isEmpty() || RealmPortalBridge.observed(level.dimension())
                || gates.holds(level.dimension().location())
                || returns.holds(level.dimension().location())
                || warmup.holds(RealmSavedData.get(server).get(level.dimension().location()))
                || shaping.holds(RealmSavedData.get(server).get(level.dimension().location()))
                || ConquestRuntime.keepsDimensionActive(level);
    }

    void tick() {
        clock++;
        fabrication.tick();
        warmup.tick(server, this);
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
