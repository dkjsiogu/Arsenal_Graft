package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 三种巨构的稀疏实心构件。主体、道路和外围接入均有真实碰撞。 */
public final class CoreBlueprint {
    public enum Part { FRAME, SHELL, VESSEL, CONDUIT, TRANSIT }

    private final CoreLayout layout;
    private final Map<BlockPos, Part> blocks = new LinkedHashMap<>();
    private final Set<BlockPos> clearance = new LinkedHashSet<>();
    private final Set<BlockPos> walkingSurfaces = new LinkedHashSet<>();

    private CoreBlueprint(CoreLayout layout) { this.layout = layout; }

    public static CoreBlueprint create(CoreLayout layout) {
        CoreBlueprint blueprint = new CoreBlueprint(layout);
        blueprint.foundation();
        switch (layout.route()) {
            case MECHANICAL -> blueprint.mechanical();
            case FLESH -> blueprint.flesh();
            case MAGIC -> blueprint.magic();
        }
        blueprint.circulation();
        blueprint.guardrails();
        blueprint.clearance.removeAll(blueprint.blocks.keySet());
        return blueprint;
    }

    public Map<BlockPos, Part> blocks() { return Collections.unmodifiableMap(blocks); }
    public Set<BlockPos> clearance() { return Collections.unmodifiableSet(clearance); }

    private void put(int x, int y, int z, Part part) {
        int half = layout.width() / 2;
        if (x < -half || x >= half || z < -half || z >= half || y < 0 || y >= layout.height()) return;
        blocks.put(layout.at(x, y, z), part);
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, Part part) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            put(x, y, z, part);
        }
    }

    private void ring(int radius, int y, int thickness, Part part) {
        for (int x = -radius; x < radius; x++) for (int z = -radius; z < radius; z++) {
            double r = Math.hypot(x + 0.5, z + 0.5);
            if (r <= radius && r >= radius - thickness) put(x, y, z, part);
        }
    }

    private void foundation() {
        int half = layout.width() / 2;
        int body = layout.bodyWidth() / 2;
        for (int x = -half; x < half; x++) for (int z = -half; z < half; z++) {
            int edge = Math.max(Math.abs(x), Math.abs(z));
            boolean roads = Math.abs(x) <= 3 || Math.abs(z) <= 3 || edge >= half - 4;
            boolean roots = Math.floorMod(x + half, 16) == 8 || Math.floorMod(z + half, 16) == 8;
            if (roads || roots || Math.hypot(x, z) <= body + 3) {
                put(x, 0, z, roads ? Part.FRAME : roots ? Part.CONDUIT : Part.SHELL);
            }
        }
    }

    private void mechanical() {
        int radius = layout.bodyWidth() / 2;
        int height = layout.height();
        for (int y = 4; y <= height - 7; y++) {
            ring(radius, y, y == 4 || y % 8 == 0 ? 3 : 1,
                    y % 8 == 0 ? Part.FRAME : Part.VESSEL);
        }
        ring(radius, height - 6, 3, Part.FRAME);
        ring(radius - 3, 4, radius, Part.CONDUIT);
        for (int x : new int[]{-radius + 1, radius - 2}) for (int z : new int[]{-radius / 2, radius / 2}) {
            box(x - 1, 1, z - 1, x + 1, height - 2, z + 1, Part.FRAME);
        }
        // 宽梁与压力活塞横跨主罐，主罐中心保留空腔和观察开口。
        box(-radius, height - 3, -2, radius - 1, height - 2, 1, Part.FRAME);
        for (int x = -radius + 5; x < radius - 3; x += 8) {
            box(x - 1, height / 2, -1, x + 1, height - 4, 1, Part.SHELL);
            box(x - 2, height / 2 - 2, -2, x + 2, height / 2, 2, Part.CONDUIT);
        }
        int outer = layout.width() / 2 - 6;
        for (int x : new int[]{-outer, outer - 1}) for (int z : new int[]{-outer, outer - 1}) {
            box(x - 2, 1, z - 2, x + 2, height / 2, z + 2, Part.SHELL);
            box(x - 1, 2, z - 1, x + 1, height / 2 + 3, z + 1, Part.CONDUIT);
        }
        for (int i = radius; i < outer; i++) {
            box(i, 1, 4, i, 2, 5, Part.CONDUIT);
            box(-i, 1, -5, -i, 2, -4, Part.CONDUIT);
            box(4, 1, i, 5, 2, i, Part.CONDUIT);
            box(-5, 1, -i, -4, 2, -i, Part.CONDUIT);
        }
    }

    private void flesh() {
        int radius = layout.bodyWidth() / 2;
        int height = layout.height();
        double vertical = (height - 6) / 2.0;
        for (int y = 3; y < height - 2; y++) {
            double v = (y - vertical - 3) / vertical;
            double section = radius * Math.sqrt(Math.max(0, 1 - v * v));
            for (int x = -radius; x < radius; x++) for (int z = -radius; z < radius; z++) {
                double radial = Math.hypot(x + 0.5, (z + 0.5) / 0.9);
                boolean rib = Math.floorMod(z, 7) == 0 && Math.abs(x) > 3;
                if (radial <= section && radial > section - (rib ? 2.5 : 1.3)) {
                    put(x, y, z, rib ? Part.FRAME : (x + z + y) % 11 == 0 ? Part.CONDUIT : Part.VESSEL);
                }
            }
        }
        int reach = layout.width() / 2 - 7;
        for (int distance = 5; distance < reach; distance++) {
            int y = 1 + (int) (3 * Math.sin(distance * Math.PI / reach));
            box(distance, y, 4, distance, y + 1, 5, Part.CONDUIT);
            box(-distance, y, -5, -distance, y + 1, -4, Part.CONDUIT);
            box(4, y, -distance, 5, y + 1, -distance, Part.CONDUIT);
            box(-5, y, distance, -4, y + 1, distance, Part.CONDUIT);
        }
        int pod = Math.min(6, Math.max(3, (reach - radius) / 2));
        for (int side : new int[]{-1, 1}) for (int axis = 0; axis < 2; axis++) {
            int cx = axis == 0 ? side * (reach - 2) : side * 9;
            int cz = axis == 1 ? side * (reach - 2) : side * 9;
            for (int y = 1; y < pod * 3; y++) for (int x = -pod; x <= pod; x++) for (int z = -pod; z <= pod; z++) {
                double norm = x * x + z * z + Math.pow((y - pod * 1.5) / 1.5, 2);
                if (norm <= pod * pod && norm >= Math.pow(pod - 1.5, 2)) {
                    put(cx + x, y, cz + z, Part.VESSEL);
                }
            }
        }
    }

    private void magic() {
        int radius = layout.bodyWidth() / 2;
        int height = layout.height();
        int middle = height / 2;
        for (int y = 6; y < height - 6; y++) {
            int span = (int) (radius * Math.max(0, 1.0 - Math.abs(y - middle) / (double) (middle - 5)));
            for (int x = -span; x < span; x++) for (int z = -span; z < span; z++) {
                int edge = Math.abs(x) + Math.abs(z);
                if (edge <= span && edge >= span - 2) {
                    put(x, y, z, y % 8 == 0 || x == 0 || z == 0 ? Part.FRAME : Part.VESSEL);
                }
            }
        }
        int outer = layout.width() / 2 - 3;
        for (int y : new int[]{height / 3, height * 2 / 3, height - 3}) {
            ring(outer, y, 2, Part.FRAME);
            ring(outer - 2, y, 1, Part.CONDUIT);
        }
        int tower = layout.width() / 2 - 7;
        for (int x : new int[]{-tower, tower - 1}) for (int z : new int[]{-tower, tower - 1}) {
            box(x - 1, 1, z - 1, x + 1, height - 1, z + 1, Part.FRAME);
            box(x, 2, z, x, height - 1, z, Part.CONDUIT);
            box(x - 3, height - 5, z - 3, x + 3, height - 4, z + 3, Part.SHELL);
        }
    }

    private void circulation() {
        int half = layout.width() / 2;
        // 连通的主路留出三格净空；外围区段也能独立行走。
        for (int i = -half + 4; i < half - 3; i++) for (int side = -2; side <= 2; side++) {
            walkway(i, 0, side);
            walkway(side, 0, i);
        }
        for (int node = 0; node <= 4; node++) {
            BlockPos at = layout.node(node);
            int localX = switch (node) { case 2 -> half - 7; case 4 -> -half + 7; default -> 0; };
            int localZ = switch (node) { case 1 -> -half + 7; case 3 -> half - 7; default -> 0; };
            int floor = at.getY() - layout.center().getY() - 1;
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                walkway(localX + x, floor, localZ + z);
                // 前线平台需要容纳放大后的首领，连接道路仍保留三格净空。
                for (int head = 4; head <= 7; head++) {
                    BlockPos clear = layout.at(localX + x, floor + head, localZ + z);
                    blocks.remove(clear);
                    clearance.add(clear);
                }
            }
            blocks.put(at.below(), Part.TRANSIT);
            if (floor > 0) {
                // 斜坡在九格平台的内沿接平；延伸到节点中心会挖掉已经生成的平台。
                int distance = half - 7 - 4;
                for (int i = 0; i <= distance; i++) for (int side = -2; side <= 2; side++) {
                    int y = i * floor / distance;
                    walkway(node == 4 ? -i : side, y, node == 3 ? i : side);
                }
            }
        }
    }

    private void walkway(int x, int y, int z) {
        put(x, y, z, Part.FRAME);
        walkingSurfaces.add(layout.at(x, y, z));
        for (int head = 1; head <= 3; head++) {
            BlockPos pos = layout.at(x, y + head, z);
            blocks.remove(pos);
            clearance.add(pos);
        }
    }

    /** 给道路实际外沿加透明实体围挡，交叉口和一格台阶保持开放。 */
    private void guardrails() {
        for (BlockPos floor : walkingSurfaces) for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos edge = floor.relative(direction);
            if (walkingSurfaces.contains(edge) || walkingSurfaces.contains(edge.above())
                    || walkingSurfaces.contains(edge.below())) continue;
            for (int height = 0; height <= 2; height++) {
                BlockPos barrier = edge.above(height);
                // 魔法斜坡会跨过底层道路，不能封住下方的通行净空。
                if (!clearance.contains(barrier)) blocks.putIfAbsent(barrier, height == 0 ? Part.FRAME : Part.VESSEL);
            }
        }
    }
}
