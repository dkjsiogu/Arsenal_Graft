package com.arsenalgraft.energy;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 搬山扫描器——把一座真实的山脉扫描成一个压缩的 NBT 数据包,
 * 包含可破坏、无方块实体的方块位置与状态；扫描本身不删除源地形。
 *
 * <p>扫描策略:以玩家准星指向的方块为中心,沿视线方向找到第一个非空气方块作为锚点,
 * 然后以锚点为中心扫描一个球形区域(半径可配置,默认 24 格)。
 * 不扫描容器等方块实体和不可破坏方块，避免产出不能忠实还原的结构。</p>
 *
 * <p>压缩:使用 Deflater 对 NBT 数据进行压缩,典型的一座小山(半径 24)约 50-200KB。</p>
 */
public final class MountainScanner {

    private static final int SCAN_RADIUS = 24;
    private static final int MAX_BLOCKS = 100000;

    private MountainScanner() {}

    /**
     * 扫描以 anchor 为中心半径 radius 内的所有方块,返回压缩后的字节数据。
     * 只扫描已加载的区块,不会加载新区块。
     */
    @Nullable
    public static byte[] scan(ServerLevel level, BlockPos anchor, int radius) {
        int r = Math.min(Math.max(8, radius), SCAN_RADIUS);
        int r2 = r * r;

        // 第一遍:收集所有非空气方块,统计出现频率,决定哪些方块需要显式存储
        Map<BlockState, Integer> paletteBuilder = new LinkedHashMap<>();
        List<BlockPos> solidPositions = new ArrayList<>();
        paletteBuilder.put(Blocks.AIR.defaultBlockState(), 0); // 0 = air 保留

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    if (solidPositions.size() >= MAX_BLOCKS) break;
                    BlockPos pos = anchor.offset(dx, dy, dz);
                    if (!level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) continue;
                    solidPositions.add(pos);
                    paletteBuilder.merge(state, 1, Integer::sum);
                }
            }
        }

        if (solidPositions.isEmpty()) return null;

        // 构建调色板:按出现频率排序,最频繁的方块 ID 最小
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> paletteIndex = new HashMap<>();
        palette.add(Blocks.AIR.defaultBlockState()); // 0 = air
        paletteBuilder.entrySet().stream()
                .sorted(Map.Entry.<BlockState, Integer>comparingByValue().reversed())
                .forEach(e -> {
                    int idx = palette.size();
                    palette.add(e.getKey());
                    paletteIndex.put(e.getKey(), idx);
                });

        // 第二遍:写入方块数据
        CompoundTag tag = new CompoundTag();
        tag.putInt("radius", r);
        tag.putInt("anchorX", anchor.getX());
        tag.putInt("anchorY", anchor.getY());
        tag.putInt("anchorZ", anchor.getZ());

        // 调色板
        CompoundTag paletteTag = new CompoundTag();
        for (int i = 0; i < palette.size(); i++) {
            paletteTag.put(String.valueOf(i), NbtUtils.writeBlockState(palette.get(i)));
        }
        tag.put("palette", paletteTag);

        // 方块数据:使用变长编码存储调色板索引
        // 先收集所有索引
        int[] indices = new int[solidPositions.size()];
        int[] posX = new int[solidPositions.size()];
        int[] posY = new int[solidPositions.size()];
        int[] posZ = new int[solidPositions.size()];
        for (int i = 0; i < solidPositions.size(); i++) {
            BlockPos pos = solidPositions.get(i);
            BlockState state = level.getBlockState(pos);
            indices[i] = paletteIndex.getOrDefault(state, 0);
            posX[i] = pos.getX() - anchor.getX();
            posY[i] = pos.getY() - anchor.getY();
            posZ[i] = pos.getZ() - anchor.getZ();
        }

        tag.putIntArray("posX", posX);
        tag.putIntArray("posY", posY);
        tag.putIntArray("posZ", posZ);
        tag.putIntArray("indices", indices);
        tag.putInt("count", solidPositions.size());

        // 压缩
        return compress(tag);
    }

    /**
     * 将压缩数据解压并还原到世界中。
     * @return 实际放置的方块数
     */
    public static int decompress(ServerLevel level, BlockPos origin, byte[] data) {
        CompoundTag tag = decompress(data);
        if (tag == null) return 0;

        // 读取调色板
        CompoundTag paletteTag = tag.getCompound("palette");
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; paletteTag.contains(String.valueOf(i)); i++) {
            palette.add(NbtUtils.readBlockState(level.holderLookup(net.minecraft.core.registries.Registries.BLOCK),
                    paletteTag.getCompound(String.valueOf(i))));
        }
        if (palette.isEmpty()) return 0;

        int[] posX = tag.getIntArray("posX");
        int[] posY = tag.getIntArray("posY");
        int[] posZ = tag.getIntArray("posZ");
        int[] indices = tag.getIntArray("indices");
        int count = tag.getInt("count");

        if (count <= 0 || count > MAX_BLOCKS || posX.length != count || posY.length != count
                || posZ.length != count || indices.length != count) return 0;
        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            int idx = indices[i];
            if (idx < 0 || idx >= palette.size()) return 0;
            BlockState state = palette.get(idx);
            if (state.isAir() || state.hasBlockEntity()) return 0;
            // 存储的是相对旧锚点的偏移，直接加新锚点，不能再次减去旧锚点。
            BlockPos target = relativeTarget(origin, posX[i], posY[i], posZ[i]);
            if (!level.isLoaded(target) || level.isOutsideBuildHeight(target)
                    || !level.getWorldBorder().isWithinBounds(target)) return 0;
            BlockState current = level.getBlockState(target);
            if (current.equals(state)) continue;
            if (!current.isAir() && !current.canBeReplaced()) return 0;
            if (state.getDestroySpeed(level, target) < 0) return 0;
            targets.put(target, state);
            originals.put(target, current);
        }
        List<BlockPos> placed = new ArrayList<>();
        for (var entry : targets.entrySet()) {
            if (!level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                for (BlockPos pos : placed) level.setBlock(pos, originals.get(pos), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                return 0;
            }
            placed.add(entry.getKey());
        }
        return placed.size();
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
            byte[] raw = tmp.toByteArray();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
            deflater.setInput(raw);
            deflater.finish();
            byte[] buf = new byte[8192];
            while (!deflater.finished()) {
                int len = deflater.deflate(buf);
                baos.write(buf, 0, len);
            }
            deflater.end();
            return baos.toByteArray();
        } catch (IOException e) {
            ArsenalGraft.LOGGER.error("Mountain compress failed", e);
            return null;
        }
    }

    @Nullable
    static CompoundTag decompress(byte[] data) {
        if (data.length == 0 || data.length > 4 * 1024 * 1024) return null;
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
