package com.arsenalgraft.mixin;

import com.arsenalgraft.rift.conquest.WorldLossRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 普通机器读取、碰撞、玩家放置与区块开放共用永久缺失规则。 */
@Mixin(LevelChunk.class)
public abstract class WorldLossChunkMixin {
    @Inject(method = "getBlockState", at = @At("RETURN"), cancellable = true)
    private void arsenalgraft$missingRead(BlockPos pos, CallbackInfoReturnable<BlockState> ci) {
        if (WorldLossRuntime.missing(((LevelChunk) (Object) this).getLevel(), ci.getReturnValue())) ci.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$missingWrite(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> ci) {
        if (WorldLossRuntime.missing(((LevelChunk) (Object) this).getLevel(), state)) ci.setReturnValue(null);
    }

    @Inject(method = "setLoaded", at = @At("HEAD"))
    private void arsenalgraft$beforeAccessible(boolean loaded, CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (loaded && !chunk.getLevel().isClientSide) WorldLossRuntime.beforeAccess(chunk);
    }
}
