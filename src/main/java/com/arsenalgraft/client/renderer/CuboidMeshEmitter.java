package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Shared solid cuboid mesh emitter for Arsenal procedural renderers. */
public final class CuboidMeshEmitter {
    private CuboidMeshEmitter() {
    }

    public static void cube(PoseStack.Pose pose, VertexConsumer consumer, int light, int color,
                            float sx, float sy, float sz, Vector3f normalScratch) {
        cube(pose, consumer, light, color, sx, sy, sz, normalScratch, false);
    }

    public static void cube(PoseStack.Pose pose, VertexConsumer consumer, int light, int color,
                            float sx, float sy, float sz, Vector3f normalScratch, boolean normalizedUv) {
        cube(pose, consumer, light, color, sx, sy, sz, normalScratch, normalizedUv, 1.0F);
    }

    public static void cube(PoseStack.Pose pose, VertexConsumer consumer, int light, int color,
                            float sx, float sy, float sz, Vector3f normalScratch,
                            boolean normalizedUv, float tileScale) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        float a = ((color >> 24) & 0xFF) / 255.0F;
        float hx = sx * 0.5F;
        float hy = sy * 0.5F;
        float hz = sz * 0.5F;
        float uX = normalizedUv ? 1.0F : sx * tileScale;
        float uY = normalizedUv ? 1.0F : sy * tileScale;
        float uZ = normalizedUv ? 1.0F : sz * tileScale;

        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz,
                0, 1, 0, uX, uZ);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz,
                0, -1, 0, uX, uZ);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz,
                0, 0, 1, uX, uY);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz,
                0, 0, -1, uX, uY);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz,
                1, 0, 0, uZ, uY);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz,
                -1, 0, 0, uZ, uY);
    }

    public static void plate(PoseStack.Pose pose, VertexConsumer consumer, int light, int color,
                             float sx, float sy, float sz, Vector3f normalScratch) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        float a = ((color >> 24) & 0xFF) / 255.0F;
        float hx = sx * 0.5F;
        float hy = sy * 0.5F;
        float hz = sz * 0.5F;

        if (sy <= sx && sy <= sz) {
            addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                    -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz,
                    0, 1, 0, 1, 1);
            addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                    -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz,
                    0, -1, 0, 1, 1);
            return;
        }
        if (sx <= sz) {
            addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                    hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz,
                    1, 0, 0, 1, 1);
            addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                    -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz,
                    -1, 0, 0, 1, 1);
            return;
        }
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz,
                0, 0, 1, 1, 1);
        addQuad(pose, consumer, normalScratch, light, r, g, b, a,
                hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz,
                0, 0, -1, 1, 1);
    }

    private static void addQuad(PoseStack.Pose pose, VertexConsumer consumer, Vector3f normalScratch, int light,
                                float r, float g, float b, float a,
                                float x1, float y1, float z1,
                                float x2, float y2, float z2,
                                float x3, float y3, float z3,
                                float x4, float y4, float z4,
                                float nx, float ny, float nz,
                                float u2, float v2) {
        Matrix4f matrix = pose.pose();
        Vector3f normal = pose.normal().transform(normalScratch.set(nx, ny, nz)).normalize();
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
