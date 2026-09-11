package com.arsenalgraft.rift.model;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongMaps;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 原部件旋转体与四分之一格碰撞；空腔和斜向部件不再被整格包围盒填满。 */
public final class CoreModelGeometry {
    private static final Map<Long, VoxelShape> SHAPES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, VoxelShape> eldest) { return size() > 2048; }
    };
    private final List<Box> solids;
    private final Map<Long, List<Box>> sections;
    private final AABB bounds;
    private volatile Long2LongMap occupied;

    public CoreModelGeometry(List<CoreModelAsset.Part> parts) {
        List<Box> all = parts.stream().map(Box::new).toList();
        bounds = all.stream().map(box -> box.bounds).reduce(AABB::minmax).orElseThrow();
        solids = all.stream().filter(box -> !box.part.fullBright()
                        && Math.min(box.part.sx(), Math.min(box.part.sy(), box.part.sz())) >= 0.25f)
                .sorted(Comparator.comparingDouble((Box box) -> box.part.sx() * box.part.sy() * box.part.sz()).reversed()).toList();
        Map<Long, List<Box>> index = new HashMap<>();
        for (Box box : solids) {
            AABB b = box.bounds;
            for (int x = floor(b.minX) >> 4; x <= floor(b.maxX) >> 4; x++) {
                for (int y = floor(b.minY) >> 4; y <= floor(b.maxY) >> 4; y++) {
                    for (int z = floor(b.minZ) >> 4; z <= floor(b.maxZ) >> 4; z++) {
                        index.computeIfAbsent(BlockPos.asLong(x, y, z), ignored -> new ArrayList<>()).add(box);
                    }
                }
            }
        }
        index.replaceAll((key, value) -> List.copyOf(value));
        sections = Map.copyOf(index);
    }

    public AABB bounds() { return bounds; }

    /** 施工线程一次性生成占用表；碰撞查询可以先按所在区段即时计算。 */
    public Long2LongMap occupied() {
        Long2LongMap result = occupied;
        if (result != null) return result;
        synchronized (this) {
            if (occupied != null) return occupied;
            var cells = new Long2LongOpenHashMap();
            for (Box box : solids) {
                AABB b = box.bounds;
                for (int y = floor(b.minY); y < Math.ceil(b.maxY); y++) {
                    for (int z = floor(b.minZ); z < Math.ceil(b.maxZ); z++) {
                        for (int x = floor(b.minX); x < Math.ceil(b.maxX); x++) {
                            long key = BlockPos.asLong(x, y, z), previous = cells.get(key);
                            if (previous == -1L) continue;
                            long mask = previous | box.mask(x, y, z);
                            if (mask != 0) cells.put(key, mask);
                        }
                    }
                }
            }
            occupied = Long2LongMaps.unmodifiable(cells);
            return occupied;
        }
    }

    public long mask(int x, int y, int z) {
        Long2LongMap ready = occupied;
        if (ready != null) return ready.get(BlockPos.asLong(x, y, z));
        long result = 0;
        for (Box box : sections.getOrDefault(BlockPos.asLong(x >> 4, y >> 4, z >> 4), List.of())) {
            if (box.bounds.intersects(x, y, z, x + 1, y + 1, z + 1)) result |= box.mask(x, y, z);
            if (result == -1L) break;
        }
        return result;
    }

    public static AABB bounds(List<CoreModelAsset.Part> parts) {
        return parts.stream().map(part -> new Box(part).bounds).reduce(AABB::minmax).orElseThrow();
    }

    /** 与 CoreLayout.at 的区块内旋转保持一致。 */
    public static long rotateMask(long mask, int rotation) {
        if (rotation == 0 || mask == 0 || mask == -1L) return mask;
        long result = 0;
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
            if ((mask & 1L << (y * 16 + z * 4 + x)) == 0) continue;
            int rx = switch (rotation) { case 1 -> 3 - z; case 2 -> 3 - x; default -> z; };
            int rz = switch (rotation) { case 1 -> x; case 2 -> 3 - z; default -> 3 - x; };
            result |= 1L << (y * 16 + rz * 4 + rx);
        }
        return result;
    }

    public static VoxelShape shape(long mask) {
        if (mask == 0) return Shapes.empty();
        if (mask == -1L) return Shapes.block();
        synchronized (SHAPES) {
            return SHAPES.computeIfAbsent(mask, CoreModelGeometry::buildShape);
        }
    }

    private static VoxelShape buildShape(long mask) {
        VoxelShape shape = Shapes.empty();
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) {
            int x = 0;
            while (x < 4) {
                if ((mask & 1L << (y * 16 + z * 4 + x)) == 0) { x++; continue; }
                int start = x++;
                while (x < 4 && (mask & 1L << (y * 16 + z * 4 + x)) != 0) x++;
                shape = Shapes.joinUnoptimized(shape, Shapes.box(start / 4d, y / 4d, z / 4d,
                        x / 4d, (y + 1) / 4d, (z + 1) / 4d), net.minecraft.world.phys.shapes.BooleanOp.OR);
            }
        }
        return shape.optimize();
    }

    private static int floor(double value) { return (int) Math.floor(value); }

    private static final class Box {
        private final CoreModelAsset.Part part;
        private final CoreModelShape shape;
        private final Matrix3f rotation;
        private final AABB bounds;

        private Box(CoreModelAsset.Part part) {
            this.part = part;
            shape = CoreModelShape.of(part.tags());
            rotation = new Matrix3f().rotationYXZ((float) Math.toRadians(part.yaw()),
                    (float) Math.toRadians(part.pitch()), (float) Math.toRadians(part.roll()));
            double hx = (Math.abs(rotation.m00()) * part.sx() + Math.abs(rotation.m10()) * part.sy() + Math.abs(rotation.m20()) * part.sz()) / 2;
            double hy = (Math.abs(rotation.m01()) * part.sx() + Math.abs(rotation.m11()) * part.sy() + Math.abs(rotation.m21()) * part.sz()) / 2;
            double hz = (Math.abs(rotation.m02()) * part.sx() + Math.abs(rotation.m12()) * part.sy() + Math.abs(rotation.m22()) * part.sz()) / 2;
            bounds = new AABB(part.x() - hx, part.y() - hy, part.z() - hz, part.x() + hx, part.y() + hy, part.z() + hz);
        }

        private boolean contains(double x, double y, double z) {
            x -= part.x(); y -= part.y(); z -= part.z();
            return shape.contains((rotation.m00() * x + rotation.m01() * y + rotation.m02() * z) * 2 / part.sx(),
                    (rotation.m10() * x + rotation.m11() * y + rotation.m12() * z) * 2 / part.sy(),
                    (rotation.m20() * x + rotation.m21() * y + rotation.m22() * z) * 2 / part.sz());
        }

        private long mask(int x, int y, int z) {
            // 膜面上缘内凹，八个格角在内并不能证明整格在内。
            boolean full = shape != CoreModelShape.MEMBRANE;
            for (int dx = 0; dx <= 1 && full; dx++) for (int dy = 0; dy <= 1 && full; dy++) for (int dz = 0; dz <= 1; dz++) {
                if (!contains(x + dx, y + dy, z + dz)) { full = false; break; }
            }
            if (full) return -1L;
            long result = 0;
            for (int dy = 0; dy < 4; dy++) for (int dz = 0; dz < 4; dz++) for (int dx = 0; dx < 4; dx++) {
                if (contains(x + (dx + 0.5) / 4, y + (dy + 0.5) / 4, z + (dz + 0.5) / 4)) {
                    result |= 1L << (dy * 16 + dz * 4 + dx);
                }
            }
            return result;
        }
    }
}
