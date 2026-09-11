package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.WorldLossRuntime;
import com.arsenalgraft.rift.conquest.WorldPart;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 新世界中构造一百万真实方块，测量正式清理期间的整服 tick，不额外调用清理器。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestLossPressureAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.conquestLossPressureShot");
    private static final String PREFIX = "conquestLossPressureShot";
    private static final List<LevelChunk> CHUNKS = new ArrayList<>();
    private static final List<Double> TICK_MS = new ArrayList<>();
    private static boolean requested, done, measuring;
    private static int ticks, phase, next, seeded;
    private static long tickStart, cleanupStart;
    private static CompletableFuture<String> pending;
    private ConquestLossPressureAutoShot() {}

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        Minecraft mc = Minecraft.getInstance(); ticks++;
        try {
            if (ticks > 24000) throw new IllegalStateException("清理压力场景超时");
            if (mc.player == null || mc.level == null) {
                if (mc.getOverlay() != null || AutoShotSupport.confirmProceedButton(mc)) return;
                if (!requested && mc.screen instanceof TitleScreen) { requested = true; AutoShotSupport.createFreshWorld(mc, "conquest-loss-pressure"); }
                return;
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                String result = pending.join(); pending = null;
                if ("WAIT".equals(result)) { next = ticks + 2; return; }
                if (result != null) throw new IllegalStateException(result);
                phase++; next = ticks + 5;
            }
            if (ticks < next || mc.getOverlay() != null) return;
            switch (phase) {
                case 0 -> {
                    mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5); mc.options.broadcastOptions();
                    mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                    pending = AutoShotSupport.runOnServer(mc, player -> {
                        player.setGameMode(GameType.SPECTATOR);
                        player.teleportTo(player.serverLevel(), 8.5, 230, 8.5, 0, 70);
                        return null;
                    });
                }
                case 1 -> pending = AutoShotSupport.runOnServer(mc, ConquestLossPressureAutoShot::seed);
                case 2 -> pending = AutoShotSupport.runOnServer(mc, player -> {
                    AutoShotSupport.check(PREFIX, "million_blocks", count() == 1_048_576L, "64 区块 × 4 区段 × 4096 个真实钻石矿");
                    var data = ConquestSavedData.get(player.server);
                    var dimension = player.level().dimension().location();
                    for (int stage = 1; stage <= 6; stage++) data.victory(dimension, stage, List.of(player.getUUID()));
                    data.recordLoss(dimension, "diamond_vein", WorldPart.ALL.get("diamond_vein").frozenTargets());
                    cleanupStart = player.level().getGameTime(); measuring = true;
                    WorldLossRuntime.refresh(player.server); return null;
                });
                case 3 -> pending = AutoShotSupport.runOnServer(mc, ConquestLossPressureAutoShot::measure);
                case 4 -> {
                    AutoShotSupport.grab(mc, PREFIX, "million_blocks_removed");
                    AutoShotSupport.complete(mc, PREFIX, "百万纯目标区段在实际已加载世界中清理，检查物理方块、heightmap、光照及完整服务器 tick；不代表所有稀疏地形或硬件性能");
                    done = true; mc.stop();
                }
                default -> throw new IllegalStateException("未知压力测试阶段");
            }
        } catch (Throwable error) { done = true; measuring = false; AutoShotSupport.fail(mc, PREFIX, error.toString(), mc::stop); }
    }

    private static String seed(ServerPlayer player) {
        if (seeded >= 64) return null;
        int x = -3 + seeded % 8, z = -3 + seeded / 8;
        player.serverLevel().setChunkForced(x, z, true);
        LevelChunk chunk = player.serverLevel().getChunk(x, z);
        for (int y = 128; y < 192; y += 16) {
            int index = chunk.getSectionIndex(y);
            var old = chunk.getSections()[index];
            chunk.getSections()[index] = new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                    Blocks.DIAMOND_ORE.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES), old.getBiomes());
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR));
        chunk.initializeLightSources(); chunk.setUnsaved(true);
        CHUNKS.add(chunk); seeded++;
        return "WAIT";
    }

    private static long count() {
        long[] result = {0};
        for (LevelChunk chunk : CHUNKS) for (int y = 128; y < 192; y += 16) {
            chunk.getSection(chunk.getSectionIndex(y)).getStates().count((state, count) -> {
                if (state.is(Blocks.DIAMOND_ORE)) result[0] += count;
            });
        }
        return result[0];
    }

    private static String measure(ServerPlayer player) {
        if (WorldLossRuntime.queuedChunks() > 0 || CHUNKS.stream().anyMatch(chunk -> !chunk.isLightCorrect())) return "WAIT";
        measuring = false;
        AutoShotSupport.check(PREFIX, "physical_cleanup", count() == 0, "直接读取区段调色板，目标真实计数为零");
        AutoShotSupport.check(PREFIX, "heightmap_cleanup", CHUNKS.stream().allMatch(chunk -> chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8) < 128),
                "heightmap 不再把删除的百万方块当作地表");
        var sorted = TICK_MS.stream().sorted().toList();
        if (sorted.isEmpty()) return "没有取得服务器 tick 样本";
        JsonObject result = new JsonObject(); result.addProperty("blocks_removed", 1_048_576);
        result.addProperty("cleanup_ticks", player.level().getGameTime() - cleanupStart);
        result.addProperty("samples", sorted.size()); result.addProperty("mean_tick_ms", sorted.stream().mapToDouble(Double::doubleValue).average().orElseThrow());
        result.addProperty("p95_tick_ms", sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * 0.95))));
        result.addProperty("p99_tick_ms", sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * 0.99))));
        result.addProperty("max_tick_ms", sorted.getLast());
        try { Files.createDirectories(Path.of("validation")); Files.writeString(Path.of("validation/conquest-loss-pressure.json"), result.toString(), StandardCharsets.UTF_8); }
        catch (java.io.IOException error) { return error.toString(); }
        AutoShotSupport.check(PREFIX, "cleanup_completed", true, result.toString());
        CHUNKS.forEach(chunk -> player.serverLevel().setChunkForced(chunk.getPos().x, chunk.getPos().z, false));
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTick(ServerTickEvent.Pre event) { if (ENABLED && measuring) tickStart = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTick(ServerTickEvent.Post event) {
        if (ENABLED && measuring && tickStart > 0) TICK_MS.add((System.nanoTime() - tickStart) / 1_000_000.0);
    }
}
