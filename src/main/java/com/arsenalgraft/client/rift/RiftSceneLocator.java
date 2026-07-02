package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

final class RiftSceneLocator {
    private RiftSceneLocator() {
    }

    static BlockPos findMechanicalAltar(ClientLevel level, BlockPos center, BlockPos cached) {
        if (cached != null && level.getBlockState(cached).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return cached;
        }
        for (int y = -3; y <= 3; y++) {
            for (int z = -16; z <= 16; z++) {
                for (int x = -16; x <= 16; x++) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (level.getBlockState(candidate).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }
}
