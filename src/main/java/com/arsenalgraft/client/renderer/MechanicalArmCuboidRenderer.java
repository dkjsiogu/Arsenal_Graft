package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@OnlyIn(Dist.CLIENT)
final class MechanicalArmCuboidRenderer {
    private static final ResourceLocation METAL_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");

    static final int FULL_BRIGHT = 0x00F000F0;
    static final int FORGE_IRON = 0xFF6A5E58;
    static final int IRON_DARK  = 0xFF453E38;
    static final int OCHRE      = 0xFFB06A2E;
    static final int OCHRE_HI   = 0xFFD8924E;
    static final int STEEL      = 0xFF7A746E;
    static final int EMBER      = 0xFFFF7A1A;

    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    private final PoseStack poseStack;
    private final VertexConsumer consumer;
    private final int packedLight;

    private MechanicalArmCuboidRenderer(PoseStack poseStack, VertexConsumer consumer, int packedLight) {
        this.poseStack = poseStack;
        this.consumer = consumer;
        this.packedLight = packedLight;
    }

    static MechanicalArmCuboidRenderer metal(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return new MechanicalArmCuboidRenderer(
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

        float r = ((color >> 16) & 0xFF) / 255.0f;
        float g = ((color >> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;
        float a = ((color >> 24) & 0xFF) / 255.0f;

        float hx = sx * 0.5f;
        float hy = sy * 0.5f;
        float hz = sz * 0.5f;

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
        Vector3f normal = pose.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        float tx = normal.x();
        float ty = normal.y();
        float tz = normal.z();
        consumer.addVertex(matrix, x1, y1, z1).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a).setUv(u2, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x3, y3, z3).setColor(r, g, b, a).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
        consumer.addVertex(matrix, x4, y4, z4).setColor(r, g, b, a).setUv(0, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(tx, ty, tz);
    }
}
