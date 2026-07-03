package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class RiftCuboidRenderer {
    static final int FULL_BRIGHT = 0x00F000F0;
    static final int IRON = 0xFF5F6362;
    static final int IRON_DARK = 0xFF323638;
    static final int STEEL = 0xFF7C8384;
    static final int GOLD = 0xFFD8B45A;
    static final int HEAT = 0xFFD36B2F;
    static final int DANGER = 0xFFD94A38;
    static final int GLASS = 0xAA9AA0A0;

    private static final ResourceLocation METAL_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    private static final Vector3f NORMAL = new Vector3f();

    private final PoseStack poseStack;
    private final VertexConsumer consumer;
    private final int packedLight;

    private RiftCuboidRenderer(PoseStack poseStack, VertexConsumer consumer, int packedLight) {
        this.poseStack = poseStack;
        this.consumer = consumer;
        this.packedLight = packedLight;
    }

    static RiftCuboidRenderer metal(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return new RiftCuboidRenderer(
                poseStack,
                buffer.getBuffer(RenderType.entitySolid(METAL_TEXTURE)),
                packedLight);
    }

    void boxAt(int color, float x, float y, float z, float sx, float sy, float sz) {
        boxAt(packedLight, color, x, y, z, sx, sy, sz);
    }

    void boxAt(int light, int color, float x, float y, float z, float sx, float sy, float sz) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        box(light, color, sx, sy, sz);
        poseStack.popPose();
    }

    void boxAtRotated(int color, float x, float y, float z,
                      float pitchDegrees, float yawDegrees, float rollDegrees,
                      float sx, float sy, float sz) {
        boxAtRotated(packedLight, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz);
    }

    void boxAtRotated(int light, int color, float x, float y, float z,
                      float pitchDegrees, float yawDegrees, float rollDegrees,
                      float sx, float sy, float sz) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (yawDegrees != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDegrees));
        }
        if (pitchDegrees != 0.0F) {
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchDegrees));
        }
        if (rollDegrees != 0.0F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(rollDegrees));
        }
        box(light, color, sx, sy, sz);
        poseStack.popPose();
    }

    void box(int color, float sx, float sy, float sz) {
        box(packedLight, color, sx, sy, sz);
    }

    void box(int light, int color, float sx, float sy, float sz) {
        poseStack.pushPose();
        renderCube(light, color, sx, sy, sz);
        poseStack.popPose();
    }

    private void renderCube(int light, int color, float sx, float sy, float sz) {
        PoseStack.Pose pose = poseStack.last();
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        float a = ((color >> 24) & 0xFF) / 255.0F;
        float hx = sx * 0.5F;
        float hy = sy * 0.5F;
        float hz = sz * 0.5F;

        addQuad(pose, light, r, g, b, a,
                -hx, hy, -hz, hx, hy, -hz, hx, hy, hz, -hx, hy, hz, 0, 1, 0, sx, sz);
        addQuad(pose, light, r, g, b, a,
                -hx, -hy, hz, hx, -hy, hz, hx, -hy, -hz, -hx, -hy, -hz, 0, -1, 0, sx, sz);
        addQuad(pose, light, r, g, b, a,
                -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0, 0, 1, sx, sy);
        addQuad(pose, light, r, g, b, a,
                hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0, 0, -1, sx, sy);
        addQuad(pose, light, r, g, b, a,
                hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1, 0, 0, sz, sy);
        addQuad(pose, light, r, g, b, a,
                -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1, 0, 0, sz, sy);
    }

    private void addQuad(PoseStack.Pose pose, int light,
                         float r, float g, float b, float a,
                         float x1, float y1, float z1,
                         float x2, float y2, float z2,
                         float x3, float y3, float z3,
                         float x4, float y4, float z4,
                         float nx, float ny, float nz,
                         float u2, float v2) {
        Matrix4f matrix = pose.pose();
        Vector3f normal = pose.normal().transform(NORMAL.set(nx, ny, nz)).normalize();
        float tx = normal.x();
        float ty = normal.y();
        float tz = normal.z();
        consumer.addVertex(matrix, x1, y1, z1).setColor(r, g, b, a).setUv(0, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a).setUv(u2, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x3, y3, z3).setColor(r, g, b, a).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x4, y4, z4).setColor(r, g, b, a).setUv(0, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
    }
}
