package com.arsenalgraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;
import java.util.function.BooleanSupplier;

/** 每轮只处理开始排队的卸载，给未完成的区块生成任务留出执行机会。 */
@Mixin(ChunkMap.class)
public abstract class ChunkUnloadYieldMixin {
    @Unique private int arsenalgraft$unloadsRemaining;

    @Inject(method = "processUnloads", at = @At("HEAD"))
    private void arsenalgraft$beginUnloadBatch(BooleanSupplier hasTime, CallbackInfo callback) {
        arsenalgraft$unloadsRemaining = -1;
    }

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE",
            target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object arsenalgraft$yieldRequeuedUnload(Queue<?> queue, Operation<Object> original) {
        if (arsenalgraft$unloadsRemaining < 0) arsenalgraft$unloadsRemaining = queue.size();
        if (arsenalgraft$unloadsRemaining == 0) return null;
        arsenalgraft$unloadsRemaining--;
        return original.call(queue);
    }
}
