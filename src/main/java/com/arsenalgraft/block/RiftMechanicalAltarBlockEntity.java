package com.arsenalgraft.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity anchor for mechanical rift altar rendering. */
public class RiftMechanicalAltarBlockEntity extends BlockEntity {
    public RiftMechanicalAltarBlockEntity(BlockPos pos, BlockState state) {
        super(ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ENTITY.get(), pos, state);
    }
}
