package com.arsenalgraft.realm;

import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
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
        int ticks;
        boolean ready;
        Session(ServerPlayer player, RealmGatePlacement origin, RealmRecord target, RealmArrival arrival,
                CompletableFuture<? extends ServerLevel> preparation) {
            owner = player.getUUID(); from = player.serverLevel(); this.origin = origin;
            targetRecord = target; returnArrival = arrival; this.preparation = preparation;
            frame = frame(from, owner, origin); entities.add(frame);
        }
    }

    RealmGates(MinecraftServer server) { this.server = server; }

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

    public boolean holds(ResourceLocation dimension) {
        return sessions.values().stream().anyMatch(session -> session.from.dimension().location().equals(dimension)
                || session.to != null && session.to.dimension().location().equals(dimension));
    }

    public int count() { return sessions.size(); }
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
            if (session.ready) continue;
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
            source.addRegionTicket(TICKET, session.targetChunk, 2, session.owner);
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
        if (session.destination == null || !session.origin.clear(session.from))
            throw new IllegalStateException("界门两端没有可用净空，建筑保持原状");
        RealmGateEntity back = frame(session.to, session.owner,
                new RealmGatePlacement(session.destination.feet(), session.destination.normal().getOpposite()));
        back.state(100, true); session.entities.add(back);
        if (RealmPortalBridge.available()) session.entities.addAll(ImmersiveRealmPortals.openPrivate(
                session.from, session.origin, session.to, session.destination, session.owner));
        session.frame.state(100, true); session.ready = true;
        session.from.playSound(null, session.origin.feet(), SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.55f, 1.2f);
        RealmControl.message(server.getPlayerList().getPlayer(session.owner), RealmPortalBridge.available() ? "gate_open" : "gate_interact");
    }

    private static RealmGateEntity frame(ServerLevel level, UUID owner, RealmGatePlacement point) {
        RealmGateEntity frame = ArsenalEntityTypes.REALM_GATE.get().create(level);
        frame.configure(owner, point);
        if (!level.addFreshEntity(frame)) throw new IllegalStateException("界门轮廓未能生成");
        return frame;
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
            session.to.getChunkSource().removeRegionTicket(TICKET, session.targetChunk, 2, owner);
    }

    void stop() { List.copyOf(sessions.keySet()).forEach(this::close); }
}
