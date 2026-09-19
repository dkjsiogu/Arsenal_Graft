package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.GeneticClient;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 基因飞行沿用原版输入、碰撞和位置同步，仅替换本地飞行动力学。 */
@Mixin(Player.class)
public abstract class GeneticFlightMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$geneticFlight(Vec3 input, CallbackInfo ci) {
        if (GeneticClient.travel((Player) (Object) this, input)) ci.cancel();
    }
}
