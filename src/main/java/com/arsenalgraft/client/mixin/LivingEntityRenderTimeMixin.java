package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.chrono.AetherPhaseRenderClock;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 累积 ageInTicks 驱动的动画时间；保留位置插值与权威位移，不做 partialTick 外推。 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRenderTimeMixin {

    @Inject(method = "getBob", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$scaleRenderClock(LivingEntity entity, float partialTick,
                                               CallbackInfoReturnable<Float> callback) {
        callback.setReturnValue(AetherPhaseRenderClock.animationTime(entity, partialTick));
    }
}
