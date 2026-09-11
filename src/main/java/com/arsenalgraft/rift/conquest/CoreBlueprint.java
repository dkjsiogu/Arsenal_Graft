package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 三种巨构的稀疏实心构件。主体、道路和外围接入均有真实碰撞。 */
public final class CoreBlueprint {
    public enum Part { FRAME, SHELL, VESSEL, CONDUIT, TRANSIT, MODEL }

    private final CoreLayout layout;
    private final Map<BlockPos, Part> blocks = new LinkedHashMap<>();
    private final Set<BlockPos> clearance = new LinkedHashSet<>();
    private final Set<BlockPos> walkingSurfaces = new LinkedHashSet<>();

    private CoreBlueprint(CoreLayout layout) { this.layout = layout; }

    public static CoreBlueprint create(CoreLayout layout) {
        CoreBlueprint blueprint = new CoreBlueprint(layout);
        blueprint.foundation();
        blueprint.model();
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

    private void model() {
        var geometry = com.arsenalgraft.rift.model.CoreModelAssembly.of(layout).geometry();
        for (long key : geometry.occupied().keySet()) {
            BlockPos pos = BlockPos.of(key);
            put(pos.getX(), pos.getY(), pos.getZ(), Part.MODEL);
        }
    }

    private void circulation() {
        int half = layout.width() / 2;
        // 连通的主路留出三格净空；外围区段也能独立行走。
        for (int i = -half + 4; i < half - 3; i++) for (int side = -2; side <= 2; side++) {
            walkway(i, 0, side);
            walkway(side, 0, i);
        }
        int distance = half - 7;
        for (int i = -distance; i <= distance; i++) for (int side = -2; side <= 2; side++) {
            walkway(i, 0, -distance + side);
            walkway(i, 0, distance + side);
            walkway(-distance + side, 0, i);
            walkway(distance + side, 0, i);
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
                // 从外围地面环路接到平台侧沿，避免上坡穿过放大的原模型。
                int length = distance - 9;
                for (int i = 0; i <= length; i++) for (int side = -2; side <= 2; side++) {
                    int y = i * floor / length;
                    if (node == 3) walkway(distance - 5 - i, y, distance + side);
                    else walkway(-distance + side, y, -distance + 5 + i);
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
