package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.zip.Inflater;

/**
 * 搬山扫描器——把一座真实的山脉扫描成一个压缩的 NBT 数据包,
 * 包含可破坏、无方块实体的方块位置与状态；扫描本身不删除源地形。
 *
 * <p>扫描策略:以玩家准星指向的方块为中心,沿视线方向找到第一个非空气方块作为锚点,
 * 然后以锚点为中心按 tick 预算分片扫描球形区域(半径可配置,默认 24 格)，跳过全空气区段。
 * 不扫描容器等方块实体和不可破坏方块；存储采用单层 GZIP（解压同时兼容旧版双重压缩格式）。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class MountainScanner {

    private static final int SCAN_RADIUS = 24;
    private static final int MAX_BLOCKS = 100000;

    private static final int BUDGET = 4096;
    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Map<MinecraftServer, WorkQueue> QUEUES = new IdentityHashMap<>();

    private MountainScanner() {}

    public record ScanResult(byte[] data, int count) {}

    private abstract static class Job {
        boolean done;
        abstract int advance(int budget);
        void fail() { done = true; }
        void stop() { done = true; }
    }

    private static final class WorkQueue {
        final Deque<Job> jobs = new ArrayDeque<>();
        int tick = -1;
        int remaining;
        boolean running;

        void run(int now) {
            if (running) return;
            if (tick != now) {
                tick = now;
                remaining = BUDGET;
            }
            running = true;
            try {
                while (remaining > 0 && !jobs.isEmpty()) {
                    Job job = jobs.peek();
                    try {
                        remaining -= Math.max(1, job.advance(remaining));
                    } catch (RuntimeException ex) {
                        ArsenalGraft.LOGGER.error("Mountain job failed", ex);
                        remaining = 0;
                        job.fail();
                    }
                    if (job.done) jobs.remove();
                }
            } finally {
                running = false;
            }
        }
    }

    private static void submit(ServerLevel level, Job job) {
        MinecraftServer server = level.getServer();
        WorkQueue queue = QUEUES.computeIfAbsent(server, ignored -> new WorkQueue());
        queue.jobs.add(job);
        queue.run(server.getTickCount());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        WorkQueue queue = QUEUES.get(event.getServer());
        if (queue != null) queue.run(event.getServer().getTickCount());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        WorkQueue queue = QUEUES.remove(event.getServer());
        if (queue != null) queue.jobs.forEach(Job::stop);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        QUEUES.remove(event.getServer());
    }

    public static void capture(ServerLevel level, BlockPos anchor, int radius, Consumer<ScanResult> complete) {
        submit(level, new Capture(level, anchor, radius, complete));
    }

    @Nullable
    public static byte[] scan(ServerLevel level, BlockPos anchor, int radius) {
        Capture capture = new Capture(level, anchor, radius, null);
        capture.advance(Integer.MAX_VALUE);
        return capture.result == null ? null : capture.result.data();
    }

    private static final class Capture extends Job {
        final ServerLevel level;
        final BlockPos anchor;
        final int radius;
        final Consumer<ScanResult> complete;
        final Map<BlockState, Integer> palette = new LinkedHashMap<>();
        final IntArrayList xs = new IntArrayList(), ys = new IntArrayList(), zs = new IntArrayList();
        final IntArrayList indices = new IntArrayList();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final Iterator<BlockPos> sections;
        BlockPos section;
        int cell;
        ScanResult result;

        Capture(ServerLevel level, BlockPos anchor, int requestedRadius, @Nullable Consumer<ScanResult> complete) {
            this.level = level;
            this.anchor = anchor.immutable();
            this.radius = Math.clamp(requestedRadius, 8, SCAN_RADIUS);
            this.complete = complete;
            sections = BlockPos.betweenClosed((anchor.getX() - radius) >> 4, (anchor.getY() - radius) >> 4,
                    (anchor.getZ() - radius) >> 4, (anchor.getX() + radius) >> 4, (anchor.getY() + radius) >> 4,
                    (anchor.getZ() + radius) >> 4).iterator();
            palette.put(Blocks.AIR.defaultBlockState(), 0);
            // 触发压缩的本次破坏可能在下个分片前拆掉锚点方块，需在构造时先记录。
            if (level.isLoaded(anchor)) record(anchor, level.getBlockState(anchor));
        }

        private void record(BlockPos at, BlockState state) {
            if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, at) < 0) return;
            indices.add(palette.computeIfAbsent(state, ignored -> palette.size()).intValue());
            xs.add(at.getX() - anchor.getX());
            ys.add(at.getY() - anchor.getY());
            zs.add(at.getZ() - anchor.getZ());
        }

        @Override
        int advance(int budget) {
            int used = 0;
            while (section != null || sections.hasNext()) {
                if (section == null) {
                    section = sections.next();
                    cell = 0;
                }
                LevelChunk chunk = level.getChunkSource().getChunkNow(section.getX(), section.getZ());
                int sy = section.getY();
                if (chunk != null && sy >= level.getMinSection() && sy < level.getMaxSection()
                        && !chunk.getSection(level.getSectionIndexFromSectionY(sy)).hasOnlyAir()) {
                    while (cell < 4096) {
                        int x = (section.getX() << 4) + (cell & 15);
                        int y = (sy << 4) + (cell >> 8);
                        int z = (section.getZ() << 4) + ((cell >> 4) & 15);
                        pos.set(x, y, z);
                        if (!pos.equals(anchor) && pos.distSqr(anchor) <= radius * radius) {
                            if (used == budget) return used;
                            used++;
                            record(pos, chunk.getBlockState(pos));
                        }
                        cell++;
                    }
                }
                section = null;
            }
            done = true;
            if (!indices.isEmpty()) {
                CompoundTag tag = new CompoundTag();
                tag.putInt("radius", radius);
                tag.putInt("anchorX", anchor.getX());
                tag.putInt("anchorY", anchor.getY());
                tag.putInt("anchorZ", anchor.getZ());
                CompoundTag states = new CompoundTag();
                palette.forEach((state, index) -> states.put(index.toString(), NbtUtils.writeBlockState(state)));
                tag.put("palette", states);
                tag.putIntArray("posX", xs.toIntArray());
                tag.putIntArray("posY", ys.toIntArray());
                tag.putIntArray("posZ", zs.toIntArray());
                tag.putIntArray("indices", indices.toIntArray());
                tag.putInt("count", indices.size());
                byte[] bytes = compress(tag);
                if (bytes != null) {
                    result = new ScanResult(bytes, indices.size());
                    if (complete != null) complete.accept(result);
                }
            }
            return used;
        }
    }

    public static void deploy(ServerLevel level, BlockPos origin, byte[] data, BooleanSupplier valid, IntConsumer complete) {
        submit(level, new Deployment(level, origin, data, valid, complete));
    }

    public static int decompress(ServerLevel level, BlockPos origin, byte[] data) {
        Deployment job = new Deployment(level, origin, data, () -> true, null);
        while (!job.done) job.advance(Integer.MAX_VALUE);
        return job.placed.size();
    }

    private record Placement(BlockPos pos, BlockState original, BlockState target) {}

    static final class Deployment extends Job {
        final LevelAccessor level;
        final BlockPos origin;
        final BooleanSupplier valid;
        final IntConsumer complete;
        final List<BlockState> palette = new ArrayList<>();
        final List<Placement> plan = new ArrayList<>(), placed = new ArrayList<>();
        final Set<BlockPos> seen = new HashSet<>();
        int[] xs, ys, zs, indices;
        int checked, written;
        boolean rollingBack;

        Deployment(LevelAccessor level, BlockPos origin, byte[] data, BooleanSupplier valid, @Nullable IntConsumer complete) {
            this.level = level;
            this.origin = origin.immutable();
            this.valid = valid;
            this.complete = complete;
            CompoundTag tag = decompress(data);
            if (tag == null) {
                done = true;
                return;
            }
            xs = tag.getIntArray("posX");
            ys = tag.getIntArray("posY");
            zs = tag.getIntArray("posZ");
            indices = tag.getIntArray("indices");
            int count = tag.getInt("count");
            if (count <= 0 || count > MAX_BLOCKS || xs.length != count || ys.length != count
                    || zs.length != count || indices.length != count) {
                done = true;
                return;
            }
            CompoundTag states = tag.getCompound("palette");
            var lookup = level.holderLookup(net.minecraft.core.registries.Registries.BLOCK);
            for (int i = 0; states.contains(String.valueOf(i)); i++) {
                palette.add(NbtUtils.readBlockState(lookup, states.getCompound(String.valueOf(i))));
            }
        }

        boolean available(BlockPos pos) {
            return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)
                    && level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        }

        boolean check(int i) {
            int index = indices[i];
            if (index < 0 || index >= palette.size()) return false;
            BlockState target = palette.get(index);
            BlockPos pos = relativeTarget(origin, xs[i], ys[i], zs[i]);
            if (target.isAir() || target.hasBlockEntity() || !available(pos) || !seen.add(pos)) return false;
            BlockState current = level.getBlockState(pos);
            if (current != target) {
                if (!current.isAir() && !current.canBeReplaced()) return false;
                if (current.hasBlockEntity() || target.getDestroySpeed(level, pos) < 0) return false;
            }
            plan.add(new Placement(pos, current, target));
            return true;
        }

        boolean write(Placement p) {
            if (!available(p.pos()) || level.getBlockState(p.pos()) != p.original()) return false;
            if (p.original() == p.target()) return true;
            if (!level.setBlock(p.pos(), p.target(), UPDATE_FLAGS)) return false;
            placed.add(p);
            return true;
        }

        void undoLast() {
            Placement p = placed.removeLast();
            if (level.getBlockState(p.pos()) == p.target()) level.setBlock(p.pos(), p.original(), UPDATE_FLAGS);
        }

        @Override
        int advance(int budget) {
            if (done) return 0;
            if (!rollingBack && !valid.getAsBoolean()) rollingBack = true;
            int used = 0;
            while (used < budget && !rollingBack && checked < indices.length) {
                used++;
                if (!check(checked++)) rollingBack = true;
            }
            int writes = 0;
            while (writes < budget && !rollingBack && checked == indices.length && written < plan.size()) {
                writes++;
                if (!write(plan.get(written++))) rollingBack = true;
            }
            used = Math.max(used, writes);
            if (!rollingBack && checked == indices.length && written == plan.size()) {
                if (valid.getAsBoolean()) {
                    done = true;
                    if (complete != null && !placed.isEmpty()) complete.accept(placed.size());
                } else rollingBack = true;
            }
            if (rollingBack) {
                while (used < budget && !placed.isEmpty()) {
                    undoLast();
                    used++;
                }
                done = placed.isEmpty();
            }
            return used;
        }

        @Override
        void fail() {
            rollingBack = true;
        }

        @Override
        void stop() {
            while (!placed.isEmpty()) undoLast();
            done = true;
        }
    }

    static BlockPos relativeTarget(BlockPos origin, int x, int y, int z) {
        return origin.offset(x, y, z);
    }

    /** 返回压缩快照的真实方块数，而不是压缩后的字节长度。 */
    public static int blockCount(byte[] data) {
        CompoundTag tag = decompress(data);
        return tag == null ? 0 : tag.getInt("count");
    }

    /** 从玩家视线方向找到第一个非空气方块作为锚点。 */
    @Nullable
    public static BlockPos findAnchor(ServerPlayer player, int maxDistance) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        ServerLevel level = player.serverLevel();

        for (int d = 0; d <= maxDistance; d++) {
            BlockPos pos = BlockPos.containing(eye.x + look.x * d, eye.y + look.y * d, eye.z + look.z * d);
            if (!level.isLoaded(pos)) break;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0) {
                return pos;
            }
        }
        return null;
    }

    static byte[] compress(CompoundTag tag) {
        try {
            ByteArrayOutputStream tmp = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, tmp);
            return tmp.toByteArray();
        } catch (IOException e) {
            ArsenalGraft.LOGGER.error("Mountain compress failed", e);
            return null;
        }
    }

    @Nullable
    static CompoundTag decompress(byte[] data) {
        if (data == null || data.length < 2 || data.length > 4 * 1024 * 1024) return null;
        if ((data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b) {
            try {
                return NbtIo.readCompressed(new ByteArrayInputStream(data), NbtAccounter.create(16 * 1024 * 1024));
            } catch (IOException | RuntimeException invalid) {
                return null;
            }
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (!inflater.finished()) {
                int len = inflater.inflate(buf);
                if (len == 0 || baos.size() + len > 16 * 1024 * 1024) return null;
                baos.write(buf, 0, len);
            }
            return NbtIo.readCompressed(new ByteArrayInputStream(baos.toByteArray()), NbtAccounter.create(16 * 1024 * 1024));
        } catch (Exception e) {
            ArsenalGraft.LOGGER.error("Mountain decompress failed", e);
            return null;
        } finally {
            inflater.end();
        }
    }

    public static String digest(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
