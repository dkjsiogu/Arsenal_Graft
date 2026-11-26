package com.arsenalgraft.mixin;

import com.arsenalgraft.rift.conquest.WorldLossEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 只减慢自然随机生长，骨粉和玩家种植仍走原来的主动入口。 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class ConquestEcologyMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$ecology(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        var block = ((BlockState) (Object) this).getBlock();
        if ((block instanceof BonemealableBlock || block instanceof NetherWartBlock || block instanceof SugarCaneBlock
                || block instanceof CactusBlock) && !WorldLossEvents.naturalGrowth(level, pos, random.nextFloat())) ci.cancel();
    }
}
