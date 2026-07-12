package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Reinforces the hollow rune vessel as a large, readable shell around the creation star. */
final class RiftMagicCoreVesselRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float CENTER_Y = 3.54F;

    private RiftMagicCoreVesselRenderer() {
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间)。 */
    static void renderOcclusion(VertexConsumer consumer, Matrix4f matrix, float time, Vec3 localCameraPos) {
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                0.0F, CENTER_Y, -0.10F, 0.0F,
                2.68F, 2.70F, 3.08F, 3.14F, 112,
                3, 0, 14, 104);
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                -0.10F, CENTER_Y, 0.0F, 90.0F,
                2.68F, 2.70F, 3.08F, 3.14F, 112,
                4, 0, 18, 92);
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                0.0F, CENTER_Y, 0.0F, 45.0F,
                2.84F, 2.82F, 3.18F, 3.22F, 96,
                5, 0, 20, 56);
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                0.0F, CENTER_Y, 0.0F, -45.0F,
                2.84F, 2.82F, 3.18F, 3.22F, 96,
                5, 0, 20, 56);
        drawApertureLocks(consumer, matrix, time, true, localCameraPos);
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间)。 */
    static void renderTranslucent(VertexConsumer consumer, Matrix4f matrix, float time, Vec3 localCameraPos) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.052F + 0.7F);
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                0.0F, CENTER_Y, -0.16F, 0.0F,
                2.76F, 2.78F, 3.02F, 3.08F, 112,
                186, 72, 255, (int) (58 + pulse * 18));
        RiftMagicCorePrimitiveRenderer.drawVerticalRing(consumer, matrix,
                -0.16F, CENTER_Y, 0.0F, 90.0F,
                2.76F, 2.78F, 3.02F, 3.08F, 112,
                112, 176, 255, (int) (44 + pulse * 14));
        RiftMagicCorePrimitiveRenderer.drawVerticalArcRunes(consumer, matrix,
                0.0F, CENTER_Y, -0.18F, 0.0F, 3.06F,
                time * 0.008F, 24, 230, 118, 255, 118);
        RiftMagicCorePrimitiveRenderer.drawVerticalArcRunes(consumer, matrix,
                -0.18F, CENTER_Y, 0.0F, 90.0F, 3.06F,
                -time * 0.007F, 24, 132, 208, 255, 92);
        drawApertureLocks(consumer, matrix, time, false, localCameraPos);
    }

    private static void drawApertureLocks(VertexConsumer consumer, Matrix4f matrix,
                                          float time, boolean shadow, Vec3 localCameraPos) {
        for (int i = 0; i < 12; i++) {
            float angle = TWO_PI * i / 12.0F + time * (shadow ? 0.0015F : 0.003F);
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float outerX = cos * 3.04F;
            float outerY = CENTER_Y + sin * 3.02F;
            float innerX = cos * 2.60F;
            float innerY = CENTER_Y + sin * 2.56F;
            int red = shadow ? 4 : (i % 2 == 0 ? 208 : 118);
            int green = shadow ? 0 : (i % 2 == 0 ? 92 : 184);
            int blue = shadow ? 18 : 255;
            int alpha = shadow ? 58 : 94;
            float width = shadow ? 0.045F : 0.030F;

            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    outerX, outerY, -0.18F,
                    innerX, innerY, -0.18F,
                    width, red, green, blue, alpha);
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    -0.18F, outerY, outerX,
                    -0.18F, innerY, innerX,
                    width, red, green, blue, Math.max(24, alpha - 18));
        }
    }
}
