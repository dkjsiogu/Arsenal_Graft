package com.arsenalgraft.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity anchor for rift vessel rendering. */
public class RiftVesselBlockEntity extends BlockEntity {
    public RiftVesselBlockEntity(BlockPos pos, BlockState state) {
        super(ArsenalBlocks.RIFT_VESSEL_ENTITY.get(), pos, state);
    }
}
