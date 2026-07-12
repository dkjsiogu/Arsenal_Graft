package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** High-order magic-core primitives that cuboid resources cannot express cleanly. */
final class RiftMagicCorePrimitiveRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    static final float OUTER_DISC_INNER_RADIUS = 7.62F;
    static final float OUTER_DISC_OUTER_RADIUS = 7.84F;
    static final float PAGE_ORBIT_NEAR_RADIUS = 5.20F;
    static final float PAGE_ORBIT_MIDDLE_RADIUS = 5.92F;
    static final float PAGE_ORBIT_FAR_RADIUS = 6.64F;
    static final float CREATION_STAR_BASE_RADIUS = 1.04F;
    static final int UPPER_CROWN_TIER_COUNT = 3;

    private RiftMagicCorePrimitiveRenderer() {
    }

    /**
     * @param localCameraPos 相机位置,已转换到与本渲染器端点相同的 BER 局部空间
     *                       (camera-facing 光束的朝向计算要求两者同空间)。
     */
    static void render(PoseStack poseStack, MultiBufferSource buffer, Vec3 localCameraPos) {
        float time = Minecraft.getInstance().level == null ? 0.0F : Minecraft.getInstance().level.getGameTime();
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer occlusion = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_OCCLUSION);
        drawRitualMassShadows(occlusion, matrix);
        drawFragmentedRitualMass(occlusion, matrix, time);
        drawCentralCoreBackdrop(occlusion, matrix);
        drawCentralFocusWell(occlusion, matrix);
        drawCentralHollowVesselShadow(occlusion, matrix);
        RiftMagicCoreVesselRenderer.renderOcclusion(occlusion, matrix, time, localCameraPos);
        drawUpperCrownShadowMass(occlusion, matrix, time);
        drawUpperCrownTierPlates(occlusion, matrix, time);
        drawUpperCrownOuterSpireMass(occlusion, matrix, time);
        RiftMagicCoreCrownRenderer.renderCantileverOcclusion(occlusion, matrix, time, localCameraPos);
        RiftMagicCoreCrownRenderer.renderApexLanternOcclusion(occlusion, matrix, time, localCameraPos);

        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        drawContinuousRitualDiscs(glow, matrix, time);
        drawBrokenRuneGlow(glow, matrix, time);
        drawCentralHollowVesselGlow(glow, matrix, time);
        drawCentralHollowVesselOuterCage(glow, matrix, time);
        drawVesselEnergyLattice(glow, matrix, time);
        drawParticleBloom(glow, matrix, time);
        RiftMagicCorePylonGlowRenderer.render(glow, matrix, time, localCameraPos);

        VertexConsumer translucent = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_TRANSLUCENT);
        RiftMagicCoreVesselRenderer.renderTranslucent(translucent, matrix, time, localCameraPos);
        drawUpperSigilCrown(translucent, matrix, time, localCameraPos);
        drawUpperCrownApex(translucent, matrix, time, localCameraPos);
        drawUpperCrownOuterSpireGlow(translucent, matrix, time, localCameraPos);
        drawUpperCrownHangingVeil(translucent, matrix, time);
        RiftMagicCoreCrownRenderer.renderCantileverGlow(translucent, matrix, time, localCameraPos);
        RiftMagicCoreCrownRenderer.renderApexLanternGlow(translucent, matrix, time, localCameraPos);
        drawFloatingPageHalo(translucent, matrix, time);
        RiftMagicCoreCrownRenderer.renderMidCrownPages(translucent, matrix, time);
    }

    static void renderCreationStar(PoseStack poseStack, MultiBufferSource buffer) {
        float time = Minecraft.getInstance().level == null ? 0.0F : Minecraft.getInstance().level.getGameTime();
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer star = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_STAR_GLOW);
        drawCreationStar(star, matrix, time);
        VertexConsumer halo = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_OVERLAY_GLOW);
        drawCreationStarHalo(halo, matrix, time);
    }

    private static void drawContinuousRitualDiscs(VertexConsumer consumer, Matrix4f matrix, float time) {
        float pulse = pulse(time, 0.071F, 0.0F);
        drawHorizontalRing(consumer, matrix, 0.76F,
                OUTER_DISC_INNER_RADIUS, OUTER_DISC_OUTER_RADIUS, 112,
                112, 44, 214, (int) (5 + pulse * 2));
        drawHorizontalRing(consumer, matrix, 0.98F, 6.56F, 6.82F, 104,
                150, 54, 226, (int) (8 + pulse * 3));
        drawHorizontalRing(consumer, matrix, 1.32F, 4.76F, 5.18F, 104,
                116, 70, 236, (int) (36 + pulse * 10));
        drawHorizontalRing(consumer, matrix, 1.74F, 3.18F, 3.52F, 96,
                194, 74, 246, (int) (36 + pulse * 10));
        drawSegmentedRuneRail(consumer, matrix, 0.86F, 8.02F, 32, time * 0.010F,
                218, 112, 255, 48);
        drawSegmentedRuneRail(consumer, matrix, 1.12F, 7.02F, 28, -time * 0.012F,
                162, 88, 244, 44);
        drawSegmentedRuneRail(consumer, matrix, 1.28F, 6.02F, 32, -time * 0.014F,
                180, 92, 255, 62);
        drawSegmentedRuneRail(consumer, matrix, 1.78F, 3.62F, 28, -time * 0.018F,
                150, 226, 255, 70);
    }

    private static void drawRitualMassShadows(VertexConsumer dark, Matrix4f matrix) {
        drawHorizontalRing(dark, matrix, 0.70F, 6.62F, 8.52F, 128,
                8, 0, 18, 190);
        drawHorizontalRing(dark, matrix, 1.06F, 4.80F, 7.10F, 128,
                10, 0, 24, 150);
        drawHorizontalRing(dark, matrix, 1.48F, 2.86F, 5.08F, 112,
                12, 0, 30, 126);
    }

    private static void drawFragmentedRitualMass(VertexConsumer dark, Matrix4f matrix, float time) {
        drawHorizontalShardBand(dark, matrix, 0.58F, 7.86F, 72, time * 0.003F,
                0.46F, 0.40F, 0.52F, 7, 0, 18, 174);
        drawHorizontalShardBand(dark, matrix, 0.92F, 6.82F, 64, -time * 0.004F,
                0.40F, 0.34F, 0.44F, 10, 0, 28, 150);
        drawHorizontalShardBand(dark, matrix, 1.28F, 5.08F, 52, time * 0.005F,
                0.34F, 0.30F, 0.38F, 12, 0, 34, 126);
        drawVerticalShardCurtain(dark, matrix, 2.72F, 3.46F, 30, time * 0.004F,
                0.34F, 0.68F, 4, 0, 18, 142);
        drawVerticalShardCurtain(dark, matrix, 3.06F, 3.44F, 36, -time * 0.003F,
                0.26F, 0.48F, 8, 0, 28, 116);
    }

    private static void drawCentralCoreBackdrop(VertexConsumer dark, Matrix4f matrix) {
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, -0.04F, 0.0F,
                0.08F, 0.08F, 1.08F, 1.20F, 88,
                1, 0, 8, 228);
        drawVerticalRing(dark, matrix, -0.04F, 3.54F, 0.0F, 90.0F,
                0.08F, 0.08F, 1.08F, 1.20F, 88,
                1, 0, 8, 210);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, -0.08F, 0.0F,
                1.14F, 1.22F, 2.58F, 2.76F, 104,
                5, 0, 18, 236);
        drawVerticalRing(dark, matrix, -0.08F, 3.54F, 0.0F, 90.0F,
                1.14F, 1.22F, 2.58F, 2.76F, 104,
                6, 0, 22, 214);
        drawHorizontalRing(dark, matrix, 3.54F, 0.10F, 1.38F, 96,
                1, 0, 8, 202);
        drawHorizontalRing(dark, matrix, 3.48F, 0.72F, 2.58F, 104,
                4, 0, 16, 214);
        drawHorizontalRing(dark, matrix, 3.58F, 1.26F, 2.26F, 96,
                8, 0, 24, 174);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, -0.18F, 0.0F,
                0.42F, 0.50F, 2.34F, 2.54F, 96,
                3, 0, 14, 230);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, 0.18F, 90.0F,
                0.42F, 0.50F, 2.34F, 2.54F, 96,
                5, 0, 18, 214);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, 0.0F, 45.0F,
                1.44F, 1.58F, 2.20F, 2.42F, 80,
                8, 0, 24, 154);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, 0.0F, -45.0F,
                1.44F, 1.58F, 2.20F, 2.42F, 80,
                8, 0, 24, 154);
    }

    private static void drawCentralHollowVesselShadow(VertexConsumer dark, Matrix4f matrix) {
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, 0.0F, 0.0F,
                1.96F, 2.18F, 2.18F, 2.42F, 72,
                3, 0, 12, 196);
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, 0.0F, 90.0F,
                1.96F, 2.18F, 2.18F, 2.42F, 72,
                3, 0, 12, 176);
    }

    private static void drawCentralFocusWell(VertexConsumer dark, Matrix4f matrix) {
        drawVerticalRing(dark, matrix, 0.0F, 3.54F, -0.26F, 0.0F,
                0.0F, 0.0F, 0.92F, 1.06F, 72,
                1, 0, 9, 210);
        drawVerticalRing(dark, matrix, -0.26F, 3.54F, 0.0F, 90.0F,
                0.0F, 0.0F, 0.92F, 1.06F, 72,
                2, 0, 12, 172);
        drawHorizontalRing(dark, matrix, 3.54F, 0.0F, 0.82F, 72,
                2, 0, 12, 156);
    }

    private static void drawUpperCrownShadowMass(VertexConsumer dark, Matrix4f matrix, float time) {
        drawHorizontalRing(dark, matrix, 6.24F, 4.78F, 5.34F, 112,
                5, 0, 18, 174);
        drawHorizontalRing(dark, matrix, 7.12F, 4.20F, 4.90F, 112,
                6, 0, 22, 164);
        drawHorizontalRing(dark, matrix, 8.02F, 3.56F, 4.36F, 104,
                7, 0, 24, 156);
        drawHorizontalRing(dark, matrix, 8.92F, 3.36F, 3.80F, 96,
                4, 0, 16, 104);
        drawHorizontalShardBand(dark, matrix, 6.42F, 5.02F, 56, time * 0.004F,
                0.36F, 0.30F, 0.54F, 8, 0, 28, 138);
        drawHorizontalShardBand(dark, matrix, 7.38F, 4.18F, 44, -time * 0.005F,
                0.30F, 0.24F, 0.46F, 12, 0, 38, 118);
        drawHorizontalShardBand(dark, matrix, 8.42F, 4.44F, 52, time * 0.003F,
                0.34F, 0.22F, 0.38F, 5, 0, 18, 106);
    }

    private static void drawUpperCrownTierPlates(VertexConsumer dark, Matrix4f matrix, float time) {
        for (int tier = 0; tier < UPPER_CROWN_TIER_COUNT; tier++) {
            int count = 12 - tier * 2;
            float radius = 5.18F - tier * 0.48F;
            float y = 6.34F + tier * 0.86F;
            float rotation = tier * 0.17F + time * (tier % 2 == 0 ? 0.0015F : -0.0015F);
            for (int i = 0; i < count; i++) {
                float angle = TWO_PI * i / count + rotation;
                float stagger = (i % 2 == 0 ? -0.08F : 0.08F);
                drawHorizontalPlate(matrix, dark, angle, radius + stagger, y,
                        0.38F - tier * 0.025F, 0.22F,
                        7 + tier * 2, 2, 22 + tier * 5, 188 - tier * 14);
            }
        }
    }

    private static void drawUpperCrownOuterSpireMass(VertexConsumer dark, Matrix4f matrix, float time) {
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 4.42F + (i % 2) * 0.42F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float wobble = (float) Math.sin(time * 0.018F + i) * 0.04F;
            drawVerticalTangentPlate(matrix, dark, angle, x, 7.14F + wobble, z,
                    0.22F, 0.34F, 4, 0, 18, 166);
            drawVerticalTangentPlate(matrix, dark, angle, x, 8.32F + wobble, z,
                    0.20F, 0.36F, 4, 0, 18, 158);
            drawHorizontalPlate(matrix, dark, angle, radius, 8.94F + wobble,
                    0.42F, 0.24F, 4, 0, 18, 160);
            drawHorizontalPlate(matrix, dark, angle, radius, 8.04F + wobble,
                    0.56F, 0.20F, 4, 0, 18, 128);
            drawHorizontalPlate(matrix, dark, angle, radius, 7.10F + wobble,
                    0.54F, 0.30F, 5, 0, 20, 150);
        }
        for (int i = 0; i < 8; i++) {
            float angle0 = TWO_PI * i / 8.0F;
            float angle1 = TWO_PI * (i + 1) / 8.0F;
            float r0 = 4.42F + (i % 2) * 0.42F;
            float r1 = 4.42F + ((i + 1) % 2) * 0.42F;
            drawSegmentTrianglePair(matrix, dark,
                    (float) Math.cos(angle0) * r0, 8.96F, (float) Math.sin(angle0) * r0,
                    (float) Math.cos(angle1) * r1, 8.96F, (float) Math.sin(angle1) * r1,
                    0.18F, 4, 0, 18, 144);
            drawSegmentTrianglePair(matrix, dark,
                    (float) Math.cos(angle0) * (r0 - 0.10F), 8.04F, (float) Math.sin(angle0) * (r0 - 0.10F),
                    (float) Math.cos(angle1) * (r1 - 0.10F), 8.04F, (float) Math.sin(angle1) * (r1 - 0.10F),
                    0.14F, 4, 0, 18, 124);
            drawSegmentTrianglePair(matrix, dark,
                    (float) Math.cos(angle0) * (r0 - 0.20F), 7.12F, (float) Math.sin(angle0) * (r0 - 0.20F),
                    (float) Math.cos(angle1) * (r1 - 0.20F), 7.12F, (float) Math.sin(angle1) * (r1 - 0.20F),
                    0.15F, 5, 0, 20, 124);
        }
        for (int i = 0; i < 24; i++) {
            float angle = TWO_PI * i / 24.0F;
            float radius = 4.72F + (i % 3) * 0.12F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float railY = i % 2 == 0 ? 7.42F : 8.52F;
            drawVerticalTangentPlate(matrix, dark, angle, x, railY, z,
                    0.28F, 0.18F, 4, 0, 18, 122);
            if (i % 2 == 0) {
                drawVerticalTangentPlate(matrix, dark, angle, x * 0.94F, 6.42F, z * 0.94F,
                        0.10F, 0.54F, 4, 0, 18, 104);
            }
        }
        for (int i = 0; i < 32; i++) {
            float angle = TWO_PI * i / 32.0F;
            float radius = 5.18F + (i % 4) * 0.16F;
            float y = i % 2 == 0 ? 8.62F : 7.54F;
            drawHorizontalPlate(matrix, dark, angle, radius, y,
                    0.34F, 0.20F, 4, 0, 18, 112);
            if (i % 4 == 0) {
                float x = (float) Math.cos(angle) * (radius + 0.10F);
                float z = (float) Math.sin(angle) * (radius + 0.10F);
                drawVerticalTangentPlate(matrix, dark, angle, x, 8.06F, z,
                        0.16F, 0.32F, 4, 0, 18, 108);
            }
        }
    }

    private static void drawBrokenRuneGlow(VertexConsumer consumer, Matrix4f matrix, float time) {
        drawRuneShardBand(consumer, matrix, 0.82F, 8.04F, 60, time * 0.010F,
                246, 104, 255, 92);
        drawRuneShardBand(consumer, matrix, 1.05F, 6.70F, 52, -time * 0.012F,
                156, 110, 255, 76);
        drawRuneShardBand(consumer, matrix, 1.40F, 5.10F, 44, time * 0.014F,
                226, 82, 255, 68);
        drawVerticalRuneShards(consumer, matrix, 2.58F, 3.56F, 32, -time * 0.010F,
                218, 76, 255, 88);
    }

    private static void drawCentralHollowVesselGlow(VertexConsumer glow, Matrix4f matrix, float time) {
        float pulse = pulse(time, 0.093F, 1.4F);
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, 0.0F,
                1.52F, 1.74F, 2.10F, 2.34F, 96,
                226, 92, 255, (int) (108 + pulse * 38));
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, 90.0F,
                1.52F, 1.74F, 2.10F, 2.34F, 96,
                128, 190, 255, (int) (76 + pulse * 28));
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, 45.0F,
                1.40F, 1.58F, 1.92F, 2.12F, 80,
                166, 82, 255, (int) (50 + pulse * 18));
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, -45.0F,
                1.40F, 1.58F, 1.92F, 2.12F, 80,
                166, 82, 255, (int) (50 + pulse * 18));
        drawVerticalArcRunes(glow, matrix, 0.0F, 3.54F, 0.0F, 0.0F, 2.36F,
                time * 0.016F, 18, 250, 150, 255, 150);
        drawVerticalArcRunes(glow, matrix, 0.0F, 3.54F, 0.0F, 90.0F, 2.36F,
                -time * 0.014F, 18, 146, 214, 255, 118);
        drawHorizontalRing(glow, matrix, 3.62F, 1.16F, 2.20F, 96,
                220, 70, 255, (int) (58 + pulse * 24));
        drawSegmentedRuneRail(glow, matrix, 3.66F, 2.08F, 24, time * 0.024F,
                250, 132, 255, 110);
    }

    private static void drawCentralHollowVesselOuterCage(VertexConsumer glow, Matrix4f matrix, float time) {
        float pulse = pulse(time, 0.067F, 0.9F);
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, 22.5F,
                2.18F, 2.38F, 2.48F, 2.70F, 88,
                156, 92, 255, (int) (38 + pulse * 14));
        drawVerticalRing(glow, matrix, 0.0F, 3.54F, 0.0F, 67.5F,
                2.18F, 2.38F, 2.48F, 2.70F, 88,
                118, 188, 255, (int) (30 + pulse * 10));
        drawVerticalArcRunes(glow, matrix, 0.0F, 3.54F, 0.0F, 22.5F, 2.64F,
                time * 0.011F, 16, 226, 116, 255, 92);
        drawVerticalArcRunes(glow, matrix, 0.0F, 3.54F, 0.0F, 67.5F, 2.64F,
                -time * 0.010F, 16, 132, 206, 255, 72);
    }

    private static void drawVesselEnergyLattice(VertexConsumer consumer, Matrix4f matrix, float time) {
        for (int i = 0; i < 12; i++) {
            float angle = TWO_PI * i / 12.0F + time * 0.006F;
            float x0 = (float) Math.cos(angle) * 1.78F;
            float z0 = (float) Math.sin(angle) * 1.78F;
            float x1 = (float) Math.cos(angle + 0.12F) * 1.38F;
            float z1 = (float) Math.sin(angle + 0.12F) * 1.38F;
            drawSegmentTrianglePair(matrix, consumer, x0, 2.16F, z0, x1, 4.92F, z1,
                    0.034F, 188, 72, 255, 92);
        }
    }

    private static void drawCreationStar(VertexConsumer consumer, Matrix4f matrix, float time) {
        float pulse = pulse(time, 0.12F, 0.5F);
        float radius = CREATION_STAR_BASE_RADIUS + pulse * 0.07F;
        float focus = pulse(time, 0.076F, 2.2F);
        drawVerticalRing(consumer, matrix, 0.0F, 3.54F, -0.18F, 0.0F,
                1.08F, 1.14F, 1.24F, 1.34F, 72,
                186, 70, 255, (int) (18 + focus * 8));
        drawVerticalRing(consumer, matrix, -0.18F, 3.54F, 0.0F, 90.0F,
                1.04F, 1.10F, 1.20F, 1.30F, 72,
                104, 142, 255, (int) (14 + focus * 6));
        drawFacetedCreationStar(consumer, matrix, 0.0F, 3.54F, 0.0F, radius, focus);
        drawCameraFacingCreationStar(consumer, matrix, radius * 0.50F, focus);
        drawStarPlane(consumer, matrix, 0.0F, 3.54F, -0.10F, radius * 1.04F,
                212, 74, 255, (int) (138 + focus * 24));
        drawStarPlaneYZ(consumer, matrix, -0.10F, 3.54F, 0.0F, radius * 0.96F,
                126, 166, 255, (int) (104 + focus * 20));
        drawStarPlaneXZ(consumer, matrix, 0.0F, 3.56F, 0.0F, radius * 0.94F,
                158, 104, 255, (int) (92 + focus * 18));
    }

    private static void drawCreationStarHalo(VertexConsumer consumer, Matrix4f matrix, float time) {
        float focus = pulse(time, 0.076F, 2.2F);
        drawVerticalRing(consumer, matrix, 0.0F, 3.54F, -0.14F, 0.0F,
                1.04F, 1.08F, 1.14F, 1.20F, 64,
                176, 70, 255, (int) (3 + focus * 2));
        drawVerticalRing(consumer, matrix, -0.14F, 3.54F, 0.0F, 90.0F,
                1.00F, 1.04F, 1.10F, 1.16F, 64,
                98, 142, 255, (int) (2 + focus));
    }

    private static void drawUpperSigilCrown(VertexConsumer consumer, Matrix4f matrix, float time,
                                            Vec3 localCameraPos) {
        float pulse = pulse(time, 0.061F, 2.8F);
        drawHorizontalRing(consumer, matrix, 6.32F, 4.86F, 5.24F, 96,
                126, 62, 246, (int) (28 + pulse * 8));
        drawHorizontalRing(consumer, matrix, 7.18F, 4.24F, 4.82F, 96,
                184, 72, 246, (int) (38 + pulse * 12));
        drawHorizontalRing(consumer, matrix, 8.06F, 3.20F, 3.72F, 88,
                112, 142, 246, (int) (30 + pulse * 10));
        drawSegmentedRuneRail(consumer, matrix, 6.52F, 4.92F, 32, time * 0.008F,
                210, 96, 255, 72);
        drawSegmentedRuneRail(consumer, matrix, 7.38F, 4.66F, 32, -time * 0.010F,
                244, 146, 255, 92);
        drawSegmentedRuneRail(consumer, matrix, 8.28F, 4.38F, 32, time * 0.006F,
                124, 190, 255, 58);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F + time * 0.006F;
            float radius = 5.06F + (i % 2) * 0.38F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float y = 6.68F + (float) Math.sin(time * 0.045F + i) * 0.18F;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    x, y - 0.34F, z, x * 0.96F, y + 0.24F, z * 0.96F,
                    0.060F, 186, 78, 255, 132);
        }
    }

    private static void drawUpperCrownApex(VertexConsumer consumer, Matrix4f matrix, float time,
                                           Vec3 localCameraPos) {
        float pulse = pulse(time, 0.054F, 1.7F);
        drawHorizontalRing(consumer, matrix, 8.96F, 3.30F, 3.92F, 96,
                156, 92, 255, (int) (24 + pulse * 10));
        drawSegmentedRuneRail(consumer, matrix, 8.98F, 3.70F, 24, -time * 0.008F,
                210, 126, 255, 58);
        drawHorizontalRing(consumer, matrix, 8.28F, 2.16F, 2.46F, 80,
                164, 82, 255, (int) (34 + pulse * 12));
        drawHorizontalRing(consumer, matrix, 8.72F, 1.08F, 1.34F, 64,
                142, 214, 255, (int) (46 + pulse * 16));
        drawHorizontalRing(consumer, matrix, 9.12F, 0.58F, 0.76F, 48,
                212, 164, 255, (int) (34 + pulse * 14));
        drawHorizontalRing(consumer, matrix, 9.56F, 1.72F, 2.02F, 72,
                118, 176, 255, (int) (28 + pulse * 10));
        drawSegmentedRuneRail(consumer, matrix, 8.42F, 2.34F, 24, time * 0.014F,
                238, 132, 255, 78);
        drawSegmentedRuneRail(consumer, matrix, 8.86F, 1.42F, 18, -time * 0.012F,
                126, 216, 255, 72);
        drawSegmentedRuneRail(consumer, matrix, 9.66F, 2.00F, 24, time * 0.010F,
                196, 118, 255, 64);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F + 0.20F;
            float outerRadius = 3.08F;
            float innerRadius = 1.28F;
            float x0 = (float) Math.cos(angle) * outerRadius;
            float z0 = (float) Math.sin(angle) * outerRadius;
            float x1 = (float) Math.cos(angle) * innerRadius;
            float z1 = (float) Math.sin(angle) * innerRadius;
            drawSegmentTrianglePair(matrix, consumer, x0, 7.64F, z0, x1, 8.72F, z1,
                    0.026F, 150, 82, 255, 70);
        }
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F + 0.38F;
            float radius = 1.76F + (i % 2) * 0.28F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    x, 8.20F, z, x * 0.82F, 9.22F, z * 0.82F,
                    0.034F, 126, 196, 255, (int) (58 + pulse * 20));
            drawSparkTriangle(matrix, consumer, x * 0.82F, 9.24F, z * 0.82F, 0.070F,
                    214, 232, 255, (int) (82 + pulse * 28));
        }
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 2.58F + (i % 2) * 0.34F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    x, 8.12F, z, x * 0.94F, 9.54F, z * 0.94F,
                    0.040F, 132, 112, 255, (int) (70 + pulse * 22));
            drawSparkTriangle(matrix, consumer, x * 0.94F, 9.56F, z * 0.94F, 0.084F,
                    154, 216, 255, (int) (96 + pulse * 30));
        }
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                0.0F, 8.48F, 0.0F, 0.0F, 9.70F, 0.0F,
                0.052F, 150, 216, 255, (int) (92 + pulse * 32));
        drawSparkTriangle(matrix, consumer, 0.0F, 9.72F, 0.0F, 0.13F,
                226, 236, 255, (int) (118 + pulse * 38));
    }

    private static void drawUpperCrownOuterSpireGlow(VertexConsumer consumer, Matrix4f matrix, float time,
                                                     Vec3 localCameraPos) {
        float pulse = pulse(time, 0.049F, 0.4F);
        for (int i = 0; i < 8; i++) {
            float angle = TWO_PI * i / 8.0F;
            float radius = 4.42F + (i % 2) * 0.42F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float innerX = x * 0.92F;
            float innerZ = z * 0.92F;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    x, 7.18F, z, innerX, 8.94F, innerZ,
                    0.038F, 126, 66, 244, (int) (60 + pulse * 20));
            drawSparkTriangle(matrix, consumer, innerX, 9.02F, innerZ, 0.094F,
                    142, 112, 255, (int) (84 + pulse * 24));
        }
        for (int i = 0; i < 8; i++) {
            float angle0 = TWO_PI * i / 8.0F;
            float angle1 = TWO_PI * (i + 1) / 8.0F;
            float r0 = 4.42F + (i % 2) * 0.42F;
            float r1 = 4.42F + ((i + 1) % 2) * 0.42F;
            drawSegmentTrianglePair(matrix, consumer,
                    (float) Math.cos(angle0) * (r0 - 0.08F), 9.02F, (float) Math.sin(angle0) * (r0 - 0.08F),
                    (float) Math.cos(angle1) * (r1 - 0.08F), 9.02F, (float) Math.sin(angle1) * (r1 - 0.08F),
                    0.030F, 158, 92, 255, (int) (54 + pulse * 18));
            drawSegmentTrianglePair(matrix, consumer,
                    (float) Math.cos(angle0) * (r0 - 0.14F), 8.10F, (float) Math.sin(angle0) * (r0 - 0.14F),
                    (float) Math.cos(angle1) * (r1 - 0.14F), 8.10F, (float) Math.sin(angle1) * (r1 - 0.14F),
                    0.026F, 132, 108, 255, (int) (42 + pulse * 14));
            drawSegmentTrianglePair(matrix, consumer,
                    (float) Math.cos(angle0) * (r0 - 0.32F), 7.18F, (float) Math.sin(angle0) * (r0 - 0.32F),
                    (float) Math.cos(angle1) * (r1 - 0.32F), 7.18F, (float) Math.sin(angle1) * (r1 - 0.32F),
                    0.026F, 104, 196, 255, (int) (42 + pulse * 14));
        }
        drawSegmentedRuneRail(consumer, matrix, 9.00F, 4.56F, 32, time * 0.009F,
                142, 78, 244, 44);
        drawSegmentedRuneRail(consumer, matrix, 8.10F, 4.80F, 32, -time * 0.007F,
                104, 128, 244, 34);
        drawSegmentedRuneRail(consumer, matrix, 8.56F, 5.38F, 40, time * 0.006F,
                146, 70, 244, 30);
        drawSegmentedRuneRail(consumer, matrix, 7.42F, 5.62F, 40, -time * 0.005F,
                102, 122, 238, 24);
        for (int i = 0; i < 24; i++) {
            if (i % 3 != 0) {
                continue;
            }
            float angle = TWO_PI * i / 24.0F + time * 0.004F;
            float radius = 4.82F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            drawVerticalTangentPlate(matrix, consumer, angle, x, 8.12F, z,
                    0.030F, 0.18F, 142, 66, 244, (int) (32 + pulse * 9));
        }
        for (int i = 0; i < 16; i++) {
            if (i % 2 != 0) {
                continue;
            }
            float angle = TWO_PI * i / 16.0F + 0.10F;
            float radius = 5.56F + (i % 2) * 0.22F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                    x, 7.54F, z, x * 0.98F, 8.70F, z * 0.98F,
                    0.022F, 124, 82, 244, (int) (28 + pulse * 8));
        }
    }

    private static void drawUpperCrownHangingVeil(VertexConsumer consumer, Matrix4f matrix, float time) {
        for (int i = 0; i < 20; i++) {
            float angle = TWO_PI * i / 20.0F + time * 0.004F;
            float radius = 3.48F + (i % 5) * 0.34F;
            float yTop = 6.44F - (i % 3) * 0.10F;
            float yBottom = 4.72F - (i % 5) * 0.18F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            drawVerticalTangentPlate(matrix, consumer, angle, x, (yTop + yBottom) * 0.5F, z,
                    0.026F, (yTop - yBottom) * 0.5F, 136, 54, 238, 52);
            if (i % 4 == 0) {
                drawSparkTriangle(matrix, consumer, x, yBottom - 0.08F, z, 0.060F,
                        204, 94, 255, 86);
            }
        }
    }

    private static void drawFloatingPageHalo(VertexConsumer consumer, Matrix4f matrix, float time) {
        drawPageOrbit(consumer, matrix, time, 10, PAGE_ORBIT_NEAR_RADIUS,
                3.18F, 0.16F, 0.34F, 0.34F, 100, 0.012F);
        drawPageOrbit(consumer, matrix, time, 8, PAGE_ORBIT_MIDDLE_RADIUS,
                4.02F, 0.56F, 0.29F, 0.29F, 84, -0.010F);
        drawPageOrbit(consumer, matrix, time, 6, PAGE_ORBIT_FAR_RADIUS,
                4.86F, 0.94F, 0.24F, 0.25F, 68, 0.008F);
    }

    private static void drawPageOrbit(VertexConsumer consumer, Matrix4f matrix, float time,
                                      int count, float baseRadius, float baseY, float phase,
                                      float halfWidth, float halfHeight, int alpha, float speed) {
        for (int i = 0; i < count; i++) {
            float angle = TWO_PI * i / count + phase + time * speed
                    + (float) Math.sin(time * 0.010F + i * 0.83F) * 0.025F;
            float radius = baseRadius + (i % 2 == 0 ? -0.08F : 0.08F);
            float y = baseY + (i % 3 - 1) * 0.10F
                    + (float) Math.sin(time * 0.026F + i) * 0.07F;
            float tangent = angle + (float) Math.PI * 0.5F;
            float curl = (i % 2 == 0 ? 1.0F : -1.0F) * 0.07F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float ux = (float) Math.cos(tangent) * halfWidth;
            float uz = (float) Math.sin(tangent) * halfWidth;
            float nx = (float) Math.cos(angle) * curl;
            float nz = (float) Math.sin(angle) * curl;
            drawPageQuad(matrix, consumer,
                    x - ux, y - halfHeight, z - uz,
                    x + ux, y - halfHeight, z + uz,
                    x + ux + nx, y + halfHeight, z + uz + nz,
                    x - ux + nx, y + halfHeight, z - uz + nz,
                    255, 218, 164, alpha);
            drawSegmentTrianglePair(matrix, consumer,
                    x - ux, y - halfHeight, z - uz,
                    x + ux + nx, y + halfHeight, z + uz + nz,
                    0.018F, 238, 154, 98, Math.max(44, alpha - 16));
            if (i % 3 == 0) {
                drawSparkTriangle(matrix, consumer, x + nx, y + halfHeight + 0.08F, z + nz,
                        0.034F, 184, 98, 255, Math.max(48, alpha - 12));
            }
        }
    }

    private static void drawParticleBloom(VertexConsumer consumer, Matrix4f matrix, float time) {
        for (int i = 0; i < 90; i++) {
            float angle = TWO_PI * i / 90.0F + time * 0.007F;
            float radius = 2.34F + (i % 11) * 0.34F;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float y = 2.10F + (i % 17) * 0.22F + (float) Math.sin(time * 0.025F + i) * 0.08F;
            int alpha = 46 + (i % 4) * 14;
            if (i % 5 == 0) {
                drawSparkTriangle(matrix, consumer, x, y, z, 0.048F,
                        255, 174, 255, alpha + 42);
            } else {
                drawSparkTriangle(matrix, consumer, x, y, z, 0.032F,
                        156, 78, 255, alpha);
            }
        }
    }

    private static void drawHorizontalShardBand(VertexConsumer consumer, Matrix4f matrix, float y,
                                                float radius, int count, float rotation,
                                                float tangentHalf, float radialHalf, float yJitter,
                                                int red, int green, int blue, int alpha) {
        for (int i = 0; i < count; i++) {
            if ((i + count) % 5 == 1) {
                continue;
            }
            float angle = TWO_PI * i / count + rotation;
            float localRadius = radius + ((i % 7) - 3) * 0.045F;
            float localY = y + ((i % 5) - 2) * yJitter * 0.12F;
            float localTangent = tangentHalf * (0.72F + (i % 4) * 0.12F);
            float localRadial = radialHalf * (0.70F + (i % 3) * 0.18F);
            drawHorizontalPlate(matrix, consumer, angle, localRadius, localY,
                    localTangent, localRadial, red, green, blue, alpha - (i % 3) * 18);
        }
    }

    private static void drawRuneShardBand(VertexConsumer consumer, Matrix4f matrix, float y,
                                          float radius, int count, float rotation,
                                          int red, int green, int blue, int alpha) {
        for (int i = 0; i < count; i++) {
            if (i % 3 == 1) {
                continue;
            }
            float angle = TWO_PI * i / count + rotation;
            float half = 0.040F + (i % 4) * 0.008F;
            float r0 = radius - 0.18F;
            float r1 = radius + 0.18F;
            float x0 = (float) Math.cos(angle - half) * r0;
            float z0 = (float) Math.sin(angle - half) * r0;
            float x1 = (float) Math.cos(angle + half) * r1;
            float z1 = (float) Math.sin(angle + half) * r1;
            drawSegmentTrianglePair(matrix, consumer, x0, y, z0, x1, y + (i % 2) * 0.035F, z1,
                    0.036F, red, green, blue, alpha - (i % 4) * 8);
        }
    }

    private static void drawVerticalShardCurtain(VertexConsumer consumer, Matrix4f matrix, float radius,
                                                 float centerY, int count, float rotation,
                                                 float tangentHalf, float heightHalf,
                                                 int red, int green, int blue, int alpha) {
        for (int i = 0; i < count; i++) {
            if (i % 6 == 2) {
                continue;
            }
            float angle = TWO_PI * i / count + rotation;
            float localRadius = radius + ((i % 5) - 2) * 0.06F;
            float x = (float) Math.cos(angle) * localRadius;
            float z = (float) Math.sin(angle) * localRadius;
            float y = centerY + ((i % 7) - 3) * 0.08F;
            drawVerticalTangentPlate(matrix, consumer, angle, x, y, z,
                    tangentHalf * (0.74F + (i % 4) * 0.10F),
                    heightHalf * (0.70F + (i % 3) * 0.14F),
                    red, green, blue, alpha - (i % 3) * 16);
        }
    }

    private static void drawVerticalRuneShards(VertexConsumer consumer, Matrix4f matrix, float radius,
                                               float centerY, int count, float rotation,
                                               int red, int green, int blue, int alpha) {
        for (int i = 0; i < count; i++) {
            float angle = TWO_PI * i / count + rotation;
            float x = (float) Math.cos(angle) * radius;
            float z = (float) Math.sin(angle) * radius;
            float y = centerY + (float) Math.sin(angle * 3.0F) * 0.94F;
            drawVerticalTangentPlate(matrix, consumer, angle, x, y, z,
                    0.060F, 0.16F, red, green, blue, alpha - (i % 4) * 10);
        }
    }

    private static void drawHorizontalPlate(Matrix4f matrix, VertexConsumer consumer, float angle,
                                            float radius, float y, float tangentHalf, float radialHalf,
                                            int red, int green, int blue, int alpha) {
        float cx = (float) Math.cos(angle) * radius;
        float cz = (float) Math.sin(angle) * radius;
        float tx = (float) -Math.sin(angle);
        float tz = (float) Math.cos(angle);
        float rx = (float) Math.cos(angle);
        float rz = (float) Math.sin(angle);
        drawPageQuad(matrix, consumer,
                cx - tx * tangentHalf - rx * radialHalf, y, cz - tz * tangentHalf - rz * radialHalf,
                cx + tx * tangentHalf - rx * radialHalf, y, cz + tz * tangentHalf - rz * radialHalf,
                cx + tx * tangentHalf + rx * radialHalf, y, cz + tz * tangentHalf + rz * radialHalf,
                cx - tx * tangentHalf + rx * radialHalf, y, cz - tz * tangentHalf + rz * radialHalf,
                red, green, blue, Math.max(0, alpha));
    }

    private static void drawVerticalTangentPlate(Matrix4f matrix, VertexConsumer consumer, float angle,
                                                 float cx, float cy, float cz,
                                                 float tangentHalf, float heightHalf,
                                                 int red, int green, int blue, int alpha) {
        float tx = (float) -Math.sin(angle);
        float tz = (float) Math.cos(angle);
        drawPageQuad(matrix, consumer,
                cx - tx * tangentHalf, cy - heightHalf, cz - tz * tangentHalf,
                cx + tx * tangentHalf, cy - heightHalf, cz + tz * tangentHalf,
                cx + tx * tangentHalf, cy + heightHalf, cz + tz * tangentHalf,
                cx - tx * tangentHalf, cy + heightHalf, cz - tz * tangentHalf,
                red, green, blue, Math.max(0, alpha));
    }

    private static void drawHorizontalRing(VertexConsumer consumer, Matrix4f matrix, float y,
                                           float innerRadius, float outerRadius, int segments,
                                           int red, int green, int blue, int alpha) {
        for (int i = 0; i < segments; i++) {
            float a0 = TWO_PI * i / segments;
            float a1 = TWO_PI * (i + 1) / segments;
            float ix0 = (float) Math.cos(a0) * innerRadius;
            float iz0 = (float) Math.sin(a0) * innerRadius;
            float ox0 = (float) Math.cos(a0) * outerRadius;
            float oz0 = (float) Math.sin(a0) * outerRadius;
            float ix1 = (float) Math.cos(a1) * innerRadius;
            float iz1 = (float) Math.sin(a1) * innerRadius;
            float ox1 = (float) Math.cos(a1) * outerRadius;
            float oz1 = (float) Math.sin(a1) * outerRadius;
            int outerAlpha = Math.max(0, alpha / 3);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, red, green, blue, alpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox0, y, oz0, red, green, blue, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, red, green, blue, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, red, green, blue, alpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, red, green, blue, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix1, y, iz1, red, green, blue, alpha);
        }
    }

    static void drawVerticalRing(VertexConsumer consumer, Matrix4f matrix,
                                 float cx, float cy, float cz, float yawDegrees,
                                 float innerX, float innerY, float outerX, float outerY,
                                 int segments, int red, int green, int blue, int alpha) {
        float yaw = (float) Math.toRadians(yawDegrees);
        float ax = (float) Math.cos(yaw);
        float az = (float) Math.sin(yaw);
        for (int i = 0; i < segments; i++) {
            float a0 = TWO_PI * i / segments;
            float a1 = TWO_PI * (i + 1) / segments;
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a0, innerX, innerY, red, green, blue, alpha);
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a0, outerX, outerY, red, green, blue, alpha / 4);
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a1, outerX, outerY, red, green, blue, alpha / 4);
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a0, innerX, innerY, red, green, blue, alpha);
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a1, outerX, outerY, red, green, blue, alpha / 4);
            verticalRingVertex(matrix, consumer, cx, cy, cz, ax, az, a1, innerX, innerY, red, green, blue, alpha);
        }
    }

    private static void verticalRingVertex(Matrix4f matrix, VertexConsumer consumer,
                                           float cx, float cy, float cz, float ax, float az,
                                           float angle, float rx, float ry,
                                           int red, int green, int blue, int alpha) {
        float x = cx + (float) Math.cos(angle) * rx * ax;
        float y = cy + (float) Math.sin(angle) * ry;
        float z = cz + (float) Math.cos(angle) * rx * az;
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x, y, z, red, green, blue, alpha);
    }

    static void drawVerticalArcRunes(VertexConsumer consumer, Matrix4f matrix,
                                     float cx, float cy, float cz, float yawDegrees,
                                     float radius, float rotation, int count,
                                     int red, int green, int blue, int alpha) {
        float yaw = (float) Math.toRadians(yawDegrees);
        float ax = (float) Math.cos(yaw);
        float az = (float) Math.sin(yaw);
        for (int i = 0; i < count; i++) {
            float angle = TWO_PI * i / count + rotation;
            float x = cx + (float) Math.cos(angle) * radius * ax;
            float y = cy + (float) Math.sin(angle) * radius * 0.86F;
            float z = cz + (float) Math.cos(angle) * radius * az;
            drawSparkTriangle(matrix, consumer, x, y, z, 0.045F, red, green, blue, alpha);
        }
    }

    private static void drawSegmentedRuneRail(VertexConsumer consumer, Matrix4f matrix, float y,
                                              float radius, int count, float rotation,
                                              int red, int green, int blue, int alpha) {
        for (int i = 0; i < count; i++) {
            float angle = TWO_PI * i / count + rotation;
            float half = 0.018F;
            float x0 = (float) Math.cos(angle - half) * radius;
            float z0 = (float) Math.sin(angle - half) * radius;
            float x1 = (float) Math.cos(angle + half) * radius;
            float z1 = (float) Math.sin(angle + half) * radius;
            drawSegmentTrianglePair(matrix, consumer, x0, y, z0, x1, y, z1,
                    0.032F, red, green, blue, alpha);
        }
    }

    private static void drawPageQuad(Matrix4f matrix, VertexConsumer consumer,
                                     float ax, float ay, float az,
                                     float bx, float by, float bz,
                                     float cx, float cy, float cz,
                                     float dx, float dy, float dz,
                                     int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx, by, bz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, dx, dy, dz, red, green, blue, alpha);
    }

    private static void drawSegmentTrianglePair(Matrix4f matrix, VertexConsumer consumer,
                                                float ax, float ay, float az,
                                                float bx, float by, float bz,
                                                float width, int red, int green, int blue, int alpha) {
        float dx = bx - ax;
        float dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 0.001F) {
            return;
        }
        float ox = -dz / len * width;
        float oz = dx / len * width;
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax + ox, ay, az + oz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax - ox, ay, az - oz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx - ox, by, bz - oz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax + ox, ay, az + oz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx - ox, by, bz - oz, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx + ox, by, bz + oz, red, green, blue, alpha);
    }

    private static void drawSparkTriangle(Matrix4f matrix, VertexConsumer consumer,
                                          float x, float y, float z, float radius,
                                          int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x, y + radius, z, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x - radius, y - radius * 0.65F, z, red, green, blue,
                Math.max(0, alpha / 2));
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x + radius, y - radius * 0.65F, z, red, green, blue,
                Math.max(0, alpha / 2));
    }

    private static void drawFacetedCreationStar(VertexConsumer consumer, Matrix4f matrix,
                                                 float cx, float cy, float cz,
                                                 float radius, float focus) {
        float inner = radius * 0.34F;
        float topY = cy + radius * 0.92F;
        float bottomY = cy - radius * 0.92F;
        int baseAlpha = (int) (164 + focus * 30);
        for (int i = 0; i < 8; i++) {
            float angle0 = TWO_PI * i / 8.0F;
            float angle1 = TWO_PI * (i + 1) / 8.0F;
            float middle = (angle0 + angle1) * 0.5F;
            float tipRadius = radius * (i % 2 == 0 ? 1.12F : 0.90F);
            float tipY = cy + (i % 2 == 0 ? 0.07F : -0.05F);
            float innerX0 = cx + (float) Math.cos(angle0) * inner;
            float innerZ0 = cz + (float) Math.sin(angle0) * inner;
            float innerX1 = cx + (float) Math.cos(angle1) * inner;
            float innerZ1 = cz + (float) Math.sin(angle1) * inner;
            float tipX = cx + (float) Math.cos(middle) * tipRadius;
            float tipZ = cz + (float) Math.sin(middle) * tipRadius;
            int red = i % 2 == 0 ? 214 : 118;
            int green = i % 2 == 0 ? 74 : 142;
            int blue = 255;

            drawFacet(matrix, consumer,
                    cx, topY, cz,
                    innerX0, cy, innerZ0,
                    tipX, tipY, tipZ,
                    red, green, blue, baseAlpha);
            drawFacet(matrix, consumer,
                    cx, topY, cz,
                    tipX, tipY, tipZ,
                    innerX1, cy, innerZ1,
                    red, Math.min(255, green + 28), blue, baseAlpha - 18);
            drawFacet(matrix, consumer,
                    cx, bottomY, cz,
                    tipX, tipY, tipZ,
                    innerX0, cy, innerZ0,
                    Math.max(64, red - 36), green, blue, baseAlpha - 26);
            drawFacet(matrix, consumer,
                    cx, bottomY, cz,
                    innerX1, cy, innerZ1,
                    tipX, tipY, tipZ,
                    Math.max(64, red - 52), Math.min(255, green + 18), blue, baseAlpha - 34);
        }
        drawSparkTriangle(matrix, consumer, cx, cy, cz - 0.12F, radius * 0.20F,
                232, 176, 255, (int) (92 + focus * 22));
    }

    private static void drawCameraFacingCreationStar(VertexConsumer consumer, Matrix4f matrix,
                                                     float radius, float focus) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f look = new Vector3f(camera.getLookVector());
        float depthBias = Math.abs(look.y) > 0.72F ? 0.36F : 5.60F;
        float cx = -look.x * depthBias;
        float cy = 3.79F - look.y * depthBias;
        float cz = -look.z * depthBias;
        int centerAlpha = (int) (138 + focus * 24);
        for (int i = 0; i < 16; i++) {
            float angle0 = TWO_PI * i / 16.0F - (float) Math.PI * 0.5F;
            float angle1 = TWO_PI * (i + 1) / 16.0F - (float) Math.PI * 0.5F;
            float radius0 = i % 2 == 0 ? radius : radius * 0.34F;
            float radius1 = (i + 1) % 2 == 0 ? radius : radius * 0.34F;
            float ax = cx + left.x * (float) Math.cos(angle0) * radius0
                    + up.x * (float) Math.sin(angle0) * radius0;
            float ay = cy + left.y * (float) Math.cos(angle0) * radius0
                    + up.y * (float) Math.sin(angle0) * radius0;
            float az = cz + left.z * (float) Math.cos(angle0) * radius0
                    + up.z * (float) Math.sin(angle0) * radius0;
            float bx = cx + left.x * (float) Math.cos(angle1) * radius1
                    + up.x * (float) Math.sin(angle1) * radius1;
            float by = cy + left.y * (float) Math.cos(angle1) * radius1
                    + up.y * (float) Math.sin(angle1) * radius1;
            float bz = cz + left.z * (float) Math.cos(angle1) * radius1
                    + up.z * (float) Math.sin(angle1) * radius1;
            int red = i % 4 < 2 ? 220 : 142;
            int green = i % 4 < 2 ? 50 : 96;
            drawFacet(matrix, consumer,
                    cx, cy, cz,
                    ax, ay, az,
                    bx, by, bz,
                    red, green, 255, centerAlpha - (i % 3) * 12);
        }
    }

    private static void drawFacet(Matrix4f matrix, VertexConsumer consumer,
                                  float ax, float ay, float az,
                                  float bx, float by, float bz,
                                  float cx, float cy, float cz,
                                  int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ax, ay, az, red, green, blue, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, bx, by, bz,
                red, green, blue, Math.max(0, alpha - 18));
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz,
                red, green, blue, Math.max(0, alpha - 36));
    }

    private static void drawStarPlane(VertexConsumer consumer, Matrix4f matrix,
                                      float cx, float cy, float cz, float radius,
                                      int red, int green, int blue, int alpha) {
        int points = 8;
        for (int i = 0; i < points; i++) {
            float a0 = TWO_PI * i / points;
            float a1 = TWO_PI * (i + 1) / points;
            float mid = (a0 + a1) * 0.5F;
            float inner = radius * 0.22F;
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx + (float) Math.cos(a0) * inner, cy + (float) Math.sin(a0) * inner, cz,
                    red, green, blue, Math.max(0, alpha / 2));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx + (float) Math.cos(mid) * radius, cy + (float) Math.sin(mid) * radius, cz,
                    red, green, blue, Math.max(0, alpha / 3));
        }
    }

    private static void drawStarPlaneYZ(VertexConsumer consumer, Matrix4f matrix,
                                        float cx, float cy, float cz, float radius,
                                        int red, int green, int blue, int alpha) {
        int points = 8;
        for (int i = 0; i < points; i++) {
            float a0 = TWO_PI * i / points;
            float a1 = TWO_PI * (i + 1) / points;
            float mid = (a0 + a1) * 0.5F;
            float inner = radius * 0.22F;
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx, cy + (float) Math.cos(a0) * inner, cz + (float) Math.sin(a0) * inner,
                    red, green, blue, Math.max(0, alpha / 2));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx, cy + (float) Math.cos(mid) * radius, cz + (float) Math.sin(mid) * radius,
                    red, green, blue, Math.max(0, alpha / 3));
        }
    }

    private static void drawStarPlaneXZ(VertexConsumer consumer, Matrix4f matrix,
                                        float cx, float cy, float cz, float radius,
                                        int red, int green, int blue, int alpha) {
        int points = 8;
        for (int i = 0; i < points; i++) {
            float a0 = TWO_PI * i / points;
            float a1 = TWO_PI * (i + 1) / points;
            float mid = (a0 + a1) * 0.5F;
            float inner = radius * 0.22F;
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, cx, cy, cz, red, green, blue, alpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx + (float) Math.cos(a0) * inner, cy, cz + (float) Math.sin(a0) * inner,
                    red, green, blue, Math.max(0, alpha / 2));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    cx + (float) Math.cos(mid) * radius, cy, cz + (float) Math.sin(mid) * radius,
                    red, green, blue, Math.max(0, alpha / 3));
        }
    }

    private static float pulse(float time, float speed, float phase) {
        return 0.5F + 0.5F * (float) Math.sin(time * speed + phase);
    }
}
