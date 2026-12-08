package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.event.BodyMiningHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ObjIntConsumer;

/**
 * Demolishes a large volume of terrain (a whole mountain) without killing the tick rate, by
 * processing it in per-tick batches. Uses low-flag {@code setBlock} (no neighbour updates) and
 * condenses loot into whole stacks instead of spawning thousands of item entities.
 *
 * <p>This is what lets a single mine action level a real mountain: the mechanical smash drops the
 * condensed loot at the crater, the magic extract phases it into the player's inventory, the flesh
 * devour discards it into biomass.</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class TerrainDemolisher {

    /** Loot handling for the demolished volume. */
    public enum Mode {
        /** Drop condensed loot at the crater centre (mechanical smash). */
        DROP,
        /** Remove the blocks and discard their loot; the organ mints its own result
         *  (flesh biomass, magic compressed structure). */
        CONSUME
    }

    private static final int MAX_BLOCKS_PER_TICK = 4000;
    private static final int SET_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Map<MinecraftServer, Deque<Job>> JOBS = new IdentityHashMap<>();

    private TerrainDemolisher() {}

    /**
     * Queues a spherical demolition centred on {@code center} with the given {@code radius}.
     * Positions are broken nearest-first so the crater grows outward naturally.
     *
     * @param onComplete called on the server thread with the actual number of solid blocks removed.
     */
    public static void demolishSphere(@Nonnull ServerLevel level, @Nonnull ServerPlayer player,
                                      @Nonnull BlockPos center, int radius, @Nonnull Mode mode,
                                      @Nonnull ObjIntConsumer<ServerPlayer> onComplete) {
        List<BlockPos> positions = sphere(center, radius);
        JOBS.computeIfAbsent(level.getServer(), server -> new ArrayDeque<>())
                .add(new Job(level, player.getUUID(), positions, mode, center, onComplete));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Deque<Job> jobs = JOBS.get(event.getServer());
        Job job = jobs == null ? null : jobs.peek();
        if (job == null || job.level.getServer() != event.getServer()) {
            return;
        }
        int processed = 0;
        while (job.index < job.positions.size() && processed < MAX_BLOCKS_PER_TICK) {
            ServerPlayer player = job.player();
            if (player == null) {
                job.index = job.positions.size();
                break;
            }
            BlockPos pos = job.positions.get(job.index++);
            processed++;
            BlockState state = job.level.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || state.getDestroySpeed(job.level, pos) < 0.0F) {
                continue;
            }
            if (!job.level.mayInteract(player, pos) || !BodyMiningHandler.mayBreak(job.level, pos, state, player)
                    || job.player() != player || job.level.getBlockState(pos) != state) {
                continue;
            }
            List<ItemStack> drops = List.of();
            if (job.mode != Mode.CONSUME) {
                drops = Block.getDrops(state, job.level, pos, null,
                        player, player.getMainHandItem());
            }
            if (job.level.setBlock(pos, Blocks.AIR.defaultBlockState(), SET_BLOCK_FLAGS)) {
                for (ItemStack drop : drops) {
                    if (!drop.isEmpty()) job.collected.merge(drop.getItem(), drop.getCount(), Integer::sum);
                }
                job.broken++;
            }
        }
        if (job.index >= job.positions.size()) {
            jobs.remove();
            if (jobs.isEmpty()) JOBS.remove(event.getServer());
            job.finish();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        JOBS.remove(event.getServer());
    }

    private static List<BlockPos> sphere(BlockPos center, int radius) {
        List<BlockPos> positions = new ArrayList<>();
        int r2 = radius * radius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= r2) {
                        positions.add(center.offset(dx, dy, dz));
                    }
                }
            }
        }
        positions.sort((a, b) -> Double.compare(a.distSqr(center), b.distSqr(center)));
        return positions;
    }

    private static final class Job {
        private final ServerLevel level;
        private final UUID playerId;
        private final List<BlockPos> positions;
        private final Mode mode;
        private final BlockPos center;
        private final ObjIntConsumer<ServerPlayer> onComplete;
        private final Map<Item, Integer> collected = new HashMap<>();
        private int index;
        private int broken;

        private Job(ServerLevel level, UUID playerId, List<BlockPos> positions, Mode mode,
                    BlockPos center, ObjIntConsumer<ServerPlayer> onComplete) {
            this.level = level;
            this.playerId = playerId;
            this.positions = positions;
            this.mode = mode;
            this.center = center;
            this.onComplete = onComplete;
        }

        @Nullable
        private ServerPlayer player() {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
            return player != null && player.serverLevel() == level ? player : null;
        }

        private void finish() {
            ServerPlayer player = player();
            if (mode != Mode.CONSUME) {
                deliverLoot();
            }
            if (player != null) {
                onComplete.accept(player, broken);
            }
        }

        private void deliverLoot() {
            for (Map.Entry<Item, Integer> entry : collected.entrySet()) {
                int remaining = entry.getValue();
                int maxStack = new ItemStack(entry.getKey()).getMaxStackSize();
                while (remaining > 0) {
                    int count = Math.min(remaining, maxStack);
                    remaining -= count;
                    Block.popResource(level, center, new ItemStack(entry.getKey(), count));
                }
            }
        }
    }
}
