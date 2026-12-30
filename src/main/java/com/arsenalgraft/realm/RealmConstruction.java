package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 已付款施工全服逐单执行；区块可靠保存后才提交世界序号与完成凭据。 */
public final class RealmConstruction {
    private static final TicketType<UUID> TICKET = TicketType.create("arsenalgraft_realm_work", UUID::compareTo);
    private final MinecraftServer server;
    private final Map<UUID, Integer> retryAt = new HashMap<>();
    private RealmWorkLedger.Work work;
    private RealmServerLevel level;
    private CompletableFuture<?> ready;
    private int cursor, waited;

    RealmConstruction(MinecraftServer server) { this.server = server; }

    public static boolean isBlockShapingMode(String mode) {
        return mode != null && java.util.Set.of("terrain", "bridge", "platform", "mountain").contains(mode);
    }

    public static boolean locked(ServerLevel level, BlockPos pos) {
        var record = RealmSavedData.get(level.getServer()).get(level.dimension().location());
        var pending = record == null ? null : ConquestSavedData.get(level.getServer()).realmWorks().pending(record.id());
        return pending != null && isBlockShapingMode(pending.mode()) && pending.contains(pos);
    }

    boolean holds(RealmRecord record) { return ConquestSavedData.get(server).realmWorks().pending(record.id()) != null; }
    int progress(UUID id) { return work != null && work.id().equals(id) ? cursor : 0; }

    void tick() {
        if (work == null) work = ConquestSavedData.get(server).realmWorks().pending().stream()
                .filter(value -> retryAt.getOrDefault(value.id(), 0) <= server.getTickCount()).findFirst().orElse(null);
        if (work == null) return;
        try {
            RealmRecord record = RealmSavedData.get(server).get(work.world());
            if (record == null || record.kind() != RealmRecord.Kind.HOME) throw new IllegalStateException("施工家园不存在");
            if (record.editSequence() >= work.sequence()) { complete(); return; }
            if (record.editSequence() + 1 != work.sequence()) throw new IllegalStateException("施工序号不连续");
            if (level == null) {
                level = RealmRuntime.get(server).wake(record, true);
                ChunkPos chunk = new ChunkPos(work.anchor());
                level.getChunkSource().addRegionTicket(TICKET, chunk, 2, work.id());
                ready = level.getChunkSource().getChunkFuture(chunk.x, chunk.z, ChunkStatus.FULL, true);
            }
            if (++waited > 1200) throw new IllegalStateException("施工区块准备超时");
            if (!ready.isDone()) return;
            ready.join();
            ChunkPos pos = new ChunkPos(work.anchor());
            if (level.getChunkSource().getChunkNow(pos.x, pos.z) == null) return;
            if (work.mode().equals("terrain")) {
                int end = Math.min(work.size(), cursor + 32);
                for (; cursor < end; cursor++) {
                    int cell = work.cell(cursor); BlockPos target = work.position(cell);
                    BlockState wanted = terrain(cell);
                    if (level.getBlockState(target).equals(wanted)) continue;
                    if (!level.getBlockState(target).isAir()) throw new IllegalStateException("已付款的施工位置被其他方块占据");
                    if (!level.placeForWork(target, wanted)) throw new IllegalStateException("施工方块未能放置");
                }
                if (cursor < work.size()) return;
            } else applySetting(record);
            level.save(null, true, false);
            long previous = record.editSequence(); record.editSequence(work.sequence());
            try { RealmSavedData.get(server).flush(server); }
            catch (RuntimeException failure) { record.editSequence(previous); throw failure; }
            level.playSound(null, work.anchor().above(3), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 0.8f);
            var player = server.getPlayerList().getPlayer(work.payer());
            if (player != null) RealmControl.message(player, "work_complete");
            complete();
        } catch (RuntimeException failure) {
            ArsenalGraft.LOGGER.error("[realm] 家园施工保存未完成，保留订单 {} 并延后重试", work.id(), failure);
            retryAt.put(work.id(), server.getTickCount() + 200); release();
        }
    }

    static BlockState terrain(int cell) { return (cell / 256 == 2 ? Blocks.DIRT : Blocks.COBBLESTONE).defaultBlockState(); }

    private void applySetting(RealmRecord record) {
        String mode = work.mode();
        var rules = level.getGameRules();
        switch (mode) {
            case "day", "night", "cycle" -> {
                rules.getRule(GameRules.RULE_DAYLIGHT).set(mode.equals("cycle"), server);
                if (!mode.equals("cycle")) level.setDayTime(mode.equals("day") ? 6000 : 18000);
            }
            case "clear", "rain", "weather" -> {
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(mode.equals("weather"), server);
                level.setWeatherParameters(mode.equals("clear") ? Integer.MAX_VALUE : 0,
                        mode.equals("weather") ? 6000 : Integer.MAX_VALUE, mode.equals("rain"), false);
            }
            case "light", "heavy", "flow" -> record.field(new RealmFields.Field(work.anchor(), mode, work.direction()));
            case "off" -> record.removeField(work.anchor());
            default -> {
                if (!mode.startsWith("biome:")) throw new IllegalStateException("未知的家园改造类型");
                var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(
                        ResourceKey.create(Registries.BIOME, ResourceLocation.parse(mode.substring(6))));
                var chunk = level.getChunkAt(work.anchor());
                chunk.fillBiomesFromNoise((x, y, z, sampler) -> biome, level.getChunkSource().randomState().sampler());
                chunk.setUnsaved(true);
                level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
            }
        }
    }

    private void complete() {
        var data = ConquestSavedData.get(server);
        data.realmWorks().complete(work.id());
        try { data.flush(server); }
        catch (RuntimeException failure) { data.realmWorks().retry(work.id()); throw failure; }
        retryAt.remove(work.id()); release();
    }

    private void release() {
        if (level != null) level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(work.anchor()), 2, work.id());
        work = null; level = null; ready = null; cursor = 0; waited = 0;
    }

    void stop() { if (work != null) release(); }
}
