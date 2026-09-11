package com.arsenalgraft.mixin;

import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 方块实体 tick 的时间缓滞:在 LevelChunk.BoundTickingBlockEntity.tick 开头检查
 * 当前方块实体是否处于时间场内,高减速时直接跳过本 tick。
 *
 * <p>BoundTickingBlockEntity 是 LevelChunk 的非 public 内部类,编译期无法直接引用
 * class 字面量,因此用 {@code targets} 字符串形式。</p>
 */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class LevelChunkTickerMixin {

    @Shadow(remap = false)
    private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$slowBlockEntityTick(CallbackInfo ci) {
        if (blockEntity == null || blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide) {
            return;
        }
        if (blockEntity.getPersistentData().getBoolean("arsenalgraft_empty_object")
                || AetherPhaseTimeFieldRuntime.shouldSuppressBlockEntityTick(blockEntity)) {
            ci.cancel();
        }
    }
}
