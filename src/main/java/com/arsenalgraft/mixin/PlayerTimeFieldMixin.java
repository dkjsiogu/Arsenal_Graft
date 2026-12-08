package com.arsenalgraft.mixin;

import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 对齐时间场内的服务端玩家玩法步进与 {@code EntityTickEvent.Pre} 抑制口径。
 *
 * <p>{@code ServerPlayer.doTick()} 独立于 {@code ServerPlayer.tick()} 调用 {@code Player.tick()}；
 * 在此处按同一采样条件跳过玩法逻辑，既避免免伤变慢而近战蓄力不减速，也不阻塞连接包同步。</p>
 */
@Mixin(Player.class)
public abstract class PlayerTimeFieldMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$slowGameplayTick(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && !player.isDeadOrDying()
                && AetherPhaseTimeFieldRuntime.shouldSuppressEntityTick(player)) {
            ci.cancel();
        }
    }
}
