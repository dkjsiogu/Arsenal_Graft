package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** 在已预热的区块内寻找真实落脚地与开阔出口，不为选址生成额外区块。 */
record RealmLandingSite(BlockPos feet, Direction forward) {
    static RealmLandingSite end(ServerLevel level) {
        BlockPos start = ServerLevel.END_SPAWN_POINT;
        int y = start.getY();
        for (int x = -12; x <= 4; x++) for (int z = -4; z <= 4; z++)
            y = Math.max(y, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, start.getX() + x, start.getZ() + z));
        return new RealmLandingSite(new BlockPos(start.getX(), y, start.getZ()), Direction.WEST);
    }

    static RealmLandingSite choose(ServerLevel level) {
        RealmLandingSite best = null;
        int score = Integer.MIN_VALUE;
        for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) {
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int first = level.dimensionType().hasCeiling() ? Math.min(116, level.getMaxBuildHeight() - 9) : surface;
            int last = level.dimensionType().hasCeiling() ? Math.max(36, level.getMinBuildHeight() + 2) : surface;
            for (int y = first; y >= last; y--) {
                BlockPos feet = new BlockPos(x, y, z);
                if (!standable(level, feet) || !level.noCollision(new AABB(x + 0.1, y, z + 0.1, x + 0.9, y + 7, z + 0.9))) continue;
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    int candidate = openness(level, feet, direction) - Math.abs(x) - Math.abs(z);
                    if (candidate > score) { best = new RealmLandingSite(feet, direction); score = candidate; }
                }
            }
        }
        if (best != null) return best;
        int fallbackY = level.dimensionType().hasCeiling() ? 70 : Math.max(64, Math.min(level.getMaxBuildHeight() - 12,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0) + 1));
        return new RealmLandingSite(new BlockPos(0, fallbackY, 0), Direction.NORTH);
    }

    private static int openness(ServerLevel level, BlockPos feet, Direction direction) {
        int score = 0;
        for (int distance : new int[]{5, 9, 13}) for (int side = -2; side <= 2; side += 2) {
            BlockPos view = feet.relative(direction, distance).relative(direction.getClockWise(), side).above(2);
            if (level.hasChunkAt(view) && level.getBlockState(view).getCollisionShape(level, view).isEmpty()
                    && level.getFluidState(view).isEmpty()) score += distance;
        }
        BlockPos previous = feet.relative(direction, 4);
        for (int distance = 5; distance <= 9; distance++) {
            BlockPos next = null;
            for (int dy : new int[]{0, 1, -1}) {
                BlockPos at = previous.relative(direction).offset(0, dy, 0);
                if (standable(level, at)) { next = at; break; }
            }
            if (next == null) break;
            score += 24; previous = next;
        }
        return score;
    }

    private static boolean standable(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet) || level.isOutsideBuildHeight(feet.above(7))) return false;
        var floor = feet.below(); var state = level.getBlockState(floor);
        return state.isFaceSturdy(level, floor, Direction.UP) && !state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()
                && level.noCollision(new AABB(feet.getX() + 0.1, feet.getY(), feet.getZ() + 0.1,
                feet.getX() + 0.9, feet.getY() + 2, feet.getZ() + 0.9));
    }
}
