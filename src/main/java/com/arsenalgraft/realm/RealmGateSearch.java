package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** 旧入口受阻时，只在已预热的九个区块内按预算寻找现成地面，不挖掘建筑。 */
final class RealmGateSearch {
    private static final List<BlockPos> OFFSETS = offsets();
    private final ServerLevel level;
    private final BlockPos desired;
    private final Direction normal;
    private final List<Integer> heights = new ArrayList<>();
    private int cursor;
    private RealmGatePlacement result;

    RealmGateSearch(ServerLevel level, BlockPos desired, Direction normal) {
        this.level = level; this.desired = desired; this.normal = normal;
        int min = level.getMinBuildHeight() + 1;
        int max = Math.min(level.getMaxBuildHeight(), level.dimensionType().hasCeiling()
                ? level.getMinBuildHeight() + level.dimensionType().logicalHeight() : level.getMaxBuildHeight()) - 7;
        int center = Math.clamp(desired.getY(), min, max);
        heights.add(center);
        for (int distance = 1; heights.size() <= max - min; distance++) {
            if (center + distance <= max) heights.add(center + distance);
            if (center - distance >= min) heights.add(center - distance);
        }
    }

    boolean complete() { return result != null || cursor == OFFSETS.size() * heights.size(); }
    RealmGatePlacement result() { return result; }

    void advance() {
        for (int budget = 0; budget < 96 && !complete(); budget++, cursor++) {
            var offset = OFFSETS.get(cursor % OFFSETS.size());
            BlockPos feet = new BlockPos(desired.getX() + offset.getX(), heights.get(cursor / OFFSETS.size()),
                    desired.getZ() + offset.getZ());
            if (!level.hasChunkAt(feet)) continue;
            var floor = feet.below();
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
            var candidate = new RealmGatePlacement(feet, normal);
            if (candidate.clear(level)) result = candidate;
        }
    }

    private static List<BlockPos> offsets() {
        List<BlockPos> offsets = new ArrayList<>();
        for (int ring = 0; ring <= 12; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++)
            if (Math.max(Math.abs(x), Math.abs(z)) == ring) offsets.add(new BlockPos(x, 0, z));
        return List.copyOf(offsets);
    }
}
