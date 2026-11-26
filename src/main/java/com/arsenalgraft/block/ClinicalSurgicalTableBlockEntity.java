package com.arsenalgraft.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 临床手术台方块实体：承载整备中枢与账本能量晶簇阵列的空间锚点。 */
public class ClinicalSurgicalTableBlockEntity extends BlockEntity {

    public ClinicalSurgicalTableBlockEntity(BlockPos pos, BlockState state) {
        super(ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ENTITY.get(), pos, state);
    }
}
