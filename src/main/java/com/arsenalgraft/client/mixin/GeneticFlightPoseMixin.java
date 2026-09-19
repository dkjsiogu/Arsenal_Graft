package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.GeneticClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 玩家模型整体进入飞行姿态，皮肤、装备和人体轮廓仍由原版绘制。 */
@Mixin(PlayerRenderer.class)
public abstract class GeneticFlightPoseMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At("TAIL"))
    private void arsenalgraft$geneticPose(AbstractClientPlayer player, PoseStack pose, float bob, float yaw,
                                         float partialTick, float scale, CallbackInfo ci) {
        GeneticClient.flightPose(player, pose, partialTick);
    }
}
