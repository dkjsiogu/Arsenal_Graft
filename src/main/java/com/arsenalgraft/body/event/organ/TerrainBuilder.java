package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nonnull;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Re-materialises a volume of blocks (a phase-compressed structure) over per-tick batches, the
 * inverse of {@link TerrainDemolisher}. Only fills air / replaceable positions so a redeployed
 * mountain rises into open space instead of erasing whatever is already there.
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class TerrainBuilder {

    private static final int MAX_BLOCKS_PER_TICK = 4000;
    private static final int SET_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Map<MinecraftServer, Deque<Job>> JOBS = new IdentityHashMap<>();

    private TerrainBuilder() {}

    /**
     * Queues a spherical build of {@code block} centred on {@code center}, filled inside-out.
     *
     * @param onComplete called on the server thread with the number of blocks actually placed.
     */
    public static void buildSphere(@Nonnull ServerLevel level, @Nonnull BlockPos center, int radius,
                                   @Nonnull BlockState block, @Nonnull IntConsumer onComplete) {
        JOBS.computeIfAbsent(level.getServer(), server -> new ArrayDeque<>())
                .add(new Job(level, sphere(center, radius), block, onComplete));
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
            BlockPos pos = job.positions.get(job.index++);
            processed++;
            BlockState current = job.level.getBlockState(pos);
            if (!current.isAir() && !current.canBeReplaced()) {
                continue;
            }
            if (job.level.setBlock(pos, job.block, SET_BLOCK_FLAGS)) job.placed++;
        }
        if (job.index >= job.positions.size()) {
            jobs.remove();
            if (jobs.isEmpty()) JOBS.remove(event.getServer());
            job.onComplete.accept(job.placed);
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
        private final List<BlockPos> positions;
        private final BlockState block;
        private final IntConsumer onComplete;
        private int index;
        private int placed;

        private Job(ServerLevel level, List<BlockPos> positions, BlockState block, IntConsumer onComplete) {
            this.level = level;
            this.positions = positions;
            this.block = block;
            this.onComplete = onComplete;
        }
    }
}
