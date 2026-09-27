package com.arsenalgraft.realm;

import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 每位来访者只展开一组双向界门，离开观察范围后释放两端票据和门实体。 */
public final class RealmGates {
    private static final TicketType<UUID> TICKET = TicketType.create("arsenalgraft_world_gate", UUID::compareTo);
    private final MinecraftServer server;
    private final RealmSurveyRuntime survey;
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();

    private static final class Session {
        final UUID owner;
        final ServerLevel from;
        final RealmGatePlacement origin;
        final RealmRecord targetRecord;
        final RealmArrival returnArrival;
        final CompletableFuture<? extends ServerLevel> preparation;
        final List<Entity> entities = new ArrayList<>();
        final RealmGateEntity frame;
        ServerLevel to;
        RealmGatePlacement destination;
        RealmGateSearch search;
        ChunkPos targetChunk;
        CompletableFuture<Void> chunks;
        ChunkPos windowChunk;
        CompletableFuture<Void> window;
        int ticks;
        int readyAt;
        int snapshotSize;
        boolean ready;
        Session(ServerPlayer player, RealmGatePlacement origin, RealmRecord target, RealmArrival arrival,
                CompletableFuture<? extends ServerLevel> preparation) {
            owner = player.getUUID(); from = player.serverLevel(); this.origin = origin;
            targetRecord = target; returnArrival = arrival; this.preparation = preparation;
            frame = frame(from, owner, origin); frame.style(GateStyle.of(player)); entities.add(frame);
        }
    }

    RealmGates(MinecraftServer server, RealmSurveyRuntime survey) { this.server = server; this.survey = survey; }

    public boolean open(ServerPlayer player, RealmRecord target) {
        if (target == null || !target.mayVisit(player.getUUID()) || target.dimension().equals(player.level().dimension().location())) return false;
        var at = RealmGatePlacement.source(player);
        if (at == null) { RealmControl.message(player, "gate_space"); return false; }
        if (ConquestRuntime.battle(player.getUUID()) != null) { RealmControl.message(player, "gate_battle"); return false; }
        var data = RealmSavedData.get(server);
        data.rememberReturn(player.getUUID(), target, new RealmArrival(player.level().dimension().location(), player.blockPosition()));
        data.flush(server);
        close(player.getUUID());
        begin(new Session(player, at, target, null, RealmRuntime.get(server).prepare(target)));
        return true;
    }

    public boolean returnGate(ServerPlayer player) {
        var worlds = RealmSavedData.get(server);
        if (worlds.get(player.level().dimension().location()) == null) return false;
        if (ConquestRuntime.battle(player.getUUID()) != null) {
            RealmControl.message(player, "gate_battle"); return false;
        }
        RealmArrival arrival = RealmReturns.destination(player);
        var at = RealmGatePlacement.source(player);
        if (at == null) { RealmControl.message(player, "return_space"); return false; }
        close(player.getUUID());
        var target = worlds.get(arrival.dimension());
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, arrival.dimension()));
        var preparation = target != null ? RealmRuntime.get(server).prepare(target, true) : CompletableFuture.completedFuture(level);
        begin(new Session(player, at, target, arrival, preparation));
        return true;
    }

    private void begin(Session session) {
        sessions.put(session.owner, session);
        session.from.getChunkSource().addRegionTicket(TICKET, new ChunkPos(session.origin.feet()), 2, session.owner);
        session.from.playSound(null, session.origin.feet(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 0.6f);
    }

    public static boolean mayEnter(ServerPlayer player, ResourceLocation dimension) {
        // 已凝结为成果的世界不可再进入（成果已整体结算，只剩展示身份）。
        if (com.arsenalgraft.rift.conquest.ConquestSavedData.get(player.server)
                .manifestations().condensed(dimension)) return false;
        var record = RealmSavedData.get(player.server).get(dimension);
        return record == null || record.mayVisit(player.getUUID());
    }

    private static final int SNAPSHOT_INTERVAL = 40;
    /** 首帧兜底：取样窗还没整窗勘测完时最多等这么久，之后先发当前最好的一块。 */
    private static final int FIRST_FRAME_GRACE = 60;
    /** 门那一侧为了沙盘取样窗保持加载的区块半径：48 格见方的窗口要跨 3 个区块。 */
    private static final int VIEW_TICKET_RADIUS = 3;

    public boolean holds(ResourceLocation dimension) {
        return sessions.values().stream().anyMatch(session -> session.from.dimension().location().equals(dimension)
                || session.to != null && session.to.dimension().location().equals(dimension));
    }

    public int count() { return sessions.size(); }

    /** 沙盘的 {构建, 复用, 投递} 累计计数（实机共享缓存断言取两次之差）。 */
    public int[] sandboxCounters() { return RealmSandboxView.counters(); }

    /** 把同一份取样窗一次派发给多位观看者（实机多人共享断言用，返回本次增量）。 */
    public int[] broadcastSandbox(ServerLevel level, BlockPos anchor, List<ServerPlayer> viewers) {
        return RealmSandboxView.broadcast(level, anchor, viewers);
    }
    public CompoundTag snapshot(UUID owner) {
        CompoundTag tag = new CompoundTag();
        Session session = sessions.get(owner);
        if (session == null) return tag;
        tag.putBoolean("Ready", session.ready); tag.putInt("Progress", session.frame.progress());
        tag.putLong("Feet", session.origin.feet().asLong()); tag.putUUID("Frame", session.frame.getUUID());
        tag.putString("From", session.from.dimension().location().toString());
        tag.putString("To", session.targetRecord == null ? session.returnArrival.dimension().toString() : session.targetRecord.dimension().toString());
        tag.putString("Normal", session.origin.normal().getName());
        if (session.destination != null) {
            tag.putLong("Destination", session.destination.feet().asLong());
            tag.putString("DestinationNormal", session.destination.normal().getName());
        }
        return tag;
    }

    public void enter(ServerPlayer player, UUID frame) {
        Session session = sessions.get(player.getUUID());
        if (session == null || !session.ready) return;
        Entity clicked = session.entities.stream().filter(entity -> entity.getUUID().equals(frame)).findFirst().orElse(null);
        if (clicked == null || clicked.level() != player.level() || clicked.distanceToSqr(player) > 64) return;
        boolean outward = player.serverLevel() == session.from;
        ServerLevel target = outward ? session.to : session.from;
        if (!mayEnter(player, target.dimension().location())) return;
        var point = outward ? session.destination : session.origin;
        Vec3 exit = point.center().add(0, -2.5, 0).add(point.vector().scale(outward ? -1.5 : 1.5));
        var safe = RealmSafeArrival.find(target, net.minecraft.core.BlockPos.containing(exit), player);
        if (safe == null) { RealmControl.message(player, "gate_landing_blocked"); return; }
        player.teleportTo(target, safe.x, safe.y, safe.z, java.util.Set.of(),
                outward ? point.normal().getOpposite().toYRot() : point.normal().toYRot(), 0);
    }

    void tick() {
        for (Session session : List.copyOf(sessions.values())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(session.owner);
            if (owner == null || !owner.isAlive() || !near(owner, session) || !mayEnter(owner, session.from.dimension().location()) || session.targetRecord != null
                    && !session.targetRecord.mayVisit(owner.getUUID())) { close(session.owner); continue; }
            if (server.getTickCount() % SNAPSHOT_INTERVAL == 0) restyle(session, owner);
            if (session.ready) {
                if (session.to != null && session.destination != null) {
                    boolean due = server.getTickCount() % SNAPSHOT_INTERVAL == 0
                            || survey.urgent(session.to.dimension().location());
                    // 首帧还没发出去时逐刻检查：取样窗一填满就发满窗，不让门洞里先长出一小块。
                    if (due || session.snapshotSize == 0) {
                        if (due) survey.prime(session.to, session.destination.feet());
                        boolean overdue = session.snapshotSize == 0
                                && server.getTickCount() - session.readyAt >= FIRST_FRAME_GRACE;
                        int size = RealmSandboxView.send(server, owner, session.to, session.destination.feet(),
                                session.snapshotSize == 0, overdue);
                        if (size > 0) session.snapshotSize = size;
                    }
                }
                if (session.to != null && session.destination != null && owner.serverLevel() == session.to
                        && server.getTickCount() % SNAPSHOT_INTERVAL == 0)
                    RealmSandboxView.sendSource(server, owner, session.from, session.origin.feet());
                continue;
            }
            try {
                advance(session);
            } catch (RuntimeException failure) {
                com.arsenalgraft.ArsenalGraft.LOGGER.error("[realm] 界门准备失败 {}", session.owner, failure);
                RealmControl.message(owner, "gate_retry");
                close(session.owner);
            }
        }
    }

    private void advance(Session session) {
        session.ticks++;
        session.frame.state(Math.min(90, session.ticks), false);
        if (session.ticks > 1800) throw new IllegalStateException("界门准备超时");
        if (!session.preparation.isDone()) return;
        if (session.to == null) {
            session.to = session.preparation.join();
            if (session.to == null) throw new IllegalStateException("来源世界当前不可用");
            var desired = session.returnArrival == null ? session.to.getSharedSpawnPos() : session.returnArrival.feet();
            session.targetChunk = new ChunkPos(desired);
            var source = session.to.getChunkSource();
            source.addRegionTicket(TICKET, session.targetChunk, VIEW_TICKET_RADIUS, session.owner);
            List<CompletableFuture<?>> chunks = new ArrayList<>();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) chunks.add(source.getChunkFuture(
                    session.targetChunk.x + x, session.targetChunk.z + z, ChunkStatus.FULL, true));
            session.chunks = CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new));
        }
        if (!session.chunks.isDone() || session.ticks < 60) return;
        session.chunks.join();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (session.to.getChunkSource().getChunkNow(
                session.targetChunk.x + x, session.targetChunk.z + z) == null) return;
        var desired = session.returnArrival == null ? session.to.getSharedSpawnPos() : session.returnArrival.feet();
        Direction normal = session.returnArrival == null ? Direction.fromYRot(session.to.getSharedSpawnAngle()).getOpposite() : Direction.SOUTH;
        if (session.search == null) {
            session.destination = RealmGatePlacement.around(session.to, desired, normal, 8);
            if (session.destination == null) {
                session.search = new RealmGateSearch(session.to, desired, normal);
                RealmControl.message(server.getPlayerList().getPlayer(session.owner), "gate_search");
            }
        }
        if (session.search != null) {
            session.search.advance();
            if (!session.search.complete()) return;
            session.destination = session.search.result();
        }
        if (session.destination == null) throw new IllegalStateException("界门两端没有可用净空，建筑保持原状");
        if (!windowChunks(session)) return;
        if (!session.origin.clear(session.from))
            throw new IllegalStateException("界门两端没有可用净空，建筑保持原状");
        RealmGateEntity back = frame(session.to, session.owner,
                new RealmGatePlacement(session.destination.feet(), session.destination.normal().getOpposite()));
        back.display(session.from.dimension().location());
        back.state(100, true); back.style(session.frame.style()); session.entities.add(back);
        session.frame.state(100, true); session.ready = true; session.readyAt = server.getTickCount();
        session.frame.display(session.to.dimension().location());
        survey.prime(session.to, session.destination.feet());
        session.from.playSound(null, session.origin.feet(), SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.55f, 1.2f);
        RealmControl.message(server.getPlayerList().getPlayer(session.owner), "gate_open");
    }

    /**
     * 门后落脚点周围「沙盘取样窗」要用的区块全部就绪才允许开门（并持续持票）。
     *
     * <p>取样窗是落点周围 48 格见方，跨 3 个区块；这些区块只在开门前这一刻加载，
     * 于是开门后的首帧就是满窗，查看期间也不会再新增区块。</p>
     */
    private boolean windowChunks(Session session) {
        var source = session.to.getChunkSource();
        if (session.window == null) {
            session.windowChunk = new ChunkPos(session.destination.feet());
            source.addRegionTicket(TICKET, session.windowChunk, VIEW_TICKET_RADIUS, session.owner);
            List<CompletableFuture<?>> futures = new ArrayList<>();
            for (int x = -VIEW_TICKET_RADIUS; x <= VIEW_TICKET_RADIUS; x++)
                for (int z = -VIEW_TICKET_RADIUS; z <= VIEW_TICKET_RADIUS; z++)
                    futures.add(source.getChunkFuture(session.windowChunk.x + x, session.windowChunk.z + z,
                            ChunkStatus.FULL, true));
            session.window = CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
        }
        if (!session.window.isDone()) return false;
        session.window.join();
        for (int x = -VIEW_TICKET_RADIUS; x <= VIEW_TICKET_RADIUS; x++)
            for (int z = -VIEW_TICKET_RADIUS; z <= VIEW_TICKET_RADIUS; z++)
                if (source.getChunkNow(session.windowChunk.x + x, session.windowChunk.z + z) == null) return false;
        return true;
    }

    private static RealmGateEntity frame(ServerLevel level, UUID owner, RealmGatePlacement point) {
        RealmGateEntity frame = ArsenalEntityTypes.REALM_GATE.get().create(level);
        frame.configure(owner, point);
        if (!level.addFreshEntity(frame)) throw new IllegalStateException("界门轮廓未能生成");
        return frame;
    }

    /** 门框跟着身体变：每两秒按业主当前全部已启用改造重算流派配比，门的两端一起更新。 */
    private void restyle(Session session, ServerPlayer owner) {
        int style = GateStyle.of(owner);
        for (Entity entity : session.entities) if (entity instanceof RealmGateEntity gate) gate.style(style);
    }

    private boolean near(ServerPlayer player, Session session) {
        return player.serverLevel() == session.from && player.distanceToSqr(session.origin.center()) <= 32 * 32
                || session.to != null && player.serverLevel() == session.to && session.destination != null
                && player.distanceToSqr(session.destination.center()) <= 32 * 32;
    }

    public void close(UUID owner) {
        Session session = sessions.remove(owner);
        if (session == null) return;
        session.preparation.cancel(false);
        session.entities.forEach(Entity::discard);
        session.from.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(session.origin.feet()), 2, owner);
        if (session.to != null && session.targetChunk != null)
            session.to.getChunkSource().removeRegionTicket(TICKET, session.targetChunk, VIEW_TICKET_RADIUS, owner);
        if (session.to != null && session.windowChunk != null)
            session.to.getChunkSource().removeRegionTicket(TICKET, session.windowChunk, VIEW_TICKET_RADIUS, owner);
    }

    /** 凝结前关掉通往该世界的全部门户（含从该世界开出的门），返回关闭数。 */
    public int closeDimension(ResourceLocation dimension) {
        List<UUID> owners = sessions.entrySet().stream()
                .filter(entry -> entry.getValue().from.dimension().location().equals(dimension)
                        || entry.getValue().to != null && entry.getValue().to.dimension().location().equals(dimension))
                .map(Map.Entry::getKey).toList();
        owners.forEach(this::close);
        return owners.size();
    }

    void stop() { List.copyOf(sessions.keySet()).forEach(this::close); }
}
