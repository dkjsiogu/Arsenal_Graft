package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class VoidAspectBookRenderer {
    private VoidAspectBookRenderer() {
    }

    public static void renderBackHoverBook(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                           ItemStack bookStack, float ageInTicks, float scale,
                                           float yawDegrees, float lookYawDegrees,
                                           float targetYawDegrees, float targetPitchDegrees,
                                           float targetStrength,
                                           float windPitch, float windYaw, boolean selected) {
        if (bookStack.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float bob = (float) Math.sin(ageInTicks * 0.065f) * 0.080f
                + (float) Math.sin(ageInTicks * 0.021f) * 0.026f;
        float drift = (float) Math.cos(ageInTicks * 0.041f) * 0.032f;
        float sway = (float) Math.sin(ageInTicks * 0.038f) * 5.2f + (float) Math.toDegrees(windYaw) * 0.42f;
        float roll = (float) Math.sin(ageInTicks * 0.046f) * 4.2f - (float) Math.toDegrees(windYaw) * 0.22f;
        float flutter = (float) Math.sin(ageInTicks * 0.21f) * (selected ? 3.2f : 1.8f)
                + (float) Math.sin(ageInTicks * 0.37f) * (selected ? 1.1f : 0.5f);
        float castLean = selected ? -7.0f + (float) Math.sin(ageInTicks * 0.13f) * 2.0f : -1.5f;
        float handYaw = selected ? lookYawDegrees * 0.10f : 0.0f;
        float aim = Math.max(0.0f, Math.min(1.0f, targetStrength));
        float targetYaw = Math.max(-70.0f, Math.min(70.0f, targetYawDegrees * 0.96f)) * aim;
        float targetPitch = Math.max(-42.0f, Math.min(42.0f, -targetPitchDegrees * 0.72f)) * aim;
        float focusLift = aim * 0.030f;

        poseStack.pushPose();
        poseStack.translate(drift, bob + focusLift, (float) Math.sin(ageInTicks * 0.033f) * 0.022f);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f + yawDegrees + sway + handYaw + targetYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(17.0f + castLean + flutter + targetPitch
                + (float) Math.toDegrees(windPitch) * 0.20f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));
        poseStack.scale(scale * 1.05f, scale * 1.05f, scale * 1.05f);

        mc.getItemRenderer().renderStatic(bookStack, ItemDisplayContext.HEAD,
                Math.max(packedLight, 0x00F000F0), OverlayTexture.NO_OVERLAY,
                poseStack, buffer, mc.level, 0);
        poseStack.popPose();
    }
}
