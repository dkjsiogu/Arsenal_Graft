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
                                           ItemStack bookStack, float scale, float yawDegrees,
                                           float targetYawDegrees, float targetPitchDegrees,
                                           float targetStrength,
                                           VoidAspectBookInertia.Motion motion, boolean selected) {
        if (bookStack.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float aim = Math.max(0.0f, Math.min(1.0f, targetStrength));
        float selectedFocus = selected ? 1.0f : 0.0f;
        float focus = smoothStep(aim);
        float channelFocus = focus * (selected ? 1.0f : 0.74f);
        float castWeight = Math.max(channelFocus, selected ? 0.34f : 0.0f);
        float motionDamp = (selected ? 0.92f : 1.0f) * (1.0f - channelFocus * 0.42f);
        float sway = motion.yawDegrees() * motionDamp;
        float roll = motion.rollDegrees() * motionDamp;
        float flutter = (motion.pageFlutterDegrees() + castWeight * 1.20f) * (1.0f - channelFocus * 0.25f);
        float castLean = -1.5f - castWeight * (selected ? 14.5f : 10.5f);
        float targetYaw = Math.max(-126.0f, Math.min(126.0f, targetYawDegrees)) * channelFocus;
        float targetPitch = Math.max(-72.0f, Math.min(72.0f, -targetPitchDegrees)) * channelFocus;
        float focusLift = castWeight * 0.075f + selectedFocus * 0.006f;
        float focusBrace = castWeight * 0.045f;
        float focusRoll = Math.max(-16.0f, Math.min(16.0f, targetYawDegrees * 0.075f)) * channelFocus;
        float inertiaPitch = motion.pitchDegrees() * motionDamp;

        poseStack.pushPose();
        poseStack.translate(0.0f, focusLift, -focusBrace - motion.beamSlack() * 0.35f);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f + yawDegrees + sway + targetYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(17.0f + castLean + flutter + targetPitch + inertiaPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll + focusRoll));
        poseStack.scale(scale * 1.05f, scale * 1.05f, scale * 1.05f);

        mc.getItemRenderer().renderStatic(bookStack, ItemDisplayContext.HEAD,
                Math.max(packedLight, 0x00F000F0), OverlayTexture.NO_OVERLAY,
                poseStack, buffer, mc.level, 0);
        poseStack.popPose();
    }

    private static float smoothStep(float value) {
        float clamped = Math.max(0.0f, Math.min(1.0f, value));
        return clamped * clamped * (3.0f - 2.0f * clamped);
    }
}
