package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 魔法核心中央造物星核、双轴星仪平衡环与中空符文巨瓮口径光环（无光多面晶棱，高对比通透呈现）。 */
final class RiftMagicCorePrimitiveRenderer {
    static final float STAR_Y = 3.54F;
    static final float SCULPTED_STAR_Y = 5.20F;

    static float starY() {
        return ObjMonumentMesh.hasMonument(com.arsenalgraft.rift.RiftRitualRoute.VisualSide.MAGIC)
                ? SCULPTED_STAR_Y : STAR_Y;
    }

    private RiftMagicCorePrimitiveRenderer() {}

    static void render(PoseStack poseStack, MultiBufferSource buffer, Vec3 localCameraPos) {
        float time = clientTime();
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.055F);

        // 中空容器正反/左右双口径的高清星仪符文边框光环（增强容器开口的神圣仪式边界）
        VertexConsumer ringVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("magic_vessel_rim", CoreVfxMesh.TEX_MAGIC_CROWN));
        for (float yaw : new float[]{0.0F, 90.0F}) {
            poseStack.pushPose();
            poseStack.translate(0.0F, starY(), 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
            CoreVfxMesh.horizontalDisc(poseStack.last().pose(), ringVc, 0.0F, 0.0F, 0.0F,
                    2.88F, time * (yaw == 0.0F ? 0.006F : -0.005F),
                    152, 186, 255, (int) (108 + pulse * 38));
            poseStack.popPose();
        }
    }

    /** 3D 多面晶棱八芒造物星核：炽白内芯 + 冰蓝紫晶十四向长刺 + 双层自转星仪金蓝平衡环。 */
    static void renderCreationStar(PoseStack poseStack, MultiBufferSource buffer) {
        float time = clientTime();
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.072F);
        float scale = 1.12F + pulse * 0.09F;

        // 1. 固态无光多面星核主体与 14 道锐利 3D 晶刺
        VertexConsumer solidVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveSolid(CoreVfxMesh.TEX_MAGIC_FACET, true));
        poseStack.pushPose();
        poseStack.translate(0.0F, starY(), 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * 0.65F));
        Matrix4f m = poseStack.last().pose();

        // 炽白中心八面晶核
        CoreVfxMesh.crystalOctahedron(m, solidVc, 0.0F, 0.0F, 0.0F,
                0.78F * scale, 1.22F * scale, 1.22F * scale, 0.78F * scale,
                0.0F, 252, 254, 255, 255);
        // 错角 45° 冰蓝紫晶外棱八面体
        CoreVfxMesh.crystalOctahedron(m, solidVc, 0.0F, 0.0F, 0.0F,
                0.98F * scale, 0.94F * scale, 0.94F * scale, 0.98F * scale,
                (float) (Math.PI * 0.25), 146, 218, 255, 255);

        // 6 道主轴修长星芒晶刺
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, 0, 1, 0, 2.18F * scale, 0.24F, 238, 248, 255, 255);
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, 0, -1, 0, 2.18F * scale, 0.24F, 228, 244, 255, 255);
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, 1, 0, 0, 1.84F * scale, 0.21F, 152, 222, 255, 255);
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, -1, 0, 0, 1.84F * scale, 0.21F, 152, 222, 255, 255);
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, 0, 0, 1, 1.84F * scale, 0.21F, 182, 152, 255, 255);
        CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0, 0, 0, -1, 1.84F * scale, 0.21F, 182, 152, 255, 255);

        // 8 道斜向电紫副星芒
        for (int sy : new int[]{-1, 1}) {
            for (int i = 0; i < 4; i++) {
                float ang = i * (float) (Math.PI * 0.5) + (float) (Math.PI * 0.25);
                CoreVfxMesh.crystalSpike(m, solidVc, 0, 0, 0,
                        (float) Math.cos(ang), sy * 0.85F, (float) Math.sin(ang),
                        1.52F * scale, 0.14F, 190, 134, 255, 255);
            }
        }
        poseStack.popPose();

        // 2. 双层反向旋转 3D 星仪金蓝平衡环
        VertexConsumer gimbalVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("magic_star_gimbal", CoreVfxMesh.TEX_MAGIC_FACET));
        poseStack.pushPose();
        poseStack.translate(0.0F, starY(), 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * 0.95F));
        poseStack.mulPose(Axis.XP.rotationDegrees(32.0F));
        CoreVfxMesh.tiltedRing(poseStack, gimbalVc, 1.86F, 2.04F, 0.075F, 36,
                148, 226, 255, (int) (195 + pulse * 52));
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(0.0F, starY(), 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-time * 1.18F + 40.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(54.0F));
        CoreVfxMesh.tiltedRing(poseStack, gimbalVc, 1.56F, 1.72F, 0.065F, 32,
                222, 166, 255, (int) (185 + pulse * 50));
        poseStack.popPose();
    }

    static float clientTime() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0.0F : (mc.level.getGameTime() % 24000L)
                + mc.getTimer().getGameTimeDeltaPartialTick(false);
    }
}
