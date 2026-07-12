package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class RiftMagicVortexRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float CENTER_Y = 4.18F;

    private RiftMagicVortexRenderer() {
    }

    /**
     * @param localCameraPos 相机位置,已转换到与本渲染器端点相同的 BER 局部空间
     *                       (camera-facing 光束的朝向计算要求两者同空间)。
     */
    static void render(PoseStack poseStack, MultiBufferSource buffer, float time, float extraction,
                       float vesselFill, RiftRitualPhase phase, boolean danger, Vec3 localCameraPos) {
        float fill = clamp01(vesselFill);
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.16F + extraction * 0.12F));
        float phaseScale = switch (phase) {
            case INACTIVE -> 0.52F;
            case PRIMING -> 0.74F;
            case RETURNING -> 0.82F;
            case STRAINED, CRITICAL -> 1.14F;
            default -> Math.max(0.84F, 0.78F + fill * 0.28F);
        };
        boolean unstable = danger || phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED;
        float coreRadius = (unstable ? 0.86F : 0.68F) * phaseScale + pulse * (unstable ? 0.08F : 0.045F);
        float diskRadius = (unstable ? 3.34F : 2.42F) * phaseScale;
        float rotation = time * (0.070F + extraction * 0.030F);
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f matrix = poseStack.last().pose();

        VertexConsumer dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_DARK);
        drawForegroundVoidCore(dark, matrix, camera, coreRadius, unstable);

        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        if (unstable) {
            drawAbsorptionBursts(poseStack, glow, time, diskRadius, coreRadius, true);
        }
        drawVortexStreams(glow, matrix, 0.0F, CENTER_Y, 0.0F,
                diskRadius * 1.02F, coreRadius * 1.34F, unstable ? 8 : 5, rotation,
                unstable ? 146 : 48, unstable ? 24 : 62, unstable ? 226 : 188, unstable ? 34 : 5);
        drawAccretionDiskBands(poseStack, glow, time, diskRadius, coreRadius, unstable, rotation);
        drawGravitationalLightTraces(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        drawPhotonCaustics(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        drawTwistedLensingShell(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        drawCoreShearSpiralStreams(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable, false);
        drawTidalShearVeils(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        if (unstable) {
            drawFrameDraggingRibbons(glow, matrix, localCameraPos, time, diskRadius, coreRadius, true);
            drawOuterEnergyStreams(glow, matrix, camera, localCameraPos, time, diskRadius, true);
        }
        drawGroundSiphonStreams(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        drawVerticalSiphonColumns(glow, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        if (unstable) {
            drawLayeredSiphonWaves(glow, matrix, camera, localCameraPos, time, diskRadius, coreRadius, true);
        }

        renderSegmentedRing(poseStack, glow, CENTER_Y + 0.04F, diskRadius * 0.72F, diskRadius * 0.98F,
                unstable ? 14 : 12, unstable ? 0.26F : 0.16F, 5,
                unstable ? 150 : 42, unstable ? 36 : 58, unstable ? 236 : 188, unstable ? 32 : 8,
                18.0F, rotation * 70.0F);
        renderSegmentedRing(poseStack, glow, CENTER_Y - 0.08F, coreRadius * 1.72F, coreRadius * 2.10F,
                10, 0.26F, 5,
                54, 82, 204, unstable ? 34 : 8, -34.0F, -rotation * 92.0F);
        renderSegmentedRing(poseStack, glow, CENTER_Y + 0.16F, diskRadius * 0.98F, diskRadius * 1.08F,
                14, 0.12F, 4,
                30, 50, 162, unstable ? 24 : 6, 74.0F, rotation * 42.0F);

        drawEventHorizonBands(glow, matrix, coreRadius, unstable);
        drawLensedPhotonCrescents(glow, matrix, camera, time, coreRadius, unstable);
        drawBillboardTorsionRibbons(glow, matrix, camera, time, coreRadius, unstable, false);
        drawDepthLensedTorsionArms(glow, matrix, localCameraPos, time, coreRadius, unstable);
        drawInfallingFilaments(glow, matrix, time, diskRadius, coreRadius, unstable);
        dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_DARK);
        drawForegroundVoidCore(dark, matrix, camera, coreRadius * 0.94F, unstable);
        drawForegroundEquatorShadow(dark, matrix, camera, coreRadius, unstable);
        drawOccultationShards(dark, matrix, camera, time, coreRadius, unstable);

        drawRefractionShadowVeils(dark, matrix, localCameraPos, time, diskRadius, coreRadius, unstable);
        renderSegmentedRing(poseStack, dark, CENTER_Y + 0.02F, coreRadius * 1.42F, diskRadius * 0.58F, 8,
                0.50F, 7, 1, 0, unstable ? 5 : 8, unstable ? 218 : 198, 18.0F, rotation * 70.0F);
        drawBillboardCore(dark, matrix, camera, 0.0F, CENTER_Y, 0.0F,
                coreRadius * 1.54F, coreRadius * 2.74F,
                1, 0, unstable ? 5 : 8, 255,
                8, 1, unstable ? 20 : 28, 248);
        drawSphere(dark, matrix, 0.0F, CENTER_Y, 0.0F, coreRadius * 1.48F, 12, 22,
                1, 0, unstable ? 5 : 8, 255);
        drawSphere(dark, matrix, 0.0F, CENTER_Y, 0.0F, coreRadius * 1.76F, 8, 18,
                14, 2, unstable ? 26 : 34, 220);
        drawForegroundEquatorShadow(dark, matrix, camera, coreRadius * 0.92F, unstable);
        VertexConsumer lensGlow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_LENS_GLOW);
        drawVisibleLensingAperture(lensGlow, matrix, camera, time + 7.0F, coreRadius * 0.98F, unstable);
        drawFocusedPhotonCrescents(lensGlow, matrix, camera, time, coreRadius, unstable);
        dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_DARK);
        drawForegroundVoidCore(dark, matrix, camera, coreRadius * 0.56F, unstable);
    }

    /**
     * @param localCameraPos 相机位置,已转换到与本渲染器端点相同的 BER 局部空间
     *                       (camera-facing 光束的朝向计算要求两者同空间)。
     */
    static void renderFocusedPreview(PoseStack poseStack, MultiBufferSource buffer, float time,
                                     Vec3 localCameraPos) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.14F);
        float coreRadius = 0.58F + pulse * 0.030F;
        float diskRadius = 2.00F + pulse * 0.08F;
        float rotation = time * 0.050F;

        poseStack.pushPose();
        poseStack.translate(0.0F, -0.16F, 0.0F);
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        boolean topDown = isTopDown(camera);
        Matrix4f matrix = poseStack.last().pose();

        VertexConsumer dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_DARK);
        drawBillboardCore(dark, matrix, camera, 0.0F, CENTER_Y, 0.0F,
                coreRadius * 0.94F, coreRadius * 1.64F,
                0, 0, 5, 255,
                5, 0, 18, 236);

        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        if (!topDown) {
            renderSegmentedRing(poseStack, glow, CENTER_Y + 0.03F,
                    coreRadius * 1.62F, diskRadius * 0.72F, 12,
                    0.22F, 5, 64, 104, 255, 10,
                    10.0F, rotation * 92.0F);
            renderSegmentedRing(poseStack, glow, CENTER_Y - 0.08F,
                    coreRadius * 1.78F, diskRadius * 0.54F, 10,
                    0.18F, 5, 42, 74, 218, 8,
                    -16.0F, -rotation * 78.0F);
            renderRing(poseStack, glow, CENTER_Y + 0.005F,
                    coreRadius * 1.42F, coreRadius * 1.52F, 48,
                    92, 126, 255, 10, 2.0F, rotation * 46.0F);
        }
        if (topDown) {
            drawFocusedTopDownEventDisk(poseStack, glow, time, coreRadius);
        } else {
            drawFocusedFrameDragThreads(glow, matrix, localCameraPos, time, coreRadius);
            drawCoreShearSpiralStreams(glow, matrix, localCameraPos, time, diskRadius, coreRadius, false, true);
            drawDepthLensedTorsionArms(glow, matrix, localCameraPos, time, coreRadius * 1.04F, false);
            drawFocusedPhotonCrescents(glow, matrix, camera, time, coreRadius * 0.88F, false);
            drawInfallingFilaments(glow, matrix, time, diskRadius * 0.66F, coreRadius * 0.88F, false);
            drawEventHorizonBands(glow, matrix, coreRadius * 0.92F, false);
        }

        dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_DARK);
        if (!topDown) {
            drawForegroundEquatorShadow(dark, matrix, camera, coreRadius * 0.62F, false);
            drawOccultationShards(dark, matrix, camera, time, coreRadius * 0.82F, false);
        }
        drawBillboardCore(dark, matrix, camera, 0.0F, CENTER_Y, 0.0F,
                coreRadius * 0.76F, coreRadius * 1.18F,
                0, 0, 5, 255,
                7, 0, 18, 242);
        if (!topDown) {
            drawFocusedApertureBite(dark, matrix, camera, time, coreRadius);
            VertexConsumer lensGlow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_LENS_GLOW);
            drawFocusedForegroundPhotonRim(lensGlow, matrix, camera, time, coreRadius);
        } else {
            renderRing(poseStack, dark, CENTER_Y + 0.010F,
                    coreRadius * 0.92F, coreRadius * 1.20F, 56,
                    0, 0, 8, 218, 0.0F, -rotation * 18.0F);
        }
        poseStack.popPose();
    }

    private static void drawBillboardTorsionRibbons(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                    float time, float coreRadius, boolean unstable, boolean focused) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * (unstable ? 0.048F : focused ? 0.040F : 0.032F);
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.11F);
        float lowerAlpha = unstable ? 72.0F : focused ? 20.0F : 32.0F;
        float upperAlpha = unstable ? 50.0F : focused ? 14.0F : 22.0F;

        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.18F, 0.0F,
                coreRadius * 1.48F, coreRadius * 0.32F,
                coreRadius * (focused ? 4.18F : 3.72F), coreRadius * (focused ? 1.02F : 0.82F),
                (float) Math.toRadians(204.0F) + drift,
                (float) Math.toRadians(354.0F) + drift, focused ? 34 : 28,
                unstable ? 176 : 108, unstable ? 42 : 50, 255,
                Math.max(0, Math.min(255, (int) (lowerAlpha + pulse * 8.0F))));
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.22F, 0.0F,
                coreRadius * 1.34F, coreRadius * 0.18F,
                coreRadius * (focused ? 3.38F : 2.86F), coreRadius * (focused ? 0.62F : 0.50F),
                (float) Math.toRadians(18.0F) - drift * 0.78F,
                (float) Math.toRadians(166.0F) - drift * 0.78F, focused ? 30 : 24,
                unstable ? 96 : 46, unstable ? 68 : 82, 255,
                Math.max(0, Math.min(255, (int) (upperAlpha + pulse * 6.0F))));
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.02F, 0.0F,
                coreRadius * 1.04F, coreRadius * 0.10F,
                coreRadius * (focused ? 2.18F : 1.82F), coreRadius * (focused ? 0.34F : 0.26F),
                (float) Math.toRadians(238.0F) + drift * 1.55F,
                (float) Math.toRadians(312.0F) + drift * 1.55F, 12,
                unstable ? 206 : 148, unstable ? 68 : 70, 255,
                focused ? 18 : unstable ? 62 : 30);
    }

    private static void drawDepthLensedTorsionArms(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                   float time, float coreRadius, boolean unstable) {
        int arms = unstable ? 8 : 6;
        int segments = unstable ? 18 : 16;
        float spin = time * (unstable ? 0.042F : 0.034F);
        for (int arm = 0; arm < arms; arm++) {
            float handedness = arm % 2 == 0 ? 1.0F : -1.0F;
            float base = TWO_PI * arm / arms + spin * handedness;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float fade = (float) Math.sin(t * Math.PI);
                float radius = coreRadius * (1.04F + t * (unstable ? 3.62F : 3.28F));
                float angle = base + handedness * (t * 2.18F + fade * 0.56F)
                        + (float) Math.sin(time * 0.027F + arm) * 0.16F;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = CENTER_Y + handedness * (t - 0.5F) * coreRadius * (unstable ? 2.18F : 1.84F)
                        + (float) Math.sin(time * 0.034F + arm + t * TWO_PI) * coreRadius * 0.20F;
                if (segment > 0) {
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 122 : 46)
                            * (0.24F + fade * 0.76F))));
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            coreRadius * (unstable ? 0.148F : 0.082F) * (0.78F + fade * 0.34F),
                            unstable ? 232 : 118, unstable ? 86 : 138, 255, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
    }

    private static boolean isTopDown(Camera camera) {
        return Math.abs(camera.getLookVector().y) > 0.72F;
    }

    private static void drawCoreShearSpiralStreams(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                   float time, float diskRadius, float coreRadius,
                                                   boolean unstable, boolean focused) {
        int streams = unstable ? 10 : focused ? 7 : 7;
        int segments = focused ? 16 : unstable ? 20 : 16;
        float spin = time * (unstable ? 0.060F : focused ? 0.052F : 0.040F);
        float outerRadius = focused ? coreRadius * 2.55F : Math.min(diskRadius * 0.70F, coreRadius * 3.22F);
        float innerRadius = coreRadius * (focused ? 1.10F : 1.22F);
        for (int stream = 0; stream < streams; stream++) {
            float handedness = stream % 2 == 0 ? 1.0F : -1.0F;
            float base = TWO_PI * stream / streams + spin * handedness;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float fade = (float) Math.sin(t * Math.PI);
                float radius = outerRadius + (innerRadius - outerRadius) * t
                        + coreRadius * 0.18F * fade * (stream % 3 - 1);
                float twist = handedness * (t * (focused ? 3.18F : 2.64F) + fade * 0.54F);
                float angle = base + twist + (float) Math.sin(time * 0.033F + stream) * 0.12F;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = CENTER_Y + (t - 0.5F) * handedness * coreRadius * (focused ? 1.54F : 1.72F)
                        + (float) Math.sin(time * 0.064F + stream + t * TWO_PI) * coreRadius * 0.22F;
                if (segment > 0) {
                    float headPulse = 0.55F + 0.45F * (float) Math.sin((1.0F - t) * Math.PI);
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 74 : focused ? 24 : 26)
                            * (0.10F + fade * 0.72F) * headPulse)));
                    boolean cyan = stream % 3 != 1;
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            coreRadius * (focused ? 0.038F : unstable ? 0.066F : 0.044F)
                                    * (0.58F + fade * 0.62F),
                            cyan ? 72 : 178, cyan ? 162 : 92, 255, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
    }

    private static void drawFocusedForegroundPhotonRim(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                       float time, float coreRadius) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * 0.018F;
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.10F, 0.0F,
                coreRadius * 1.02F, coreRadius * 0.050F,
                coreRadius * 1.72F, coreRadius * 0.24F,
                (float) Math.toRadians(214.0F) + drift,
                (float) Math.toRadians(326.0F) + drift, 18,
                194, 142, 255, 34);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.12F, 0.0F,
                coreRadius * 0.92F, coreRadius * 0.036F,
                coreRadius * 1.46F, coreRadius * 0.13F,
                (float) Math.toRadians(36.0F) - drift * 0.70F,
                (float) Math.toRadians(144.0F) - drift * 0.70F, 16,
                86, 136, 255, 18);
    }

    private static void drawFocusedFrameDragThreads(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                    float time, float coreRadius) {
        int threads = 6;
        for (int thread = 0; thread < threads; thread++) {
            float base = time * 0.020F + TWO_PI * thread / threads;
            float handedness = thread % 2 == 0 ? 1.0F : -1.0F;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            int segments = 9;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float fade = (float) Math.sin(t * Math.PI);
                float twist = handedness * (t * 1.34F + fade * 0.30F);
                float radius = coreRadius * (1.54F + t * 1.72F);
                float angle = base + twist;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = CENTER_Y + (t - 0.5F) * handedness * 0.96F
                        + (float) Math.sin(time * 0.024F + thread + t * Math.PI) * 0.10F;
                if (segment > 0) {
                    int alpha = Math.max(0, Math.min(255, (int) (38.0F * (0.16F + fade * 0.78F))));
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            0.024F * (0.82F + fade * 0.28F),
                            98, 116, 255, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
    }

    private static void drawFocusedTopDownEventDisk(PoseStack poseStack, VertexConsumer consumer,
                                                    float time, float coreRadius) {
        float rotation = time * 2.8F;
        renderRing(poseStack, consumer, CENTER_Y + 0.018F,
                coreRadius * 1.34F, coreRadius * 1.46F, 56,
                160, 118, 255, 42, 0.0F, rotation);
        renderSegmentedRing(poseStack, consumer, CENTER_Y + 0.030F,
                coreRadius * 1.76F, coreRadius * 2.42F, 12,
                0.18F, 5, 88, 126, 255, 24,
                0.0F, -rotation * 0.74F);
        renderSegmentedRing(poseStack, consumer, CENTER_Y - 0.035F,
                coreRadius * 2.10F, coreRadius * 2.98F, 10,
                0.12F, 5, 54, 82, 218, 16,
                0.0F, rotation * 0.52F);
    }

    private static void drawFocusedApertureBite(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                float time, float coreRadius) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * 0.018F;
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.02F, 0.0F,
                coreRadius * 0.96F, coreRadius * 0.12F,
                coreRadius * 2.42F, coreRadius * 0.42F,
                (float) Math.toRadians(8.0F) - drift,
                (float) Math.toRadians(172.0F) - drift, 24,
                0, 0, 8, 186);
    }

    private static void drawForegroundVoidCore(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                               float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        drawBillboardDisk(consumer, matrix, left, up, 0.0F, CENTER_Y, 0.0F,
                coreRadius * (unstable ? 1.58F : 1.50F), 64,
                0, 0, unstable ? 4 : 6, 255);
        drawBillboardDisk(consumer, matrix, left, up, 0.0F, CENTER_Y, 0.0F,
                coreRadius * (unstable ? 1.98F : 1.88F), 64,
                3, 0, unstable ? 12 : 18, 252);
        drawBillboardDisk(consumer, matrix, left, up, 0.0F, CENTER_Y - 0.02F, 0.0F,
                coreRadius * (unstable ? 2.32F : 2.16F), 64,
                8, 0, unstable ? 20 : 28, 228);
    }

    private static void drawForegroundEquatorShadow(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                    float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        drawBillboardEllipse(consumer, matrix, left, up, 0.0F, CENTER_Y - 0.03F, 0.0F,
                coreRadius * (unstable ? 3.28F : 3.08F), coreRadius * (unstable ? 0.72F : 0.66F),
                56, 1, 0, unstable ? 8 : 12, 252);
        drawBillboardEllipse(consumer, matrix, left, up, 0.0F, CENTER_Y + 0.03F, 0.0F,
                coreRadius * (unstable ? 2.66F : 2.48F), coreRadius * (unstable ? 0.50F : 0.44F),
                48, 0, 0, unstable ? 5 : 8, 255);
    }

    private static void drawLensedPhotonCrescents(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                  float time, float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * (unstable ? 0.036F : 0.024F);
        float lowerA = (float) Math.toRadians(196.0F) + drift;
        float lowerB = (float) Math.toRadians(346.0F) + drift;
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.035F, 0.0F,
                coreRadius * 1.66F, coreRadius * 0.28F,
                coreRadius * 2.72F, coreRadius * 0.58F,
                lowerA, lowerB, 24,
                unstable ? 222 : 112, unstable ? 88 : 112, 255, unstable ? 108 : 30);
        float upperA = (float) Math.toRadians(24.0F) - drift * 0.72F;
        float upperB = (float) Math.toRadians(158.0F) - drift * 0.72F;
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.045F, 0.0F,
                coreRadius * 1.50F, coreRadius * 0.20F,
                coreRadius * 2.22F, coreRadius * 0.40F,
                upperA, upperB, 20,
                unstable ? 192 : 88, unstable ? 76 : 96, 255, unstable ? 70 : 20);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.02F, 0.0F,
                coreRadius * 1.18F, coreRadius * 0.14F,
                coreRadius * 1.52F, coreRadius * 0.24F,
                (float) Math.toRadians(244.0F) - drift * 1.35F,
                (float) Math.toRadians(302.0F) - drift * 1.35F, 8,
                unstable ? 242 : 142, unstable ? 108 : 132, 255, unstable ? 84 : 24);
    }

    private static void drawVisibleLensingAperture(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                   float time, float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * (unstable ? 0.044F : 0.030F);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.06F, 0.0F,
                coreRadius * 1.86F, coreRadius * 0.28F,
                coreRadius * 2.78F, coreRadius * 0.56F,
                (float) Math.toRadians(202.0F) + drift,
                (float) Math.toRadians(342.0F) + drift, 22,
                unstable ? 172 : 84, unstable ? 88 : 96, 255, unstable ? 38 : 18);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + coreRadius * 0.05F, 0.0F,
                coreRadius * 1.72F, coreRadius * 0.18F,
                coreRadius * 2.26F, coreRadius * 0.34F,
                (float) Math.toRadians(32.0F) - drift * 0.74F,
                (float) Math.toRadians(148.0F) - drift * 0.74F, 16,
                unstable ? 134 : 66, unstable ? 82 : 86, 255, unstable ? 28 : 12);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.01F, 0.0F,
                coreRadius * 2.32F, coreRadius * 0.36F,
                coreRadius * 3.04F, coreRadius * 0.68F,
                (float) Math.toRadians(214.0F) - drift * 0.42F,
                (float) Math.toRadians(324.0F) - drift * 0.42F, 14,
                unstable ? 118 : 54, unstable ? 72 : 78, 255, unstable ? 20 : 8);
    }

    private static void drawFocusedPhotonCrescents(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                                   float time, float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        float drift = time * (unstable ? 0.032F : 0.022F);
        float lowerYOffset = coreRadius * (unstable ? -0.18F : -0.16F);
        float upperYOffset = coreRadius * (unstable ? 0.22F : 0.20F);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + lowerYOffset, 0.0F,
                coreRadius * 1.38F, coreRadius * 0.18F,
                coreRadius * 2.54F, coreRadius * 0.48F,
                (float) Math.toRadians(208.0F) + drift,
                (float) Math.toRadians(334.0F) + drift, 22,
                unstable ? 214 : 104, unstable ? 94 : 132, 255, unstable ? 70 : 28);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y + upperYOffset, 0.0F,
                coreRadius * 1.26F, coreRadius * 0.13F,
                coreRadius * 2.10F, coreRadius * 0.32F,
                (float) Math.toRadians(28.0F) - drift * 0.82F,
                (float) Math.toRadians(154.0F) - drift * 0.82F, 18,
                unstable ? 164 : 78, unstable ? 74 : 108, 255, unstable ? 48 : 18);
        drawBillboardRingArc(consumer, matrix, left, up, 0.0F, CENTER_Y - coreRadius * 0.02F, 0.0F,
                coreRadius * 0.96F, coreRadius * 0.10F,
                coreRadius * 1.34F, coreRadius * 0.20F,
                (float) Math.toRadians(238.0F) + drift * 1.34F,
                (float) Math.toRadians(306.0F) + drift * 1.34F, 8,
                unstable ? 246 : 138, unstable ? 118 : 154, 255, unstable ? 76 : 30);
        drawHorizonSparkRunes(consumer, matrix, left, up, time, coreRadius, unstable);
    }

    private static void drawHorizonSparkRunes(VertexConsumer consumer, Matrix4f matrix,
                                              Vector3f left, Vector3f up, float time,
                                              float coreRadius, boolean unstable) {
        int count = unstable ? 10 : 8;
        float drift = time * (unstable ? 0.040F : 0.028F);
        for (int i = 0; i < count; i++) {
            float t = (float) i / count;
            float angle = (float) Math.toRadians(218.0F + t * 112.0F) + drift;
            float pulse = 0.35F + 0.65F * Math.max(0.0F, (float) Math.sin(time * 0.085F + i * 0.71F));
            float radiusLeft = coreRadius * (1.72F + pulse * 0.16F);
            float radiusUp = coreRadius * (0.28F + pulse * 0.08F);
            float x = left.x * (float) Math.cos(angle) * radiusLeft + up.x * (float) Math.sin(angle) * radiusUp;
            float y = CENTER_Y - coreRadius * 0.15F
                    + left.y * (float) Math.cos(angle) * radiusLeft + up.y * (float) Math.sin(angle) * radiusUp;
            float z = left.z * (float) Math.cos(angle) * radiusLeft + up.z * (float) Math.sin(angle) * radiusUp;
            drawBillboardEllipse(consumer, matrix, left, up, x, y, z,
                    coreRadius * 0.030F, coreRadius * 0.090F, 8,
                    unstable ? 232 : 150, unstable ? 112 : 154, 255,
                    Math.max(0, Math.min(255, (int) ((unstable ? 74 : 46) * pulse))));
        }
    }

    private static void drawOccultationShards(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                              float time, float coreRadius, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        RandomSource random = RandomSource.create(991L);
        int count = unstable ? 6 : 4;
        float spin = time * (unstable ? 0.022F : 0.014F);
        for (int i = 0; i < count; i++) {
            float base = TWO_PI * i / count + spin + (random.nextFloat() - 0.5F) * 0.18F;
            float inner = coreRadius * (0.88F + random.nextFloat() * 0.18F);
            float outer = coreRadius * (1.18F + random.nextFloat() * 0.30F);
            float width = 0.012F + random.nextFloat() * 0.018F;
            int alpha = unstable ? 78 + random.nextInt(18) : 36 + random.nextInt(16);
            drawBillboardTaperedTriangle(consumer, matrix, left, up, base, width, inner, outer,
                    0.0F, CENTER_Y, 0.0F, 0, 0, unstable ? 8 : 12, alpha);
        }
    }

    private static void drawBillboardRingArc(VertexConsumer consumer, Matrix4f matrix, Vector3f left, Vector3f up,
                                             float x, float y, float z,
                                             float innerLeft, float innerUp,
                                             float outerLeft, float outerUp,
                                             float startAngle, float endAngle, int segments,
                                             int r, int g, int b, int a) {
        float span = endAngle - startAngle;
        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments;
            float t1 = (float) (i + 1) / segments;
            float a0 = startAngle + span * t0;
            float a1 = startAngle + span * t1;
            float fade0 = (float) Math.sin(t0 * Math.PI);
            float fade1 = (float) Math.sin(t1 * Math.PI);
            int innerA0 = Math.max(0, Math.min(255, (int) (a * (0.22F + fade0 * 0.78F))));
            int innerA1 = Math.max(0, Math.min(255, (int) (a * (0.22F + fade1 * 0.78F))));
            int outerA0 = Math.max(0, innerA0 / 5);
            int outerA1 = Math.max(0, innerA1 / 5);
            float i0x = x + left.x * (float) Math.cos(a0) * innerLeft + up.x * (float) Math.sin(a0) * innerUp;
            float i0y = y + left.y * (float) Math.cos(a0) * innerLeft + up.y * (float) Math.sin(a0) * innerUp;
            float i0z = z + left.z * (float) Math.cos(a0) * innerLeft + up.z * (float) Math.sin(a0) * innerUp;
            float o0x = x + left.x * (float) Math.cos(a0) * outerLeft + up.x * (float) Math.sin(a0) * outerUp;
            float o0y = y + left.y * (float) Math.cos(a0) * outerLeft + up.y * (float) Math.sin(a0) * outerUp;
            float o0z = z + left.z * (float) Math.cos(a0) * outerLeft + up.z * (float) Math.sin(a0) * outerUp;
            float i1x = x + left.x * (float) Math.cos(a1) * innerLeft + up.x * (float) Math.sin(a1) * innerUp;
            float i1y = y + left.y * (float) Math.cos(a1) * innerLeft + up.y * (float) Math.sin(a1) * innerUp;
            float i1z = z + left.z * (float) Math.cos(a1) * innerLeft + up.z * (float) Math.sin(a1) * innerUp;
            float o1x = x + left.x * (float) Math.cos(a1) * outerLeft + up.x * (float) Math.sin(a1) * outerUp;
            float o1y = y + left.y * (float) Math.cos(a1) * outerLeft + up.y * (float) Math.sin(a1) * outerUp;
            float o1z = z + left.z * (float) Math.cos(a1) * outerLeft + up.z * (float) Math.sin(a1) * outerUp;
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, i0x, i0y, i0z, r, g, b, innerA0);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, o0x, o0y, o0z, r, g, b, outerA0);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, o1x, o1y, o1z, r, g, b, outerA1);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, i0x, i0y, i0z, r, g, b, innerA0);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, o1x, o1y, o1z, r, g, b, outerA1);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, i1x, i1y, i1z, r, g, b, innerA1);
        }
    }

    private static void drawBillboardTaperedTriangle(VertexConsumer consumer, Matrix4f matrix,
                                                     Vector3f left, Vector3f up, float angle, float width,
                                                     float innerRadius, float outerRadius,
                                                     float x, float y, float z,
                                                     int r, int g, int b, int alpha) {
        float a0 = angle - width;
        float a1 = angle + width;
        float tip = angle + width * 0.28F;
        float i0x = x + left.x * (float) Math.cos(a0) * innerRadius + up.x * (float) Math.sin(a0) * innerRadius;
        float i0y = y + left.y * (float) Math.cos(a0) * innerRadius + up.y * (float) Math.sin(a0) * innerRadius;
        float i0z = z + left.z * (float) Math.cos(a0) * innerRadius + up.z * (float) Math.sin(a0) * innerRadius;
        float i1x = x + left.x * (float) Math.cos(a1) * innerRadius + up.x * (float) Math.sin(a1) * innerRadius;
        float i1y = y + left.y * (float) Math.cos(a1) * innerRadius + up.y * (float) Math.sin(a1) * innerRadius;
        float i1z = z + left.z * (float) Math.cos(a1) * innerRadius + up.z * (float) Math.sin(a1) * innerRadius;
        float ox = x + left.x * (float) Math.cos(tip) * outerRadius + up.x * (float) Math.sin(tip) * outerRadius;
        float oy = y + left.y * (float) Math.cos(tip) * outerRadius + up.y * (float) Math.sin(tip) * outerRadius;
        float oz = z + left.z * (float) Math.cos(tip) * outerRadius + up.z * (float) Math.sin(tip) * outerRadius;
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, i0x, i0y, i0z, r, g, b, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, i1x, i1y, i1z, r, g, b, alpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox, oy, oz, r, g, b, 0);
    }

    private static void drawBillboardCore(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                          float x, float y, float z,
                                          float innerRadius, float outerRadius,
                                          int innerR, int innerG, int innerB, int innerA,
                                          int outerR, int outerG, int outerB, int outerA) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        drawBillboardDisk(consumer, matrix, left, up, x, y, z, outerRadius, 48, outerR, outerG, outerB, outerA);
        drawBillboardDisk(consumer, matrix, left, up, x, y, z, innerRadius, 48, innerR, innerG, innerB, innerA);
    }

    private static void drawBillboardDisk(VertexConsumer consumer, Matrix4f matrix, Vector3f left, Vector3f up,
                                          float x, float y, float z, float radius, int segments,
                                          int r, int g, int b, int a) {
        drawBillboardEllipse(consumer, matrix, left, up, x, y, z, radius, radius, segments, r, g, b, a);
    }

    private static void drawBillboardEllipse(VertexConsumer consumer, Matrix4f matrix, Vector3f left, Vector3f up,
                                             float x, float y, float z, float radiusLeft, float radiusUp,
                                             int segments, int r, int g, int b, int a) {
        float step = (float) (Math.PI * 2.0 / segments);
        for (int i = 0; i < segments; i++) {
            float angle0 = i * step;
            float angle1 = (i + 1) * step;
            float cos0 = (float) Math.cos(angle0);
            float sin0 = (float) Math.sin(angle0);
            float cos1 = (float) Math.cos(angle1);
            float sin1 = (float) Math.sin(angle1);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, x, y, z, r, g, b, a);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    x + left.x * cos0 * radiusLeft + up.x * sin0 * radiusUp,
                    y + left.y * cos0 * radiusLeft + up.y * sin0 * radiusUp,
                    z + left.z * cos0 * radiusLeft + up.z * sin0 * radiusUp,
                    r, g, b, a);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer,
                    x + left.x * cos1 * radiusLeft + up.x * sin1 * radiusUp,
                    y + left.y * cos1 * radiusLeft + up.y * sin1 * radiusUp,
                    z + left.z * cos1 * radiusLeft + up.z * sin1 * radiusUp,
                    r, g, b, a);
        }
    }

    private static void drawAbsorptionBursts(PoseStack poseStack, VertexConsumer consumer, float time,
                                             float diskRadius, float coreRadius, boolean unstable) {
        RandomSource random = RandomSource.create(431L);
        int count = unstable ? 28 : 14;
        poseStack.pushPose();
        poseStack.translate(0.0F, CENTER_Y, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (unstable ? 5.2F : 3.8F)));
        for (int i = 0; i < count; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.XP.rotationDegrees(random.nextFloat() * 360.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees(random.nextFloat() * 360.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(random.nextFloat() * 360.0F + time * 1.35F));
            float length = coreRadius + diskRadius * (0.48F + random.nextFloat() * 0.76F);
            float width = diskRadius * (0.024F + random.nextFloat() * 0.024F);
            int alpha = unstable
                    ? 54 + random.nextInt(34)
                    : 14 + random.nextInt(16);
            int r = unstable ? 238 : 130 + random.nextInt(46);
            int g = unstable ? 36 + random.nextInt(36) : 32 + random.nextInt(48);
            int b = 220 + random.nextInt(36);
            drawEnergyTriangle(consumer, poseStack.last().pose(), coreRadius * 1.70F, length, width, r, g, b, alpha);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void drawEnergyTriangle(VertexConsumer consumer, Matrix4f matrix, float start, float length,
                                           float width, int r, int g, int b, int a) {
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, start, width * 0.44F, -width * 0.18F, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, start, -width * 0.44F, width * 0.18F, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, length, 0.0F, 0.0F, r, g, b, 0);
    }

    private static void drawGravitationalLightTraces(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                     float time, float diskRadius, float coreRadius,
                                                     boolean unstable) {
        int primary = unstable ? 6 : 4;
        float ringReach = Math.min(6.92F, diskRadius * 1.72F);
        for (int ray = 0; ray < primary; ray++) {
            float anchor = TWO_PI * ray / primary;
            float drift = time * (0.012F + ray % 3 * 0.002F);
            int alpha = unstable ? 34 : 8;
            drawCurvedTrace(consumer, matrix, localCameraPos, anchor + drift, coreRadius * 1.42F, ringReach,
                    6, unstable ? 0.052F : 0.030F, ray % 3 - 1,
                    unstable ? 190 : 84, unstable ? 48 : 66, 236, alpha);
        }
        int secondary = unstable ? 7 : 4;
        for (int ray = 0; ray < secondary; ray++) {
            float anchor = TWO_PI * (ray + 0.5F) / secondary - time * 0.018F;
            float reach = Math.min(7.18F, diskRadius * (1.30F + (ray % 3) * 0.10F));
            drawCurvedTrace(consumer, matrix, localCameraPos, anchor, coreRadius * 1.76F, reach,
                    5, unstable ? 0.050F : 0.028F, ray % 2 == 0 ? 1 : -1,
                    unstable ? 208 : 72, unstable ? 72 : 54, unstable ? 236 : 188,
                    unstable ? 28 : 6);
        }
    }

    private static void drawPhotonCaustics(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                           float time, float diskRadius, float coreRadius,
                                           boolean unstable) {
        int arcs = unstable ? 10 : 7;
        float rotation = time * (unstable ? 0.026F : 0.018F);
        for (int arc = 0; arc < arcs; arc++) {
            float baseAngle = rotation + TWO_PI * arc / arcs + (arc % 2 == 0 ? 0.18F : -0.28F);
            float span = 0.44F + (arc % 3) * 0.12F;
            float radius = Math.min(diskRadius * 1.42F, coreRadius * (2.78F + (arc % 4) * 0.38F));
            float layer = (arc % 3) - 1.0F;
            int alpha = unstable ? 48 : 10;
            drawPhotonArc(consumer, matrix, localCameraPos, baseAngle, span, radius,
                    CENTER_Y + layer * 0.34F, 7, unstable ? 0.058F : 0.032F,
                    unstable ? 230 : 92, unstable ? 68 : 104, 255, alpha);
        }
    }

    private static void drawAccretionDiskBands(PoseStack poseStack, VertexConsumer consumer, float time,
                                               float diskRadius, float coreRadius, boolean unstable,
                                               float rotation) {
        float wobble = (float) Math.sin(time * 0.023F) * 0.08F;
        renderSegmentedRing(poseStack, consumer, CENTER_Y + wobble,
                coreRadius * 2.08F, diskRadius * 0.70F, unstable ? 14 : 12,
                unstable ? 0.34F : 0.22F, 6,
                unstable ? 174 : 34, unstable ? 72 : 70, 236, unstable ? 30 : 5,
                12.0F, rotation * 86.0F);
        renderSegmentedRing(poseStack, consumer, CENTER_Y - 0.12F - wobble * 0.5F,
                coreRadius * 2.48F, diskRadius * 0.52F, unstable ? 12 : 10,
                unstable ? 0.28F : 0.18F, 5,
                unstable ? 184 : 38, unstable ? 58 : 54, 224, unstable ? 26 : 4,
                -18.0F, -rotation * 74.0F);
        renderSegmentedRing(poseStack, consumer, CENTER_Y + 0.10F,
                coreRadius * 1.70F, coreRadius * 1.96F, 10,
                unstable ? 0.30F : 0.18F, 5,
                54, 86, 188, unstable ? 22 : 3,
                4.0F, rotation * 132.0F);
    }

    private static void renderSegmentedRing(PoseStack poseStack, VertexConsumer consumer, float y,
                                            float innerRadius, float outerRadius, int arcs,
                                            float arcFraction, int segmentsPerArc,
                                            int r, int g, int b, int a,
                                            float pitchDegrees, float yawDegrees) {
        poseStack.pushPose();
        poseStack.translate(0.0F, y, 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDegrees));
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDegrees));
        Matrix4f matrix = poseStack.last().pose();
        float step = TWO_PI / arcs;
        float span = step * arcFraction;
        for (int arc = 0; arc < arcs; arc++) {
            float base = arc * step + (arc % 2 == 0 ? step * 0.10F : -step * 0.08F);
            drawRingArc(consumer, matrix, 0.0F, 0.0F, 0.0F, innerRadius, outerRadius,
                    base - span * 0.5F, base + span * 0.5F, segmentsPerArc,
                    r, g, b, a);
        }
        poseStack.popPose();
    }

    private static void drawRingArc(VertexConsumer consumer, Matrix4f matrix,
                                    float x, float y, float z, float innerRadius, float outerRadius,
                                    float startAngle, float endAngle, int segments,
                                    int r, int g, int b, int a) {
        float span = endAngle - startAngle;
        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments;
            float t1 = (float) (i + 1) / segments;
            float angle0 = startAngle + span * t0;
            float angle1 = startAngle + span * t1;
            float fade0 = (float) Math.sin(t0 * Math.PI);
            float fade1 = (float) Math.sin(t1 * Math.PI);
            int a0 = Math.max(0, Math.min(255, (int) (a * (0.24F + fade0 * 0.76F))));
            int a1 = Math.max(0, Math.min(255, (int) (a * (0.24F + fade1 * 0.76F))));
            float ix0 = x + (float) Math.cos(angle0) * innerRadius;
            float iz0 = z + (float) Math.sin(angle0) * innerRadius;
            float ox0 = x + (float) Math.cos(angle0) * outerRadius;
            float oz0 = z + (float) Math.sin(angle0) * outerRadius;
            float ix1 = x + (float) Math.cos(angle1) * innerRadius;
            float iz1 = z + (float) Math.sin(angle1) * innerRadius;
            float ox1 = x + (float) Math.cos(angle1) * outerRadius;
            float oz1 = z + (float) Math.sin(angle1) * outerRadius;
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, r, g, b, a0);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox0, y, oz0, r, g, b, Math.max(0, a0 / 4));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, r, g, b, Math.max(0, a1 / 4));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, r, g, b, a0);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, r, g, b, Math.max(0, a1 / 4));
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix1, y, iz1, r, g, b, a1);
        }
    }

    private static void drawPhotonArc(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                      float baseAngle, float span, float radius, float y,
                                      int segments, float width, int r, int g, int b, int a) {
        float prevX = 0.0F;
        float prevY = 0.0F;
        float prevZ = 0.0F;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            float centered = t - 0.5F;
            float angle = baseAngle + centered * span;
            float lift = (float) Math.sin(t * Math.PI) * 0.36F;
            float pinch = 1.0F - (float) Math.sin(t * Math.PI) * 0.10F;
            float x = (float) Math.cos(angle) * radius * pinch;
            float z = (float) Math.sin(angle) * radius * pinch;
            float arcY = y + lift;
            if (i > 0) {
                float fade = (float) Math.sin(t * Math.PI);
                int alpha = Math.max(0, Math.min(255, (int) (a * (0.34F + fade * 0.66F))));
                drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, arcY, z,
                        width * (0.78F + fade * 0.34F), r, g, b, alpha);
            }
            prevX = x;
            prevY = arcY;
            prevZ = z;
        }
    }

    private static void drawOuterEnergyStreams(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                               Vec3 localCameraPos, float time, float diskRadius,
                                               boolean unstable) {
        int lanes = 6;
        float innerRadius = diskRadius * 1.18F;
        float outerRadius = 8.08F;
        for (int lane = 0; lane < lanes; lane++) {
            float baseAngle = TWO_PI * lane / lanes + (float) Math.toRadians(22.5F);
            float phase = (time * (unstable ? 0.030F : 0.022F) + lane * 0.17F) % 1.0F;
            drawPulsedRadialStream(consumer, matrix, localCameraPos, baseAngle, innerRadius, outerRadius,
                    1.22F, phase, unstable ? 0.050F : 0.030F,
                    unstable ? 214 : 86, unstable ? 74 : 86, 255, unstable ? 52 : 22);
            drawPulsedRadialStream(consumer, matrix, localCameraPos, baseAngle + 0.055F, innerRadius * 0.94F,
                    outerRadius * 0.86F, 5.72F, (phase + 0.45F) % 1.0F, unstable ? 0.038F : 0.024F,
                    unstable ? 196 : 72, unstable ? 58 : 66, unstable ? 255 : 210, unstable ? 42 : 16);
            drawPulsedRadialStream(consumer, matrix, localCameraPos, baseAngle - 0.035F, innerRadius * 1.04F,
                    outerRadius * 0.94F, 3.28F, (phase + 0.23F) % 1.0F, unstable ? 0.042F : 0.026F,
                    unstable ? 214 : 92, unstable ? 66 : 76, 255, unstable ? 46 : 18);
        }
        drawOuterOrbitalLace(consumer, matrix, localCameraPos, time, unstable);
        drawOuterPulseNodes(consumer, matrix, camera, time, unstable);
    }

    private static void drawOuterPulseNodes(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                            float time, boolean unstable) {
        Vector3f left = new Vector3f(camera.getLeftVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        int lanes = 8;
        int nodesPerLane = unstable ? 3 : 2;
        for (int lane = 0; lane < lanes; lane++) {
            float baseAngle = TWO_PI * lane / lanes + (float) Math.toRadians(22.5F);
            for (int node = 0; node < nodesPerLane; node++) {
                float phase = (time * (unstable ? 0.032F : 0.024F) + lane * 0.071F + node * 0.29F) % 1.0F;
                float radius = 4.20F + phase * 4.16F;
                float angle = baseAngle + (float) Math.sin(phase * Math.PI) * 0.12F;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = 1.18F + node * 0.68F + (float) Math.sin(phase * TWO_PI + lane) * 0.10F;
                float pulse = 0.34F + Math.max(0.0F, (float) Math.sin(phase * TWO_PI)) * 0.66F;
                int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 72 : 42) * pulse)));
                float size = unstable ? 0.12F : 0.09F;
                drawBillboardDisk(consumer, matrix, left, up, x, y, z,
                        size * (0.72F + pulse * 0.48F), 12,
                        unstable ? 255 : 148, unstable ? 94 : 118, 255, alpha);
            }
        }
    }

    private static void drawTwistedLensingShell(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                float time, float diskRadius, float coreRadius,
                                                boolean unstable) {
        int shells = unstable ? 4 : 3;
        for (int shell = 0; shell < shells; shell++) {
            float radius = coreRadius * (2.10F + shell * 0.46F);
            float rotation = time * (0.028F + shell * 0.006F) + shell * 0.74F;
            float y = CENTER_Y + (shell - 1.0F) * 0.30F;
            int arcs = 5 + shell;
            for (int arc = 0; arc < arcs; arc++) {
                float baseAngle = rotation + TWO_PI * arc / arcs;
                float span = 0.58F + shell * 0.10F;
                float lift = (float) Math.sin(time * 0.033F + arc) * 0.18F;
                drawLensingArc(consumer, matrix, localCameraPos, baseAngle, span, radius,
                        y + lift, 7, unstable ? 0.066F : 0.046F,
                        unstable ? 238 : 118, unstable ? 70 : 92, 255, unstable ? 82 : 42);
            }
        }
        int spokes = unstable ? 8 : 5;
        for (int i = 0; i < spokes; i++) {
            float angle = time * 0.018F + TWO_PI * i / spokes;
            float r0 = coreRadius * 1.98F;
            float r1 = Math.min(diskRadius * 1.18F, coreRadius * 4.65F);
            float x0 = (float) Math.cos(angle) * r0;
            float z0 = (float) Math.sin(angle) * r0;
            float x1 = (float) Math.cos(angle + 0.42F) * r1;
            float z1 = (float) Math.sin(angle + 0.42F) * r1;
            float y0 = CENTER_Y + (float) Math.sin(i * 1.7F + time * 0.026F) * 0.42F;
            float y1 = CENTER_Y + (float) Math.cos(i * 1.3F + time * 0.021F) * 0.72F;
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x0, y0, z0, x1, y1, z1,
                    unstable ? 0.040F : 0.024F,
                    unstable ? 222 : 96, unstable ? 82 : 88, 255, unstable ? 34 : 10);
        }
    }

    private static void drawOuterOrbitalLace(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                             float time, boolean unstable) {
        int arcs = 8;
        for (int arc = 0; arc < arcs; arc++) {
            float base = TWO_PI * arc / arcs + time * (unstable ? 0.020F : 0.014F);
            float phase = (time * 0.018F + arc * 0.13F) % 1.0F;
            float y = 1.70F + (arc % 2) * 1.22F;
            drawLensingArc(consumer, matrix, localCameraPos, base + 0.18F, 0.46F, 8.24F,
                    y + (float) Math.sin(phase * TWO_PI) * 0.14F, 5, unstable ? 0.048F : 0.032F,
                    unstable ? 214 : 96, unstable ? 76 : 98, 255, unstable ? 58 : 26);
            drawLensingArc(consumer, matrix, localCameraPos, base - 0.24F, 0.34F, 6.72F,
                    4.76F + (float) Math.cos(phase * TWO_PI) * 0.18F, 5, unstable ? 0.040F : 0.026F,
                    unstable ? 184 : 82, unstable ? 62 : 72, unstable ? 255 : 214, unstable ? 44 : 20);
        }
    }

    private static void drawTidalShearVeils(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                            float time, float diskRadius, float coreRadius,
                                            boolean unstable) {
        int veils = unstable ? 6 : 4;
        for (int veil = 0; veil < veils; veil++) {
            float base = time * (unstable ? 0.018F : 0.013F) + TWO_PI * veil / veils;
            float radius = coreRadius * (2.32F + (veil % 2) * 0.34F);
            float height = unstable ? 1.58F : 1.22F;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            int segments = 10;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float centered = t - 0.5F;
                float bow = (float) Math.sin(t * Math.PI);
                float angle = base + centered * 0.62F + bow * (veil % 2 == 0 ? 0.24F : -0.24F);
                float shearRadius = radius + diskRadius * 0.10F * bow;
                float x = (float) Math.cos(angle) * shearRadius;
                float z = (float) Math.sin(angle) * shearRadius;
                float y = CENTER_Y + centered * height
                        + (float) Math.sin(time * 0.021F + veil + t * Math.PI) * 0.16F;
                if (segment > 0) {
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 54 : 28) * (0.20F + bow * 0.58F))));
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            (unstable ? 0.090F : 0.060F) * (0.72F + bow * 0.24F),
                            unstable ? 184 : 86, unstable ? 66 : 76, 255, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
    }

    private static void drawFrameDraggingRibbons(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                 float time, float diskRadius, float coreRadius,
                                                 boolean unstable) {
        int ribbons = unstable ? 5 : 3;
        for (int ribbon = 0; ribbon < ribbons; ribbon++) {
            float base = time * (unstable ? 0.024F : 0.017F) + TWO_PI * ribbon / ribbons;
            float handedness = ribbon % 2 == 0 ? 1.0F : -1.0F;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            int segments = 12;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float fade = (float) Math.sin(t * Math.PI);
                float radius = coreRadius * (2.42F + ribbon % 3 * 0.24F)
                        + diskRadius * 0.28F * fade;
                float twist = handedness * (t * 1.58F + fade * 0.42F);
                float angle = base + twist + (float) Math.sin(time * 0.019F + ribbon) * 0.18F;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = CENTER_Y + (t - 0.5F) * handedness * (unstable ? 1.86F : 1.54F)
                        + (float) Math.sin(t * TWO_PI + time * 0.031F + ribbon) * 0.18F;
                if (segment > 0) {
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 34 : 10) * (0.22F + fade * 0.58F))));
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            (unstable ? 0.032F : 0.018F) * (0.84F + fade * 0.28F),
                            unstable ? 194 : 72, unstable ? 76 : 76, 236, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }

        int returnCurrents = unstable ? 6 : 4;
        for (int current = 0; current < returnCurrents; current++) {
            float angle = TWO_PI * current / returnCurrents + (float) Math.toRadians(22.5F) - time * 0.012F;
            float phase = (time * 0.026F + current * 0.21F) % 1.0F;
            float pulse = 0.36F + Math.max(0.0F, (float) Math.sin(phase * TWO_PI)) * 0.64F;
            float outer = 8.18F;
            float mid = Math.min(5.22F, diskRadius * 1.38F);
            float inner = coreRadius * 2.18F;
            float x0 = (float) Math.cos(angle) * outer;
            float z0 = (float) Math.sin(angle) * outer;
            float x1 = (float) Math.cos(angle + 0.18F) * mid;
            float z1 = (float) Math.sin(angle + 0.18F) * mid;
            float x2 = (float) Math.cos(angle + 0.46F) * inner;
            float z2 = (float) Math.sin(angle + 0.46F) * inner;
            int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 30 : 8) * pulse)));
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x0, 1.18F, z0, x1, 2.72F, z1,
                    unstable ? 0.026F : 0.016F,
                    unstable ? 178 : 66, unstable ? 68 : 72, 236, alpha);
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x1, 2.72F, z1, x2, CENTER_Y + 0.26F, z2,
                    unstable ? 0.030F : 0.018F,
                    unstable ? 196 : 82, unstable ? 78 : 86, 255, Math.min(255, alpha + 4));
        }
    }

    private static void drawRefractionShadowVeils(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                  float time, float diskRadius, float coreRadius,
                                                  boolean unstable) {
        int veils = unstable ? 6 : 4;
        for (int veil = 0; veil < veils; veil++) {
            float base = time * (unstable ? -0.018F : -0.012F) + TWO_PI * veil / veils;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            int segments = 9;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float bow = (float) Math.sin(t * Math.PI);
                float radius = coreRadius * 2.18F + diskRadius * 0.54F * t;
                float angle = base + t * (unstable ? 0.92F : 0.68F)
                        + bow * (veil % 2 == 0 ? 0.18F : -0.18F);
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = CENTER_Y - 0.58F + t * 1.24F
                        + (float) Math.sin(time * 0.019F + veil + t * TWO_PI) * 0.14F;
                if (segment > 0) {
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 52 : 24)
                            * (0.22F + bow * 0.78F))));
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            (unstable ? 0.12F : 0.074F) * (0.76F + bow * 0.36F),
                            3, 0, unstable ? 14 : 18, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
    }

    private static void drawLensingArc(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                       float baseAngle, float span, float radius, float y,
                                       int segments, float width, int r, int g, int b, int a) {
        float prevX = 0.0F;
        float prevY = 0.0F;
        float prevZ = 0.0F;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            float centered = t - 0.5F;
            float angle = baseAngle + centered * span;
            float pinch = 1.0F - (float) Math.sin(t * Math.PI) * 0.08F;
            float x = (float) Math.cos(angle) * radius * pinch;
            float z = (float) Math.sin(angle) * radius * pinch;
            float arcY = y + (float) Math.sin(t * Math.PI) * 0.22F;
            if (i > 0) {
                float fade = (float) Math.sin(t * Math.PI);
                int alpha = Math.max(0, Math.min(255, (int) (a * (0.24F + fade * 0.76F))));
                drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, arcY, z,
                        width * (0.72F + fade * 0.42F), r, g, b, alpha);
            }
            prevX = x;
            prevY = arcY;
            prevZ = z;
        }
    }

    private static void drawPulsedRadialStream(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                               float angle, float innerRadius, float outerRadius, float y,
                                               float phase, float width, int r, int g, int b, int a) {
        int segments = 6;
        float prevX = 0.0F;
        float prevY = 0.0F;
        float prevZ = 0.0F;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            float radius = innerRadius + (outerRadius - innerRadius) * t;
            float wave = (float) Math.sin((t - phase) * TWO_PI);
            float arc = (float) Math.sin(t * Math.PI) * 0.18F;
            float x = (float) Math.cos(angle + arc) * radius;
            float z = (float) Math.sin(angle + arc) * radius;
            float streamY = y + (float) Math.sin(t * Math.PI + phase * TWO_PI) * 0.10F;
            if (i > 0) {
                float pulse = 0.18F + Math.max(0.0F, wave) * 0.82F;
                int alpha = Math.max(0, Math.min(255, (int) (a * pulse)));
                drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, streamY, z,
                        width * (0.86F + pulse * 0.28F), r, g, b, alpha);
            }
            prevX = x;
            prevY = streamY;
            prevZ = z;
        }
    }

    private static void drawGroundSiphonStreams(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                float time, float diskRadius, float coreRadius,
                                                boolean unstable) {
        int streams = unstable ? 8 : 6;
        for (int stream = 0; stream < streams; stream++) {
            float anchor = TWO_PI * stream / streams + time * (unstable ? 0.020F : 0.014F);
            float phase = (time * 0.032F + stream * 0.19F) % 1.0F;
            float floorRadius = Math.min(diskRadius * 1.18F, 4.78F + (stream % 3) * 0.38F);
            float midRadius = coreRadius * (2.16F + (stream % 4) * 0.22F);
            float x0 = (float) Math.cos(anchor) * floorRadius;
            float z0 = (float) Math.sin(anchor) * floorRadius;
            float x1 = (float) Math.cos(anchor + 0.28F) * midRadius;
            float z1 = (float) Math.sin(anchor + 0.28F) * midRadius;
            float x2 = (float) Math.cos(anchor + 0.58F) * coreRadius * 1.34F;
            float z2 = (float) Math.sin(anchor + 0.58F) * coreRadius * 1.34F;
            float pulse = 0.42F + Math.max(0.0F, (float) Math.sin(phase * TWO_PI)) * 0.58F;
            int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 62 : 28) * pulse)));
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x0, 0.82F, z0, x1, 2.26F, z1,
                    unstable ? 0.038F : 0.024F,
                    unstable ? 214 : 82, unstable ? 76 : 86, 255, alpha);
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x1, 2.26F, z1, x2, CENTER_Y - 0.36F, z2,
                    unstable ? 0.046F : 0.030F,
                    unstable ? 226 : 104, unstable ? 84 : 98, 255, Math.min(255, alpha + 10));
        }
        int rings = unstable ? 3 : 2;
        for (int ring = 0; ring < rings; ring++) {
            float radius = 1.74F + ring * 0.82F;
            float y = 0.92F + ring * 0.36F;
            int alpha = unstable ? 44 : 18;
            drawRing(consumer, matrix, 0.0F, y, 0.0F, radius * 0.95F, radius,
                    28, unstable ? 196 : 82, unstable ? 66 : 74, 255, alpha);
        }
    }

    private static void drawVerticalSiphonColumns(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                                  float time, float diskRadius, float coreRadius,
                                                  boolean unstable) {
        int columns = 6;
        float lowerRadius = Math.min(diskRadius * 1.10F, 4.84F);
        float midRadius = coreRadius * 2.66F;
        float upperRadius = coreRadius * 1.54F;
        for (int column = 0; column < columns; column++) {
            float angle = TWO_PI * column / columns + (float) Math.toRadians(22.5F);
            float phase = (time * (unstable ? 0.038F : 0.028F) + column * 0.113F) % 1.0F;
            float twist = (float) Math.sin(phase * TWO_PI) * 0.20F;
            float x0 = (float) Math.cos(angle) * lowerRadius;
            float z0 = (float) Math.sin(angle) * lowerRadius;
            float x1 = (float) Math.cos(angle + 0.18F + twist) * midRadius;
            float z1 = (float) Math.sin(angle + 0.18F + twist) * midRadius;
            float x2 = (float) Math.cos(angle + 0.46F + twist) * upperRadius;
            float z2 = (float) Math.sin(angle + 0.46F + twist) * upperRadius;
            float pulse = 0.34F + Math.max(0.0F, (float) Math.sin(phase * TWO_PI)) * 0.66F;
            int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 56 : 24) * pulse)));
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x0, 1.12F, z0, x1, 2.86F, z1,
                    unstable ? 0.040F : 0.024F,
                    unstable ? 196 : 82, unstable ? 68 : 78, 255, alpha);
            drawCameraFacingBeam(consumer, matrix, localCameraPos, x1, 2.86F, z1, x2, CENTER_Y - 0.18F, z2,
                    unstable ? 0.048F : 0.030F,
                    unstable ? 214 : 96, unstable ? 82 : 94, 255, Math.min(255, alpha + 8));
        }
    }

    private static void drawLayeredSiphonWaves(VertexConsumer consumer, Matrix4f matrix, Camera camera,
                                               Vec3 localCameraPos, float time, float diskRadius,
                                               float coreRadius, boolean unstable) {
        int lanes = 6;
        int segments = 9;
        for (int lane = 0; lane < lanes; lane++) {
            float base = TWO_PI * lane / lanes + (float) Math.toRadians(22.5F);
            float lanePhase = (time * (unstable ? 0.034F : 0.024F) + lane * 0.117F) % 1.0F;
            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;
            for (int segment = 0; segment <= segments; segment++) {
                float t = (float) segment / segments;
                float inward = 1.0F - t;
                float radius = coreRadius * 1.50F + (8.46F - coreRadius * 1.50F) * inward;
                float bow = (float) Math.sin(t * Math.PI);
                float twist = t * (unstable ? 1.08F : 0.82F)
                        + bow * (0.20F + lanePhase * 0.18F);
                float angle = base + twist;
                float x = (float) Math.cos(angle) * radius;
                float z = (float) Math.sin(angle) * radius;
                float y = 1.08F + t * (CENTER_Y - 1.08F)
                        + (float) Math.sin(time * 0.030F + lane + t * TWO_PI) * 0.16F;
                if (segment > 0) {
                    float pulse = 0.18F + Math.max(0.0F,
                            (float) Math.sin((t - lanePhase) * TWO_PI)) * 0.82F;
                    int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 50 : 22)
                            * pulse * (0.44F + t * 0.36F))));
                    float width = (unstable ? 0.046F : 0.026F) * (0.84F + bow * 0.28F);
                    drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                            width, unstable ? 196 : 74, unstable ? 62 : 66, 255, alpha);
                }
                prevX = x;
                prevY = y;
                prevZ = z;
            }

            float nodeRadius = 7.12F - (lanePhase * 2.20F);
            float nodeAngle = base + lanePhase * 0.72F;
            float nodeY = 1.24F + lanePhase * 1.80F;
            float x = (float) Math.cos(nodeAngle) * nodeRadius;
            float z = (float) Math.sin(nodeAngle) * nodeRadius;
            float nodePulse = 0.50F + Math.max(0.0F, (float) Math.sin(lanePhase * TWO_PI)) * 0.50F;
            drawBillboardDisk(consumer, matrix, new Vector3f(camera.getLeftVector()),
                    new Vector3f(camera.getUpVector()), x, nodeY, z,
                    (unstable ? 0.12F : 0.08F) * nodePulse, 12,
                    unstable ? 238 : 142, unstable ? 86 : 102, 255,
                    Math.max(0, Math.min(255, (int) ((unstable ? 48 : 22) * nodePulse))));
        }
    }

    private static void drawCurvedTrace(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                        float baseAngle, float innerRadius, float outerRadius, int segments,
                                        float baseWidth, int layer, int r, int g, int b, int a) {
        float prevX = 0.0F;
        float prevY = 0.0F;
        float prevZ = 0.0F;
        float layerOffset = layer * 0.22F;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            float bend = (float) Math.sin(t * Math.PI) * 0.82F;
            float angle = baseAngle + t * 0.72F + bend * 0.24F;
            float radius = innerRadius + (outerRadius - innerRadius) * t;
            float x = (float) Math.cos(angle) * radius;
            float lift = (float) Math.sin(t * Math.PI) * 0.86F;
            float ripple = (float) Math.sin(t * Math.PI * 1.70F + baseAngle) * 0.24F;
            float y = CENTER_Y + layerOffset + lift * layer + ripple;
            float z = (float) Math.sin(angle) * radius;
            if (i > 0) {
                float width = baseWidth * (1.15F - t * 0.44F);
                int alpha = Math.max(0, Math.min(255, (int) (a * (1.0F - t * 0.46F))));
                drawCameraFacingBeam(consumer, matrix, localCameraPos, prevX, prevY, prevZ, x, y, z,
                        width, r, g, b, alpha);
            }
            prevX = x;
            prevY = y;
            prevZ = z;
        }
    }

    /** localCameraPos 必须与端点 (x0..z1) 同处 BER 局部空间(见 EnergyVfxPrimitives.cameraFacingBeam 契约)。 */
    private static void drawCameraFacingBeam(VertexConsumer consumer, Matrix4f matrix, Vec3 localCameraPos,
                                             float x0, float y0, float z0,
                                             float x1, float y1, float z1,
                                             float width, int r, int g, int b, int a) {
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, localCameraPos,
                x0, y0, z0, x1, y1, z1, width, r, g, b, a);
    }

    private static void renderRing(PoseStack poseStack, VertexConsumer consumer, float y,
                                   float innerRadius, float outerRadius, int segments,
                                   int r, int g, int b, int a,
                                   float pitchDegrees, float yawDegrees) {
        poseStack.pushPose();
        poseStack.translate(0.0F, y, 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDegrees));
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDegrees));
        drawRing(consumer, poseStack.last().pose(), 0.0F, 0.0F, 0.0F,
                innerRadius, outerRadius, segments, r, g, b, a);
        poseStack.popPose();
    }

    private static void drawEventHorizonBands(VertexConsumer consumer, Matrix4f matrix, float coreRadius,
                                              boolean unstable) {
        int r = unstable ? 220 : 90;
        int g = unstable ? 42 : 48;
        int b = unstable ? 255 : 192;
        for (int i = -2; i <= 2; i++) {
            float yOff = i * coreRadius * 0.20F;
            float radiusScale = (float) Math.sqrt(Math.max(0.0F, 1.0F - i * i * 0.055F));
            float radius = coreRadius * (1.24F + radiusScale * 0.14F);
            int alpha = Math.max(0, Math.min(255, (int) ((unstable ? 44 : 16) * radiusScale)));
            drawRing(consumer, matrix, 0.0F, CENTER_Y + yOff, 0.0F,
                    radius * 0.94F, radius, 32, r, g, b, alpha);
        }
    }

    private static void drawInfallingFilaments(VertexConsumer consumer, Matrix4f matrix, float time,
                                               float diskRadius, float coreRadius, boolean unstable) {
        int count = unstable ? 8 : 5;
        for (int i = 0; i < count; i++) {
            float angle = time * 0.055F + i * (float) (Math.PI * 2.0 / count);
            float outer = diskRadius * (1.18F + (i % 3) * 0.09F);
            float inner = coreRadius * (1.52F + (i % 2) * 0.18F);
            float x0 = (float) Math.cos(angle) * outer;
            float z0 = (float) Math.sin(angle) * outer;
            float x1 = (float) Math.cos(angle + 0.58F) * inner;
            float z1 = (float) Math.sin(angle + 0.58F) * inner;
            float y0 = CENTER_Y + (float) Math.sin(time * 0.05F + i) * 0.34F;
            float y1 = CENTER_Y + (float) Math.cos(time * 0.07F + i) * 0.18F;
            int alpha = unstable ? 74 : 24;
            drawRibbonLine(consumer, matrix, x0, y0, z0, x1, y1, z1,
                    unstable ? 0.070F : 0.038F,
                    unstable ? 218 : 92, unstable ? 72 : 112, 255, alpha);
        }
    }

    private static void drawSphere(VertexConsumer consumer, Matrix4f matrix,
                                   float cx, float cy, float cz, float radius,
                                   int latSegments, int lonSegments, int r, int g, int b, int a) {
        for (int lat = 0; lat < latSegments; lat++) {
            float theta0 = (float) Math.PI * lat / latSegments;
            float theta1 = (float) Math.PI * (lat + 1) / latSegments;
            float sinT0 = (float) Math.sin(theta0);
            float cosT0 = (float) Math.cos(theta0);
            float sinT1 = (float) Math.sin(theta1);
            float cosT1 = (float) Math.cos(theta1);
            for (int lon = 0; lon < lonSegments; lon++) {
                float phi0 = (float) (Math.PI * 2.0 * lon / lonSegments);
                float phi1 = (float) (Math.PI * 2.0 * (lon + 1) / lonSegments);
                float x0 = cx + radius * sinT0 * (float) Math.cos(phi0);
                float y0 = cy + radius * cosT0;
                float z0 = cz + radius * sinT0 * (float) Math.sin(phi0);
                float x1 = cx + radius * sinT0 * (float) Math.cos(phi1);
                float y1 = cy + radius * cosT0;
                float z1 = cz + radius * sinT0 * (float) Math.sin(phi1);
                float x2 = cx + radius * sinT1 * (float) Math.cos(phi1);
                float y2 = cy + radius * cosT1;
                float z2 = cz + radius * sinT1 * (float) Math.sin(phi1);
                float x3 = cx + radius * sinT1 * (float) Math.cos(phi0);
                float y3 = cy + radius * cosT1;
                float z3 = cz + radius * sinT1 * (float) Math.sin(phi0);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0, y0, z0, r, g, b, a);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x1, y1, z1, r, g, b, a);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x2, y2, z2, r, g, b, a);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0, y0, z0, r, g, b, a);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x2, y2, z2, r, g, b, a);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x3, y3, z3, r, g, b, a);
            }
        }
    }

    private static void drawRing(VertexConsumer consumer, Matrix4f matrix,
                                 float x, float y, float z, float innerRadius, float outerRadius,
                                 int segments, int r, int g, int b, int a) {
        float step = (float) (Math.PI * 2.0 / segments);
        for (int i = 0; i < segments; i++) {
            float angle0 = i * step;
            float angle1 = (i + 1) * step;
            float ix0 = x + (float) Math.cos(angle0) * innerRadius;
            float iz0 = z + (float) Math.sin(angle0) * innerRadius;
            float ox0 = x + (float) Math.cos(angle0) * outerRadius;
            float oz0 = z + (float) Math.sin(angle0) * outerRadius;
            float ix1 = x + (float) Math.cos(angle1) * innerRadius;
            float iz1 = z + (float) Math.sin(angle1) * innerRadius;
            float ox1 = x + (float) Math.cos(angle1) * outerRadius;
            float oz1 = z + (float) Math.sin(angle1) * outerRadius;
            int outerAlpha = Math.max(0, a / 4);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, r, g, b, a);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox0, y, oz0, r, g, b, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, r, g, b, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix0, y, iz0, r, g, b, a);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ox1, y, oz1, r, g, b, outerAlpha);
            EnergyVfxPrimitives.coloredVertex(matrix, consumer, ix1, y, iz1, r, g, b, a);
        }
    }

    private static void drawVortexStreams(VertexConsumer consumer, Matrix4f matrix,
                                          float cx, float cy, float cz, float outerRadius,
                                          float innerRadius, int streamCount, float rotationRad,
                                          int r, int g, int b, int a) {
        int steps = 18;
        float spiralTurns = 1.35F;
        for (int stream = 0; stream < streamCount; stream++) {
            float baseAngle = rotationRad + (float) (Math.PI * 2.0 * stream / streamCount);
            for (int i = 0; i < steps - 1; i++) {
                float t0 = (float) i / (steps - 1);
                float t1 = (float) (i + 1) / (steps - 1);
                float rad0 = outerRadius + (innerRadius - outerRadius) * t0;
                float rad1 = outerRadius + (innerRadius - outerRadius) * t1;
                float angle0 = baseAngle + t0 * spiralTurns * (float) (Math.PI * 2.0);
                float angle1 = baseAngle + t1 * spiralTurns * (float) (Math.PI * 2.0);
                float px0 = cx + (float) Math.cos(angle0) * rad0;
                float pz0 = cz + (float) Math.sin(angle0) * rad0;
                float px1 = cx + (float) Math.cos(angle1) * rad1;
                float pz1 = cz + (float) Math.sin(angle1) * rad1;
                float py0 = cy + (float) Math.sin(t0 * Math.PI) * outerRadius * 0.12F;
                float py1 = cy + (float) Math.sin(t1 * Math.PI) * outerRadius * 0.12F;
                float width0 = outerRadius * 0.024F * (1.0F - t0 * 0.68F);
                float width1 = outerRadius * 0.024F * (1.0F - t1 * 0.68F);
                int a0 = Math.max(0, Math.min(255, (int) (a * (0.08F + t0 * 0.42F))));
                int a1 = Math.max(0, Math.min(255, (int) (a * (0.08F + t1 * 0.42F))));
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px0, py0 - width0, pz0, r, g, b, a0);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px0, py0 + width0, pz0, r, g, b, a0);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px1, py1 + width1, pz1, r, g, b, a1);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px0, py0 - width0, pz0, r, g, b, a0);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px1, py1 + width1, pz1, r, g, b, a1);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, px1, py1 - width1, pz1, r, g, b, a1);
            }
        }
    }

    private static void drawRibbonLine(VertexConsumer consumer, Matrix4f matrix,
                                       float x0, float y0, float z0, float x1, float y1, float z1,
                                       float width, int r, int g, int b, int a) {
        float dx = x1 - x0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 0.001F) {
            return;
        }
        float px = -dz / len * width;
        float pz = dx / len * width;
        int endAlpha = Math.max(0, a / 5);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0 + px, y0, z0 + pz, r, g, b, endAlpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0 - px, y0, z0 - pz, r, g, b, endAlpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x1 - px * 0.36F, y1, z1 - pz * 0.36F, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0 + px, y0, z0 + pz, r, g, b, endAlpha);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x1 - px * 0.36F, y1, z1 - pz * 0.36F, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(matrix, consumer, x1 + px * 0.36F, y1, z1 + pz * 0.36F, r, g, b, a);
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
