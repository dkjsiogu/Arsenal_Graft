package com.arsenalgraft.realm;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 界域俯视快照：把真实世界压成低频网格（高度／材质／染色／光照／标记），供界门沙盘按需读取。
 *
 * <p>每个采样格打包成一个 int，整块可编码落盘。采样只读已加载区块：读不到的列返回 0，
 * 采样器跳过并保留上一次的值，因此查看沙盘不会触发地形生成。0 表示尚未勘测。</p>
 */
public final class RealmSurvey {
    public static final int MAX_GRID = 512;
    public static final int MIN_HEIGHT = -63;
    public static final int MAX_HEIGHT = 447;
    public static final int MAX_MATERIAL = 4095;
    public static final int WATER = 1;
    public static final int GLOW = 2;
    public static final int FOREST = 4;
    private static final int HEIGHT_OFFSET = -MIN_HEIGHT;
    private static final int MATERIAL_SHIFT = 11;
    private static final int TINT_SHIFT = 7;
    private static final int LIGHT_SHIFT = 3;
    private static final int FLAG_MASK = 7;
    /**
     * 已勘测、但这一列什么都没有（区块已加载，高度范围内整列是空气／虚空）。
     *
     * <p>它与 0（尚未勘测）必须是两个值：空世界／空区域也是「采到了」的结论，
     * 否则取样窗永远凑不出完整方窗、只能缩小，门洞里就会缺一大片。取值的高度域超出
     * {@link #pack} 的合法范围（{@code MAX_HEIGHT + 1}），因此绝不会与真实格相撞。</p>
     */
    public static final int EMPTY = (MAX_HEIGHT + 1 + HEIGHT_OFFSET) << 23;

    /** 十六档群系染色（草色近似）：服务端只发号，客户端查同一张表。 */
    public static final int[] BIOME_TINTS = {
            0x91BD59, 0x79C05A, 0x88BB67, 0x86B783,
            0x80B497, 0x6A7039, 0x59C93C, 0xBFB755,
            0x90814D, 0x507A32, 0x83BB6D, 0xB6DB61,
            0x8EB971, 0x55C93F, 0x4C763C, 0x6A9B3C};

    public static int nearestTint(int rgb) {
        int best = 0, bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < BIOME_TINTS.length; i++) {
            int candidate = BIOME_TINTS[i];
            int dr = ((candidate >> 16) & 255) - ((rgb >> 16) & 255);
            int dg = ((candidate >> 8) & 255) - ((rgb >> 8) & 255);
            int db = (candidate & 255) - (rgb & 255);
            int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private RealmSurvey() {}

    public static int pack(int height, int material, int tint, int light, int flags) {
        if (height < MIN_HEIGHT || height > MAX_HEIGHT) throw new IllegalArgumentException("快照高度超出可记录范围: " + height);
        if (material < 0 || material > MAX_MATERIAL) throw new IllegalArgumentException("材质号超出范围: " + material);
        if (tint < 0 || tint > 15) throw new IllegalArgumentException("染色号超出范围: " + tint);
        if (light < 0 || light > 15) throw new IllegalArgumentException("光照超出范围: " + light);
        if (flags < 0 || flags > FLAG_MASK) throw new IllegalArgumentException("标记超出范围: " + flags);
        return ((height + HEIGHT_OFFSET) << 23) | (material << MATERIAL_SHIFT) | (tint << TINT_SHIFT)
                | (light << LIGHT_SHIFT) | flags;
    }

    public static int height(int cell) { return (cell >>> 23) - HEIGHT_OFFSET; }
    public static int material(int cell) { return (cell >>> MATERIAL_SHIFT) & MAX_MATERIAL; }
    public static int tint(int cell) { return (cell >>> TINT_SHIFT) & 15; }
    public static int light(int cell) { return (cell >>> LIGHT_SHIFT) & 15; }
    public static int flags(int cell) { return cell & FLAG_MASK; }
    public static boolean marked(int cell, int mark) { return (cell & mark) != 0; }

    /** 是否「已勘测且为空」；0 表示尚未勘测，两者都不是真实方块。 */
    public static boolean empty(int cell) { return cell == EMPTY; }

    /** 是否是可以取高度／材质的真实采样格（未勘测与空列都不算）。 */
    public static boolean sampled(int cell) { return cell != 0 && cell != EMPTY; }

    /** 覆盖半径与采样步长决定网格边长；范围扩张时边长封顶，改由步长变粗承担。 */
    public static int sizeFor(int radiusBlocks, int step) {
        if (radiusBlocks < 0) throw new IllegalArgumentException("覆盖半径不能为负: " + radiusBlocks);
        if (step < 1) throw new IllegalArgumentException("采样步长至少 1 格: " + step);
        return Math.min(MAX_GRID, Math.max(3, radiusBlocks * 2 / step + 1));
    }

    public static int stepFor(int radiusBlocks) {
        if (radiusBlocks < 0) throw new IllegalArgumentException("覆盖半径不能为负: " + radiusBlocks);
        return stepFor(radiusBlocks, 1);
    }

    /** 在「边长不超过 {@link #MAX_GRID}」的前提下取最细的采样步长：范围越扩、步长越粗。 */
    public static int stepFor(int radiusBlocks, int baseStep) {
        if (radiusBlocks < 0) throw new IllegalArgumentException("覆盖半径不能为负: " + radiusBlocks);
        if (baseStep < 1) throw new IllegalArgumentException("采样步长至少 1 格: " + baseStep);
        int step = baseStep;
        while (sizeFor(radiusBlocks, step) >= MAX_GRID && step < MAX_GRID) step++;
        return step;
    }

    /** 覆盖半径：已开拓到的范围再加一圈余量，但不小于基准、不超过上限（扩张单调，不会回缩抖动）。 */
    public static int radiusFor(int exploredRadius, int margin, int baseRadius, int maxRadius) {
        if (exploredRadius < 0) throw new IllegalArgumentException("已开拓半径不能为负: " + exploredRadius);
        if (margin < 0) throw new IllegalArgumentException("余量不能为负: " + margin);
        if (baseRadius < 1) throw new IllegalArgumentException("基准半径至少 1 格: " + baseRadius);
        if (maxRadius < baseRadius) throw new IllegalArgumentException("上限不能小于基准: " + maxRadius);
        long wanted = (long) exploredRadius + margin;
        return (int) Math.min(maxRadius, Math.max(baseRadius, wanted));
    }

    /** 把旧网格里仍然有效的采样格搬到新网格（扩张变粗时用，避免沙盘整片空掉）。 */
    public static int migrate(Grid from, Grid to) {
        int moved = 0;
        for (int gz = 0; gz < to.size(); gz++) for (int gx = 0; gx < to.size(); gx++) {
            int cell = from.cellAt(to.worldX(gx), to.worldZ(gz));
            if (cell != 0 && to.putAt(gz * to.size() + gx, cell)) moved++;
        }
        return moved;
    }

    /** 已勘测格到给定世界坐标的最大水平距离（格）：开拓范围扩张的驱动量。 */
    public static int exploredRadius(Grid grid, int worldX, int worldZ) {
        long best = 0;
        for (int gz = 0; gz < grid.size(); gz++) for (int gx = 0; gx < grid.size(); gx++) {
            if (grid.cell(gx, gz) == 0) continue;
            long dx = grid.worldX(gx) - (long) worldX, dz = grid.worldZ(gz) - (long) worldZ;
            long distance = Math.max(Math.abs(dx), Math.abs(dz));
            if (distance > best) best = distance;
        }
        return (int) best;
    }

    /**
     * 已勘测范围的方形取样窗：以已勘测格的中心为中心、把最远的已勘测格都包进来，再留 {@code margin} 格余量。
     *
     * <p>门里要画的是「这个世界的样子」，所以取景得跟着**已勘测到哪**走，而不是跟着网格的理论边界走：
     * 网格一开局就是基准半径 512，可那时真正采到的只有入口附近一小块——照着网格边界取景，门里会是一整片
     * 未勘测暗网格（实机症状：52×52 的帧里只有 36 格有内容）。一格都没勘测时返回 {@code null}（没有可取的景）。</p>
     */
    public static Grid exploredWindow(Grid grid, int margin) {
        if (grid == null) throw new IllegalArgumentException("网格不能为空");
        if (margin < 0) throw new IllegalArgumentException("余量不能为负: " + margin);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = -1, maxZ = -1;
        for (int gz = 0; gz < grid.size(); gz++) {
            for (int gx = 0; gx < grid.size(); gx++) {
                if (grid.cell(gx, gz) == 0) continue;
                if (gx < minX) minX = gx;
                if (gx > maxX) maxX = gx;
                if (gz < minZ) minZ = gz;
                if (gz > maxZ) maxZ = gz;
            }
        }
        if (maxX < 0) return null;
        int half = Math.max(maxX - minX, maxZ - minZ) / 2 + margin;
        int size = Math.min(grid.size(), half * 2 + 1);
        int left = Math.max(0, Math.min(grid.size() - size, (minX + maxX) / 2 - size / 2));
        int top = Math.max(0, Math.min(grid.size() - size, (minZ + maxZ) / 2 - size / 2));
        int[] cells = new int[size * size];
        for (int gz = 0; gz < size; gz++)
            for (int gx = 0; gx < size; gx++)
                cells[gz * size + gx] = grid.cell(left + gx, top + gz);
        return new Grid(grid.step(), size, grid.worldX(left), grid.worldZ(top), cells);
    }

    /** 模型格判水的占比门槛：降采样会把小块水面稀释掉，所以按「块内主导」而不是「块内存在」。 */
    private static final float MODEL_SHARE = 0.4f;
    /** 森林的门槛更低：树一旦被草方块压成主导材质，门里就只剩「起伏的草地」，森林再也读不出来。 */
    private static final float MODEL_FOREST_SHARE = 0.25f;
    /** 发光更稀有：占比到这个程度就保留，免得降采样把岩浆、灯这类点状光源整片抹掉。 */
    private static final float MODEL_GLOW_SHARE = 0.1f;

    /**
     * 把全范围网格合并成「门里那份世界的模型」：边长不超过 {@code maxSide}，一格代表原网格 factor×factor 格。
     *
     * <p>块内取代表值：高度取中位数（抗单点树冠尖刺）、材质与染色取出现最多者、水／林／发光按占比、
     * 光照取均值。整块未勘测仍是 0、整块已勘测且为空仍是 {@link #EMPTY}，两者都不冒充地形；
     * 合并只发生在上线前，落盘的原网格一格不动，{@code maxSide} 不小于原边长时原样返回。</p>
     */
    public static Grid merge(Grid grid, int maxSide) {
        if (grid == null) throw new IllegalArgumentException("网格不能为空");
        if (maxSide < 1) throw new IllegalArgumentException("模型格边长至少 1: " + maxSide);
        int factor = (grid.size() + maxSide - 1) / maxSide;
        if (factor <= 1) return grid;
        int side = (grid.size() + factor - 1) / factor;
        int[] cells = new int[side * side];
        int[] heights = new int[factor * factor];
        int[] materials = new int[factor * factor];
        int[] tints = new int[factor * factor];
        int[] forestMaterials = new int[factor * factor];
        int[] tally = new int[MAX_MATERIAL + 1];
        int[] touched = new int[factor * factor];
        int[] tintTally = new int[16];
        int[] tintTouched = new int[16];
        for (int mz = 0; mz < side; mz++) {
            for (int mx = 0; mx < side; mx++) {
                int surveyed = 0, solid = 0, water = 0, forest = 0, glow = 0, light = 0;
                for (int dz = 0; dz < factor; dz++) {
                    for (int dx = 0; dx < factor; dx++) {
                        int cell = grid.cell(mx * factor + dx, mz * factor + dz);
                        if (cell == 0) continue;
                        surveyed++;
                        if (empty(cell)) continue;
                        heights[solid] = height(cell);
                        materials[solid] = material(cell);
                        tints[solid] = tint(cell);
                        light += light(cell);
                        int flags = flags(cell);
                        if ((flags & WATER) != 0) water++;
                        if ((flags & FOREST) != 0) forestMaterials[forest++] = materials[solid];
                        if ((flags & GLOW) != 0) glow++;
                        solid++;
                    }
                }
                if (surveyed == 0) continue;
                if (solid == 0) {
                    cells[mz * side + mx] = EMPTY;
                    continue;
                }
                Arrays.sort(heights, 0, solid);
                boolean wooded = forest >= solid * MODEL_FOREST_SHARE;
                int material = wooded ? dominant(forestMaterials, forest, tally, touched)
                        : dominant(materials, solid, tally, touched);
                int flags = 0;
                if (water >= solid * MODEL_SHARE) flags |= WATER;
                if (wooded) flags |= FOREST;
                if (glow >= solid * MODEL_GLOW_SHARE) flags |= GLOW;
                cells[mz * side + mx] = pack(heights[solid / 2], material,
                        dominant(tints, solid, tintTally, tintTouched), light / solid, flags);
            }
        }
        return new Grid(grid.step() * factor, side, grid.originX(), grid.originZ(), cells);
    }

    /** 块内出现最多的值（并列取先出现的）；计数表用完即清零，因此在块与块之间复用。 */
    private static int dominant(int[] values, int length, int[] tally, int[] touched) {
        int kinds = 0;
        for (int i = 0; i < length; i++) {
            int value = values[i];
            if (tally[value] == 0) touched[kinds++] = value;
            tally[value]++;
        }
        int best = values[0], bestCount = 0;
        for (int i = 0; i < kinds; i++) {
            int value = touched[i];
            if (tally[value] > bestCount) {
                bestCount = tally[value];
                best = value;
            }
            tally[value] = 0;
        }
        return best;
    }

    public static Grid createGrid(int step, int size, int originX, int originZ) {
        return new Grid(step, size, originX, originZ, new int[size * size]);
    }

    public static Grid decode(byte[] data, int step, int size, int originX, int originZ) {
        if (size < 1 || size > MAX_GRID) throw new IllegalArgumentException("网格尺寸超出范围: " + size);
        if (data.length != size * size * Integer.BYTES) throw new IllegalArgumentException("快照数据长度与网格尺寸不一致");
        int[] cells = new int[size * size];
        ByteBuffer buffer = ByteBuffer.wrap(data);
        for (int i = 0; i < cells.length; i++) cells[i] = buffer.getInt();
        return new Grid(step, size, originX, originZ, cells);
    }

    /** 世界坐标到采样格；原点与步长由界域身份与沙盘范围决定。 */
    public static final class Grid {
        private final int step;
        private final int size;
        private final int originX;
        private final int originZ;
        private final int[] cells;

        private Grid(int step, int size, int originX, int originZ, int[] cells) {
            if (step < 1) throw new IllegalArgumentException("采样步长至少 1 格: " + step);
            if (size < 1 || size > MAX_GRID) throw new IllegalArgumentException("网格尺寸超出范围: " + size);
            if (cells.length != size * size) throw new IllegalArgumentException("网格数据长度与尺寸不一致");
            this.step = step;
            this.size = size;
            this.originX = originX;
            this.originZ = originZ;
            this.cells = cells;
        }

        public int step() { return step; }
        public int size() { return size; }
        public int originX() { return originX; }
        public int originZ() { return originZ; }
        public int span() { return (size - 1) * step; }
        public int worldX(int gx) { return originX + gx * step; }
        public int worldZ(int gz) { return originZ + gz * step; }

        public int indexOf(int x, int z) {
            int gx = Math.floorDiv(x - originX, step), gz = Math.floorDiv(z - originZ, step);
            return gx < 0 || gz < 0 || gx >= size || gz >= size ? -1 : gz * size + gx;
        }

        public int cellAt(int x, int z) {
            int at = indexOf(x, z);
            return at < 0 ? 0 : cells[at];
        }

        public int cell(int gx, int gz) {
            return gx < 0 || gz < 0 || gx >= size || gz >= size ? 0 : cells[gz * size + gx];
        }

        public boolean put(int x, int z, int cell) {
            int at = indexOf(x, z);
            return at >= 0 && putAt(at, cell);
        }

        public boolean putAt(int at, int cell) {
            if (cells[at] == cell) return false;
            cells[at] = cell;
            return true;
        }

        public long surveyed() {
            long count = 0;
            for (int cell : cells) if (cell != 0) count++;
            return count;
        }

        public byte[] encode() {
            ByteBuffer buffer = ByteBuffer.allocate(cells.length * Integer.BYTES);
            for (int cell : cells) buffer.putInt(cell);
            return buffer.array();
        }
    }

    /** 一次只读一列；读不到（区块未加载）返回 0，采样器据此跳过。 */
    public interface ColumnSource {
        int column(int x, int z);
    }

    /** 按预算推进的重扫；被方块变更标记的格优先重采，其余按游标全扫，未加载列保持上一次的值。 */
    public static final class Sampler {
        private final Grid grid;
        private final ColumnSource source;
        private final int budget;
        private final int total;
        private final java.util.ArrayDeque<Integer> priority = new java.util.ArrayDeque<>();
        private final java.util.BitSet queued;
        private int cursor;

        public Sampler(Grid grid, ColumnSource source, int budgetPerAdvance) {
            if (budgetPerAdvance < 1) throw new IllegalArgumentException("每次推进至少采样一列");
            this.grid = grid;
            this.source = source;
            this.budget = budgetPerAdvance;
            this.total = grid.size() * grid.size();
            this.queued = new java.util.BitSet(total);
        }

        /** 标记一个刚变更的格优先重采；重复标记只保留一次。网格外的下标直接拒绝。 */
        public boolean mark(int index) {
            if (index < 0 || index >= total) throw new IllegalArgumentException("采样格下标超出网格: " + index);
            if (queued.get(index)) return false;
            queued.set(index);
            priority.add(index);
            return true;
        }

        /** 待重采的变更格数量。 */
        public int pending() { return priority.size(); }

        public int advance() {
            int changed = 0, visited = 0;
            while (visited < budget && !priority.isEmpty()) {
                int at = priority.poll(); queued.clear(at);
                int cell = source.column(grid.worldX(at % grid.size()), grid.worldZ(at / grid.size()));
                if (cell != 0 && grid.putAt(at, cell)) changed++;
                visited++;
            }
            while (visited < budget && cursor < total) {
                int gx = cursor % grid.size(), gz = cursor / grid.size();
                int cell = source.column(grid.worldX(gx), grid.worldZ(gz));
                if (cell != 0 && grid.putAt(cursor, cell)) changed++;
                cursor++;
                visited++;
            }
            return changed;
        }

        /** 只重采被变更标记的格，不推进全扫游标（一轮扫完的冷却期内使用）。 */
        public int advancePriority() {
            int changed = 0, visited = 0;
            while (visited < budget && !priority.isEmpty()) {
                int at = priority.poll(); queued.clear(at);
                int cell = source.column(grid.worldX(at % grid.size()), grid.worldZ(at / grid.size()));
                if (cell != 0 && grid.putAt(at, cell)) changed++;
                visited++;
            }
            return changed;
        }

        public boolean done() { return cursor >= grid.size() * grid.size(); }
        public void restart() { cursor = 0; }
    }

    /** 材质调色板：同一方块状态只占一个号，格数据里只存号。 */
    public static final class Palette<T> {
        private final Map<T, Integer> ids = new LinkedHashMap<>();
        private final List<T> values = new ArrayList<>();

        public int id(T value) {
            Integer existing = ids.get(value);
            if (existing != null) return existing;
            int id = values.size();
            ids.put(value, id);
            values.add(value);
            return id;
        }

        public T value(int id) {
            if (id < 0 || id >= values.size()) throw new IllegalArgumentException("材质号不在调色板内: " + id);
            return values.get(id);
        }

        public int size() { return values.size(); }
    }
}
