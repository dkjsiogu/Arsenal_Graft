package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

final class RiftSceneLocator {
    private static final int AUTOSHOT_ALTAR_X_OFFSET = 0;
    private static final int AUTOSHOT_ALTAR_Z_OFFSET = 16;

    private RiftSceneLocator() {
    }

    static BlockPos findMechanicalAltar(ClientLevel level, BlockPos center, BlockPos cached) {
        if (Boolean.getBoolean("arsenalgraft.riftAutoShot")
                || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot")) {
            BlockPos expected = center.offset(AUTOSHOT_ALTAR_X_OFFSET, 0, AUTOSHOT_ALTAR_Z_OFFSET);
            if (level.getBlockState(expected).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                return expected;
            }
        }
        if (cached != null && level.getBlockState(cached).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return cached;
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int y = -3; y <= 3; y++) {
            for (int z = -16; z <= 16; z++) {
                for (int x = -16; x <= 16; x++) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (level.getBlockState(candidate).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                        double distance = candidate.distSqr(center);
                        if (distance < bestDistance) {
                            best = candidate.immutable();
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        return best;
    }
}
