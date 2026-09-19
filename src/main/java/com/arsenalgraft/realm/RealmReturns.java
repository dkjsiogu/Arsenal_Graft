package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 界门没有净空时提供持续五秒的撤返，撤权与家园坠入虚空则自动安排安全离开。 */
public final class RealmReturns {
    private static final TicketType<UUID> TICKET = TicketType.create("arsenalgraft_realm_return", UUID::compareTo);
    private final MinecraftServer server;
    private final Map<UUID, Request> requests = new LinkedHashMap<>();
    private final Map<UUID, Integer> retries = new LinkedHashMap<>();

    private static final class Request {
        final UUID player;
        final UUID visitor;
        final ResourceLocation from;
        final Vec3 origin;
        final float health;
        final boolean forced;
        final boolean portal;
        RealmArrival arrival;
        CompletableFuture<? extends ServerLevel> preparation;
        ServerLevel level;
        ChunkPos chunk;
        CompletableFuture<Void> chunks;
        int ticks;
        int fallbacks;
        Request(Entity player, UUID visitor, RealmArrival arrival, boolean forced, boolean portal,
                CompletableFuture<? extends ServerLevel> preparation) {
            this.player = player.getUUID(); from = player.level().dimension().location(); origin = player.position();
            this.visitor = visitor; health = player instanceof LivingEntity living ? living.getHealth() : 0;
            this.forced = forced; this.portal = portal; this.arrival = arrival; this.preparation = preparation;
        }
    }

    RealmReturns(MinecraftServer server) { this.server = server; }
    public boolean pending(UUID player) { return requests.containsKey(player); }
    public boolean holds(ResourceLocation dimension) {
        return requests.values().stream().anyMatch(request -> request.from.equals(dimension) || request.arrival.dimension().equals(dimension));
    }

    public static RealmArrival destination(ServerPlayer player) {
        return destination(player.server, player.getUUID(), player.level().dimension().location());
    }

    private static RealmArrival destination(MinecraftServer server, UUID visitor, ResourceLocation from) {
        var worlds = RealmSavedData.get(server);
        RealmArrival arrival = worlds.returnTo(visitor, from);
        if (!usable(server, visitor, from, arrival)) arrival = worlds.nativeReturn(visitor);
        if (!usable(server, visitor, from, arrival)) arrival = new RealmArrival(Level.OVERWORLD.location(), server.overworld().getSharedSpawnPos());
        return arrival;
    }

    private static boolean usable(MinecraftServer server, UUID visitor, ResourceLocation from, RealmArrival arrival) {
        if (arrival == null || arrival.dimension().equals(from)) return false;
        var record = RealmSavedData.get(server).get(arrival.dimension());
        return record != null ? record.mayVisit(visitor)
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, arrival.dimension())) != null;
    }

    public boolean start(ServerPlayer player, boolean forced) {
        return start(player, player.getUUID(), forced, false);
    }

    public boolean fromPortal(Entity traveler) {
        var record = RealmSavedData.get(server).get(traveler.level().dimension().location());
        if (record == null) return false;
        UUID visitor = com.arsenalgraft.rift.conquest.ConquestPvP.attacker(traveler);
        if (visitor == null && traveler instanceof net.minecraft.world.entity.OwnableEntity owned) visitor = owned.getOwnerUUID();
        if (visitor == null && traveler instanceof net.minecraft.world.entity.item.ItemEntity item && item.getOwner() != null)
            visitor = item.getOwner().getUUID();
        return start(traveler, visitor == null ? record.owner() : visitor, false, true);
    }

    private boolean start(Entity player, UUID visitor, boolean forced, boolean portal) {
        if (RealmSavedData.get(server).get(player.level().dimension().location()) == null || requests.containsKey(player.getUUID())) return false;
        if (!forced && ConquestRuntime.battle(visitor) != null) {
            message(player, "return_battle"); return false;
        }
        var arrival = destination(server, visitor, player.level().dimension().location());
        var target = RealmSavedData.get(server).get(arrival.dimension());
        var preparation = target == null ? CompletableFuture.completedFuture(server.getLevel(
                ResourceKey.create(Registries.DIMENSION, arrival.dimension()))) : RealmRuntime.get(server).prepare(target, true);
        if (player instanceof ServerPlayer) RealmRuntime.get(server).gates().close(player.getUUID());
        requests.put(player.getUUID(), new Request(player, visitor, arrival, forced, portal, preparation));
        message(player, forced ? "return_forced" : portal ? "return_portal" : "return_channel");
        return true;
    }

    void tick() {
        for (Request request : List.copyOf(requests.values())) {
            var source = server.getLevel(ResourceKey.create(Registries.DIMENSION, request.from));
            var player = source == null ? null : source.getEntity(request.player);
            if (player == null || !player.isAlive() || !player.level().dimension().location().equals(request.from)) {
                cancel(request.player); continue;
            }
            if (!request.forced && (player.position().distanceToSqr(request.origin) > 1.5 * 1.5
                    || player instanceof LivingEntity living && living.getHealth() < request.health)) {
                message(player, "return_interrupted"); cancel(request.player); continue;
            }
            try { advance(request, player); }
            catch (RuntimeException failure) {
                ArsenalGraft.LOGGER.error("[realm] 安全撤返尚未完成 {}", request.player, failure);
                message(player, "return_failed"); cancel(request.player);
                retries.put(request.player, server.getTickCount() + 200);
            }
        }
        if (server.getTickCount() % 20 != 0) return;
        var online = server.getPlayerList().getPlayers();
        retries.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (var player : online) {
            var record = RealmSavedData.get(server).get(player.level().dimension().location());
            if (record != null && player.isAlive() && server.getTickCount() >= retries.getOrDefault(player.getUUID(), 0)
                    && (!record.mayVisit(player.getUUID()) || record.kind() == RealmRecord.Kind.HOME
                    && player.getY() < player.level().getMinBuildHeight() + 8)) start(player, true);
        }
    }

    private void advance(Request request, Entity player) {
        if (++request.ticks > 1800) throw new IllegalStateException("安全撤返准备超时");
        if (!request.preparation.isDone()) return;
        if (request.level == null) {
            request.level = request.preparation.join();
            if (request.level == null) throw new IllegalStateException("回程世界不可用");
            request.chunk = new ChunkPos(request.arrival.feet());
            var source = request.level.getChunkSource();
            source.addRegionTicket(TICKET, request.chunk, 2, request.player);
            List<CompletableFuture<?>> chunks = new ArrayList<>();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                chunks.add(source.getChunkFuture(request.chunk.x + x, request.chunk.z + z, ChunkStatus.FULL, true));
            request.chunks = CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new));
        }
        if (!request.chunks.isDone() || !request.forced && !request.portal && request.ticks < 100) return;
        request.chunks.join();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (request.level.getChunkSource().getChunkNow(request.chunk.x + x, request.chunk.z + z) == null) return;
        if (!usable(server, request.visitor, request.from, request.arrival)) { fallback(request, player, true); return; }
        Vec3 feet = RealmSafeArrival.find(request.level, request.arrival.feet(), player);
        if (feet == null) { fallback(request, player, false); return; }
        Entity arrived = player;
        if (request.portal) arrived = player.changeDimension(new DimensionTransition(request.level, feet, Vec3.ZERO,
                player.getYRot(), 0, DimensionTransition.PLAY_PORTAL_SOUND.then(DimensionTransition.PLACE_PORTAL_TICKET)));
        else ((ServerPlayer) player).teleportTo(request.level, feet.x, feet.y, feet.z, java.util.Set.of(), player.getYRot(), 0);
        if (arrived == null) { message(player, "return_failed"); cancel(request.player); return; }
        arrived.fallDistance = 0; arrived.setDeltaMovement(Vec3.ZERO); arrived.setPortalCooldown();
        message(player, "returned"); cancel(request.player);
    }

    private void fallback(Request request, Entity player, boolean revoked) {
        RealmArrival arrival = null;
        if (!revoked && request.fallbacks == 0) {
            request.fallbacks = 1;
            var spawn = new RealmArrival(request.level.dimension().location(), request.level.getSharedSpawnPos());
            if (!spawn.equals(request.arrival)) arrival = spawn;
        }
        if (arrival == null && request.fallbacks < 2) {
            request.fallbacks = 2;
            var spawn = new RealmArrival(Level.OVERWORLD.location(), server.overworld().getSharedSpawnPos());
            if (!spawn.equals(request.arrival)) arrival = spawn;
        }
        if (arrival == null) throw new IllegalStateException("回程及出生点附近均没有安全落脚点");
        if (arrival.dimension().equals(request.from)) throw new IllegalStateException("无法返回同一受限世界");
        request.level.getChunkSource().removeRegionTicket(TICKET, request.chunk, 2, request.player);
        message(player, "return_fallback");
        request.arrival = arrival; request.level = null; request.chunk = null; request.chunks = null;
        var target = RealmSavedData.get(server).get(arrival.dimension());
        request.preparation = target == null ? CompletableFuture.completedFuture(server.getLevel(
                ResourceKey.create(Registries.DIMENSION, arrival.dimension()))) : RealmRuntime.get(server).prepare(target, true);
    }

    private static void message(Entity player, String key) {
        if (player instanceof ServerPlayer user) user.displayClientMessage(Component.translatable("realm.arsenalgraft." + key), false);
    }

    public void cancel(UUID player) {
        Request request = requests.remove(player);
        if (request == null) return;
        request.preparation.cancel(false);
        if (request.level != null && request.chunk != null)
            request.level.getChunkSource().removeRegionTicket(TICKET, request.chunk, 2, request.player);
    }
    void stop() { List.copyOf(requests.keySet()).forEach(this::cancel); retries.clear(); }
}
