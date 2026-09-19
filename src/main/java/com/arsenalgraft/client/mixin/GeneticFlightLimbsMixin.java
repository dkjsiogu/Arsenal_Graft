package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.GeneticClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 高速人形飞行收拢双腿并伸出前臂，避免整体倾斜后仍播放空中走路。 */
@Mixin(HumanoidModel.class)
public abstract class GeneticFlightLimbsMixin {
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart body;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void arsenalgraft$flightLimbs(LivingEntity entity, float swing, float amount, float age,
                                         float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof Player player) || !GeneticClient.cruising(player)) return;
        rightArm.setRotation(-2.9f, -0.06f, 0.06f);
        leftArm.setRotation(-0.12f, 0, -0.08f);
        rightLeg.setRotation(0, 0, 0.025f);
        leftLeg.setRotation(0, 0, -0.025f);
        body.xRot = 0;
        head.xRot = -0.2f;
    }
}
