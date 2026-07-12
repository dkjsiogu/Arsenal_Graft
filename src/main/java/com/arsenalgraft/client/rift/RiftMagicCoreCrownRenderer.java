package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Adds the wide suspended crown silhouette and its mid-height page constellation. */
final class RiftMagicCoreCrownRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private RiftMagicCoreCrownRenderer() {
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间;billboard 朝向计算依赖此约定)。 */
    static void renderCantileverOcclusion(VertexConsumer consumer, Matrix4f matrix, float time,
                                          Vec3 localCameraPos) {
        Vec3 camera = localCameraPos;
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F + (float) Math.PI / 8.0F;
            float sway = (float) Math.sin(time * 0.014F + i * 0.73F) * 0.035F;
            float innerRadius = 4.48F;
            float shoulderRadius = 5.42F + (i % 2) * 0.20F;
            float outerRadius = 6.34F + (i % 2) * 0.24F;
            float innerX = radialX(angle, innerRadius);
            float innerZ = radialZ(angle, innerRadius);
            float shoulderX = radialX(angle, shoulderRadius);
            float shoulderZ = radialZ(angle, shoulderRadius);
            float outerX = radialX(angle, outerRadius);
            float outerZ = radialZ(angle, outerRadius);

            beam(matrix, consumer, camera,
                    innerX, 7.50F + sway, innerZ,
                    shoulderX, 7.92F + sway, shoulderZ,
                    0.14F, 5, 0, 18, 174);
            beam(matrix, consumer, camera,
                    shoulderX, 7.92F + sway, shoulderZ,
                    outerX, 7.66F + sway, outerZ,
                    0.16F, 4, 0, 16, 182);
            beam(matrix, consumer, camera,
                    outerX, 7.70F + sway, outerZ,
                    outerX, 6.36F + sway, outerZ,
                    0.095F, 4, 0, 18, 164);
            beam(matrix, consumer, camera,
                    outerX, 6.42F + sway, outerZ,
                    radialX(angle, 5.48F), 6.92F + sway, radialZ(angle, 5.48F),
                    0.090F, 5, 0, 20, 144);
        }
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间)。 */
    static void renderCantileverGlow(VertexConsumer consumer, Matrix4f matrix, float time,
                                     Vec3 localCameraPos) {
        Vec3 camera = localCameraPos;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.052F + 0.8F);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F + (float) Math.PI / 8.0F;
            float sway = (float) Math.sin(time * 0.014F + i * 0.73F) * 0.035F;
            float innerRadius = 4.48F;
            float shoulderRadius = 5.42F + (i % 2) * 0.20F;
            float outerRadius = 6.34F + (i % 2) * 0.24F;
            float innerX = radialX(angle, innerRadius);
            float innerZ = radialZ(angle, innerRadius);
            float shoulderX = radialX(angle, shoulderRadius);
            float shoulderZ = radialZ(angle, shoulderRadius);
            float outerX = radialX(angle, outerRadius);
            float outerZ = radialZ(angle, outerRadius);
            int blue = i % 2 == 0 ? 255 : 224;

            beam(matrix, consumer, camera,
                    innerX, 7.54F + sway, innerZ,
                    shoulderX, 7.96F + sway, shoulderZ,
                    0.024F, 154, 84, blue, (int) (36 + pulse * 12));
            beam(matrix, consumer, camera,
                    shoulderX, 7.96F + sway, shoulderZ,
                    outerX, 7.70F + sway, outerZ,
                    0.026F, 112, 174, 255, (int) (32 + pulse * 10));
            beam(matrix, consumer, camera,
                    outerX, 7.68F + sway, outerZ,
                    outerX, 6.38F + sway, outerZ,
                    0.022F, 188, 92, 255, (int) (32 + pulse * 10));
            beam(matrix, consumer, camera,
                    outerX, 7.78F + sway, outerZ,
                    outerX, 8.34F + sway, outerZ,
                    0.032F, 126, 202, 255, (int) (54 + pulse * 16));
            drawDiamond(matrix, consumer, outerX, 8.42F + sway, outerZ,
                    0.090F, 174, 222, 255, (int) (78 + pulse * 22));

            float beadRadius = outerRadius - 0.18F;
            for (int bead = 0; bead < 3; bead++) {
                float beadY = 7.18F - bead * 0.34F + sway;
                drawDiamond(matrix, consumer, radialX(angle, beadRadius), beadY,
                        radialZ(angle, beadRadius), 0.040F - bead * 0.006F,
                        202, 106, 255, 68 + bead * 10);
            }
        }
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间)。 */
    static void renderApexLanternOcclusion(VertexConsumer consumer, Matrix4f matrix, float time,
                                           Vec3 localCameraPos) {
        Vec3 camera = localCameraPos;
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 3.48F + (i % 2) * 0.46F;
            float sway = (float) Math.sin(time * 0.012F + i * 0.63F) * 0.025F;
            float x = radialX(angle, radius);
            float z = radialZ(angle, radius);
            float innerX = radialX(angle, radius - 0.82F);
            float innerZ = radialZ(angle, radius - 0.82F);
            float top = 9.26F + (i % 2) * 0.28F + sway;

            beam(matrix, consumer, camera,
                    x, 8.02F + sway, z,
                    x, top, z,
                    0.13F, 4, 0, 18, 188);
            beam(matrix, consumer, camera,
                    innerX, 8.10F + sway, innerZ,
                    x, 8.54F + sway, z,
                    0.10F, 5, 0, 22, 162);
            beam(matrix, consumer, camera,
                    x, top - 0.18F, z,
                    radialX(angle, radius - 0.22F), top + 0.34F, radialZ(angle, radius - 0.22F),
                    0.075F, 3, 0, 16, 174);
        }
        beam(matrix, consumer, camera,
                0.0F, 8.10F, 0.0F,
                0.0F, 9.92F, 0.0F,
                0.16F, 3, 0, 16, 202);
    }

    /** localCameraPos:相机位置(BER 局部空间,与端点同空间)。 */
    static void renderApexLanternGlow(VertexConsumer consumer, Matrix4f matrix, float time,
                                      Vec3 localCameraPos) {
        Vec3 camera = localCameraPos;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.058F + 2.0F);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 3.48F + (i % 2) * 0.46F;
            float sway = (float) Math.sin(time * 0.012F + i * 0.63F) * 0.025F;
            float x = radialX(angle, radius);
            float z = radialZ(angle, radius);
            float top = 9.26F + (i % 2) * 0.28F + sway;
            int red = i % 2 == 0 ? 126 : 176;
            int green = i % 2 == 0 ? 202 : 112;

            beam(matrix, consumer, camera,
                    x, 8.20F + sway, z,
                    x, top, z,
                    0.030F, red, green, 255, (int) (72 + pulse * 22));
            drawDiamond(matrix, consumer, x, top + 0.10F, z,
                    0.11F, 180, 224, 255, (int) (104 + pulse * 30));
            drawDiamond(matrix, consumer, x, 8.54F + sway, z,
                    0.050F, 214, 112, 255, (int) (70 + pulse * 18));
        }
        beam(matrix, consumer, camera,
                0.0F, 8.34F, 0.0F,
                0.0F, 9.98F, 0.0F,
                0.040F, 154, 214, 255, (int) (92 + pulse * 26));
        drawDiamond(matrix, consumer, 0.0F, 10.08F, 0.0F,
                0.15F, 226, 238, 255, (int) (126 + pulse * 34));
    }

    static void renderMidCrownPages(VertexConsumer consumer, Matrix4f matrix, float time) {
        for (int i = 0; i < 10; i++) {
            int track = i % 2;
            int slot = i / 2;
            float angle = TWO_PI * slot / 5.0F + 0.18F + track * 0.54F
                    + (float) Math.sin(time * 0.010F + i * 0.91F) * 0.045F;
            float radius = track == 0 ? 4.92F : 5.66F;
            float y = (track == 0 ? 5.26F : 5.98F)
                    + (float) Math.sin(time * 0.026F + i) * 0.09F;
            float tangent = angle + (float) Math.PI * 0.5F;
            float halfWidth = track == 0 ? 0.25F : 0.21F;
            float halfHeight = track == 0 ? 0.28F : 0.23F;
            float curl = (i % 2 == 0 ? 1.0F : -1.0F) * 0.07F;
            float x = radialX(angle, radius);
            float z = radialZ(angle, radius);
            float ux = (float) Math.cos(tangent) * halfWidth;
            float uz = (float) Math.sin(tangent) * halfWidth;
            float nx = (float) Math.cos(angle) * curl;
            float nz = (float) Math.sin(angle) * curl;
            int alpha = track == 0 ? 82 : 68;

            drawPage(matrix, consumer,
                    x - ux, y - halfHeight, z - uz,
                    x + ux, y - halfHeight, z + uz,
                    x + ux + nx, y + halfHeight, z + uz + nz,
                    x - ux + nx, y + halfHeight, z - uz + nz,
                    255, 214, 158, alpha);
            if (i % 3 == 0) {
                drawDiamond(matrix, consumer, x + nx, y + halfHeight + 0.10F, z + nz,
                        0.034F, 186, 104, 255, 74);
            }
        }
    }

    private static void beam(Matrix4f matrix, VertexConsumer consumer, Vec3 camera,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float width, int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera,
                x0, y0, z0, x1, y1, z1, width, red, green, blue, alpha);
    }

    private static void drawPage(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az,
                                 float bx, float by, float bz,
                                 float cx, float cy, float cz,
                                 float dx, float dy, float dz,
                                 int red, int green, int blue, int alpha) {
        vertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        vertex(matrix, consumer, bx, by, bz, red, green, blue, alpha);
        vertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
        vertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        vertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
        vertex(matrix, consumer, dx, dy, dz, red, green, blue, alpha);
    }

    private static void drawDiamond(Matrix4f matrix, VertexConsumer consumer,
                                    float x, float y, float z, float radius,
                                    int red, int green, int blue, int alpha) {
        vertex(matrix, consumer, x - radius, y, z, red, green, blue, alpha);
        vertex(matrix, consumer, x, y + radius, z, red, green, blue, alpha);
        vertex(matrix, consumer, x + radius, y, z, red, green, blue, alpha);
        vertex(matrix, consumer, x - radius, y, z, red, green, blue, alpha);
        vertex(matrix, consumer, x + radius, y, z, red, green, blue, alpha);
        vertex(matrix, consumer, x, y - radius, z, red, green, blue, alpha);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer,
                               float x, float y, float z,
                               int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x, y, z, red, green, blue, alpha);
    }

    private static float radialX(float angle, float radius) {
        return (float) Math.cos(angle) * radius;
    }

    private static float radialZ(float angle, float radius) {
        return (float) Math.sin(angle) * radius;
    }
}
