package com.arsenalgraft.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 巨构软清场模式使用的可复原相变基岩，战后或拆除核心时自动还原原始方块。 */
public final class CorePhaseBedrockBlock extends Block {
    public CorePhaseBedrockBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(-1.0F, 3_600_000.0F)
                .noLootTable()
                .sound(SoundType.AMETHYST)
                .lightLevel(state -> 2));
    }
}
