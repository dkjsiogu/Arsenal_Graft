package com.arsenalgraft.mixin;

import com.arsenalgraft.rift.conquest.CoreBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 核心侵占空间排斥回灌，避免下界熔岩在预算清场后重新淹没通路。 */
@Mixin(FlowingFluid.class)
public abstract class CoreFluidBoundaryMixin {
    @Inject(method = "canSpreadTo", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$coreBoundary(BlockGetter level, BlockPos from, BlockState fromState,
            Direction direction, BlockPos to, BlockState toState, FluidState fluidState, Fluid fluid,
            CallbackInfoReturnable<Boolean> callback) {
        if (level instanceof ServerLevel serverLevel && CoreBuilder.repelsFluid(serverLevel, to))
            callback.setReturnValue(false);
    }
}
