package com.arsenalgraft.realm;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 全服一次准备一个入口，区块生成异步完成后才开放穿越。 */
final class RealmWarmup {
    private static final TicketType<UUID> TICKET = TicketType.create("arsenalgraft_realm_arrival", UUID::compareTo);
    private final Map<UUID, Request> queue = new LinkedHashMap<>();
    private Request working;

    private static final class Request {
        final RealmRecord record;
        final List<CompletableFuture<RealmServerLevel>> results = new ArrayList<>();
        RealmServerLevel level;
        ChunkPos center;
        CompletableFuture<Void> chunks;
        int ticks;
        boolean recovery;
        Request(RealmRecord record) { this.record = record; }
    }

    CompletableFuture<RealmServerLevel> prepare(RealmRecord record, boolean recovery) {
        Request request = queue.computeIfAbsent(record.id(), ignored -> new Request(record));
        var result = new CompletableFuture<RealmServerLevel>();
        request.results.add(result); request.recovery |= recovery;
        return result;
    }

    boolean holds(RealmRecord record) { return queue.containsKey(record.id()); }

    void tick(MinecraftServer server, RealmRuntime runtime) {
        queue.values().removeIf(request -> request != working && request.results.stream().allMatch(CompletableFuture::isDone));
        if (working == null) working = queue.values().stream().findFirst().orElse(null);
        if (working == null) return;
        if (working.results.stream().allMatch(CompletableFuture::isDone)) { finish(); return; }
        if (working.level == null && !working.recovery && runtime.activeCount() >= RealmRuntime.MAX_ACTIVE)
            working = queue.values().stream().filter(request -> request.recovery).findFirst().orElse(working);
        Request request = working;
        try {
            if (request.level == null) {
                request.level = runtime.wake(request.record, request.recovery);
                if (request.level == null) return;
                var source = request.level.getChunkSource();
                request.center = new ChunkPos(request.level.getSharedSpawnPos());
                source.addRegionTicket(TICKET, request.center, 2, request.record.id());
                List<CompletableFuture<?>> futures = new ArrayList<>();
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                    futures.add(source.getChunkFuture(request.center.x + x, request.center.z + z, ChunkStatus.FULL, true));
                request.chunks = CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
            }
            if (++request.ticks > 1200) throw new IllegalStateException("界门入口准备超时");
            if (!request.chunks.isDone()) return;
            request.chunks.join();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                if (request.level.getChunkSource().getChunkNow(request.center.x + x, request.center.z + z) == null) return;
            RealmLanding.initialize(request.level, request.record);
            RealmSavedData.get(server).flush(server);
            request.results.forEach(result -> result.complete(request.level));
            finish();
        } catch (RuntimeException failure) {
            request.results.forEach(result -> result.completeExceptionally(failure));
            finish();
        }
    }

    private void finish() {
        if (working.level != null) working.level.getChunkSource().removeRegionTicket(
                TICKET, working.center, 2, working.record.id());
        queue.remove(working.record.id()); working = null;
    }

    void stop() {
        for (Request request : List.copyOf(queue.values())) {
            request.results.forEach(result -> result.completeExceptionally(new IllegalStateException("服务器正在保存，界门可在重开后继续准备")));
            if (request == working) finish();
        }
        queue.clear();
    }
}
