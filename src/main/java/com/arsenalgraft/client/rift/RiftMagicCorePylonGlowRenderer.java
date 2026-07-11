package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Reinforces the eight signed-off rune pylons with readable blue crystal lamp cores. */
final class RiftMagicCorePylonGlowRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private RiftMagicCorePylonGlowRenderer() {
    }

    static void render(VertexConsumer consumer, Matrix4f matrix, float time) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.064F + 1.1F);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 6.80F;
            float x = (float) Math.sin(angle) * radius;
            float z = (float) Math.cos(angle) * radius;
            float y = 6.36F + (float) Math.sin(time * 0.022F + i) * 0.035F;

            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera,
                    x, y - 0.54F, z, x, y + 0.50F, z,
                    0.072F, 92, 166, 255, (int) (88 + pulse * 26));
            drawDiamondXY(matrix, consumer, x, y, z, 0.34F,
                    108, 196, 255, (int) (82 + pulse * 24));
            drawDiamondYZ(matrix, consumer, x, y, z, 0.30F,
                    146, 106, 255, (int) (60 + pulse * 18));
            drawDiamondXZ(matrix, consumer, x, y + 0.04F, z, 0.28F,
                    116, 216, 255, (int) (72 + pulse * 22));
            drawDiamondXY(matrix, consumer, x, y + 0.12F, z, 0.16F,
                    226, 242, 255, (int) (108 + pulse * 32));
        }
    }

    private static void drawDiamondXY(Matrix4f matrix, VertexConsumer consumer,
                                      float x, float y, float z, float radius,
                                      int red, int green, int blue, int alpha) {
        triangle(matrix, consumer,
                x, y + radius, z,
                x - radius, y, z,
                x, y - radius, z,
                red, green, blue, alpha);
        triangle(matrix, consumer,
                x, y + radius, z,
                x, y - radius, z,
                x + radius, y, z,
                red, green, blue, alpha);
    }

    private static void drawDiamondYZ(Matrix4f matrix, VertexConsumer consumer,
                                      float x, float y, float z, float radius,
                                      int red, int green, int blue, int alpha) {
        triangle(matrix, consumer,
                x, y + radius, z,
                x, y, z - radius,
                x, y - radius, z,
                red, green, blue, alpha);
        triangle(matrix, consumer,
                x, y + radius, z,
                x, y - radius, z,
                x, y, z + radius,
                red, green, blue, alpha);
    }

    private static void drawDiamondXZ(Matrix4f matrix, VertexConsumer consumer,
                                      float x, float y, float z, float radius,
                                      int red, int green, int blue, int alpha) {
        triangle(matrix, consumer,
                x, y, z - radius,
                x - radius, y, z,
                x, y, z + radius,
                red, green, blue, alpha);
        triangle(matrix, consumer,
                x, y, z - radius,
                x, y, z + radius,
                x + radius, y, z,
                red, green, blue, alpha);
    }

    private static void triangle(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az,
                                 float bx, float by, float bz,
                                 float cx, float cy, float cz,
                                 int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx, by, bz, red, green, blue, alpha / 2);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha / 2);
    }
}
