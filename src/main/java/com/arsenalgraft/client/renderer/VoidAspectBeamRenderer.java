package com.arsenalgraft.client.renderer;

import com.arsenalgraft.data.VoidAspectColorLoader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 虚空侧影能量束渲染。仅渲染线程调用:内部用静态 scratch 向量复用,
 * 消除每帧每书上百次的 Vector3f 分配(P5)。
 */
public final class VoidAspectBeamRenderer {
    // —— 渲染线程专用 scratch(生命周期均不跨出所在方法调用)——
    private static final Vector3f SCRATCH_CONTROL = new Vector3f();
    private static final Vector3f SCRATCH_SWAY_START = new Vector3f();
    private static final Vector3f SCRATCH_SWAY_CONTROL = new Vector3f();
    private static final Vector3f SCRATCH_POINT = new Vector3f();
    private static final Vector3f SCRATCH_SEG_A = new Vector3f();
    private static final Vector3f SCRATCH_SEG_B = new Vector3f();

    private VoidAspectBeamRenderer() {
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffer,
                              Vector3f start, Vector3f end, VoidAspectColorLoader.Color color,
                              float alpha, float ageInTicks) {
        render(poseStack, buffer, start, end, color, alpha, ageInTicks, 0.024f);
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffer,
                              Vector3f start, Vector3f end, VoidAspectColorLoader.Color color,
                              float alpha, float ageInTicks, float width) {
        Vector3f control = SCRATCH_CONTROL.set(start).lerp(end, 0.5f)
                .add((float) Math.sin(ageInTicks * 0.13f) * 0.018f, -0.035f, -0.030f);
        render(poseStack, buffer, start, control, end, color, alpha, ageInTicks, width);
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffer,
                              Vector3f start, Vector3f control, Vector3f end,
                              VoidAspectColorLoader.Color color, float alpha, float ageInTicks, float width) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        EnergyVfxPrimitives.GlowColor glow = glow(color);
        float coreWidth = Math.max(0.004f, width);
        float swayX = (float) Math.sin(ageInTicks * 0.09f) * 0.055f;
        float swayY = (float) Math.cos(ageInTicks * 0.07f) * 0.020f;
        float swayZ = (float) Math.sin(ageInTicks * 0.11f) * 0.020f;
        drawRibbon(matrix, consumer, start, control, end, glow, alpha * 0.26f, coreWidth * 0.78f, ageInTicks, 0.0f);
        drawRibbon(matrix, consumer, start, control, end, glow, alpha * 0.98f, coreWidth * 0.20f, ageInTicks, 1.3f);
        drawRibbon(matrix, consumer,
                SCRATCH_SWAY_START.set(start).add(swayX, swayY, swayZ),
                SCRATCH_SWAY_CONTROL.set(control).add(swayX, swayY, swayZ),
                end, glow, alpha * 0.58f, coreWidth * 0.12f, ageInTicks, 2.1f);
        drawRibbon(matrix, consumer,
                SCRATCH_SWAY_START.set(start).sub(swayX, swayY, swayZ),
                SCRATCH_SWAY_CONTROL.set(control).sub(swayX, swayY, swayZ),
                end, glow, alpha * 0.48f, coreWidth * 0.10f, ageInTicks, 4.2f);
        drawFilament(matrix, consumer, start, control, end, glow, alpha * 0.68f, coreWidth * 0.08f, ageInTicks);
        drawMotes(matrix, consumer, start, control, end, glow, alpha, coreWidth, ageInTicks);
        EnergyVfxPrimitives.spark(matrix, consumer, start, glow, alpha * 0.66f, coreWidth * 0.82f);
        EnergyVfxPrimitives.spark(matrix, consumer, end, glow, alpha * 0.72f, coreWidth * 0.92f);
    }

    public static void renderMoteChain(PoseStack poseStack, MultiBufferSource buffer,
                                       Vector3f start, Vector3f end, VoidAspectColorLoader.Color color,
                                       float alpha, float ageInTicks, float width) {
        Vector3f control = SCRATCH_CONTROL.set(start).lerp(end, 0.5f)
                .add((float) Math.sin(ageInTicks * 0.11f) * 0.08f, 0.18f, 0.05f);
        renderMoteChain(poseStack, buffer, start, control, end, color, alpha, ageInTicks, width);
    }

    public static void renderMoteChain(PoseStack poseStack, MultiBufferSource buffer,
                                       Vector3f start, Vector3f control, Vector3f end,
                                       VoidAspectColorLoader.Color color, float alpha, float ageInTicks,
                                       float width) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        EnergyVfxPrimitives.GlowColor glow = glow(color);
        for (int i = 0; i < 10; i++) {
            float t = (ageInTicks * 0.052f + i / 10.0f) % 1.0f;
            Vector3f p = EnergyVfxPrimitives.quadraticPoint(start, control, end, t, SCRATCH_POINT);
            float wave = (float) Math.sin(ageInTicks * 0.18f + i * 1.7f);
            p.add(wave * width * 1.2f, (float) Math.cos(ageInTicks * 0.13f + i) * width * 0.65f, 0.0f);
            float headGlow = 0.35f + 0.65f * (float) Math.sin(t * Math.PI);
            EnergyVfxPrimitives.spark(matrix, consumer, p, glow,
                    alpha * headGlow * (0.62f + 0.34f * wave * wave), width * 0.94f);
        }
    }

    public static void renderNode(PoseStack poseStack, MultiBufferSource buffer, Vector3f point,
                                  VoidAspectColorLoader.Color color, float alpha, float radius,
                                  float ageInTicks) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        EnergyVfxPrimitives.GlowColor glow = glow(color);
        float pulse = 0.82f + 0.18f * (float) Math.sin(ageInTicks * 0.22f);
        EnergyVfxPrimitives.spark(matrix, consumer, point, glow, alpha * pulse, radius);
        EnergyVfxPrimitives.spark(matrix, consumer, point, glow, alpha * 0.42f * pulse, radius * 1.85f);
        float reach = radius * 1.8f;
        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                point.x - reach, point.y, point.z, point.x + reach, point.y, point.z,
                glow, alpha * 0.58f, radius * 0.18f);
        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                point.x, point.y - reach, point.z, point.x, point.y + reach, point.z,
                glow, alpha * 0.52f, radius * 0.16f);
        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                point.x, point.y, point.z - reach, point.x, point.y, point.z + reach,
                glow, alpha * 0.50f, radius * 0.16f);
    }

    public static void renderGlyph(PoseStack poseStack, MultiBufferSource buffer, Vector3f point,
                                   VoidAspectColorLoader.Color color, float alpha, float radius,
                                   float ageInTicks, float phase) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        EnergyVfxPrimitives.GlowColor glow = glow(color);
        float spin = ageInTicks * 0.075f + phase;
        float pulse = 0.78f + 0.22f * (float) Math.sin(ageInTicks * 0.28f + phase * 2.0f);
        EnergyVfxPrimitives.spark(matrix, consumer, point, glow, alpha * 0.45f * pulse, radius * 0.70f);
        for (int i = 0; i < 6; i++) {
            float angle = spin + i * ((float) Math.PI / 3.0f);
            float nextAngle = spin + (i + 1) * ((float) Math.PI / 3.0f);
            Vector3f a = glyphPoint(point, radius, angle, pulse, SCRATCH_SEG_A);
            Vector3f b = glyphPoint(point, radius, nextAngle, pulse, SCRATCH_SEG_B);
            EnergyVfxPrimitives.crossSegment(matrix, consumer, a, b, glow,
                    alpha * (i % 2 == 0 ? 0.70f : 0.46f), radius * 0.070f);
        }
        for (int i = 0; i < 3; i++) {
            float angle = -spin * 1.45f + i * ((float) Math.PI * 2.0f / 3.0f);
            Vector3f a = glyphPoint(point, radius * 0.44f, angle, pulse, SCRATCH_SEG_A);
            Vector3f b = glyphPoint(point, radius * 1.12f, angle + 0.14f, pulse, SCRATCH_SEG_B);
            EnergyVfxPrimitives.crossSegment(matrix, consumer, a, b, glow, alpha * 0.62f, radius * 0.060f);
        }
    }

    private static Vector3f glyphPoint(Vector3f center, float radius, float angle, float pulse,
                                       Vector3f dest) {
        return dest.set(center).add(
                (float) Math.cos(angle) * radius * pulse,
                (float) Math.sin(angle) * radius * pulse,
                (float) Math.sin(angle * 1.7f) * radius * 0.18f);
    }

    private static void drawFilament(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                     Vector3f control, Vector3f end, EnergyVfxPrimitives.GlowColor color,
                                     float alpha, float width, float ageInTicks) {
        EnergyVfxPrimitives.forQuadraticSegments(start, control, end, 16, (i, t, previous, current) -> {
            float wave = (float) Math.sin(ageInTicks * 0.42f + t * 26.0f) * width * 1.25f;
            float offsetZ = (float) Math.cos(ageInTicks * 0.23f + t * 18.0f) * width * 0.90f;
            Vector3f a = SCRATCH_SEG_A.set(previous).add(0.0f, wave, offsetZ);
            Vector3f b = SCRATCH_SEG_B.set(current).add(0.0f, wave, offsetZ);
            EnergyVfxPrimitives.crossSegment(matrix, consumer, a, b,
                    color, alpha * (0.55f + 0.30f * (float) Math.sin(ageInTicks * 0.25f + t * 15.0f)), width);
        });
    }

    private static void drawRibbon(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                   Vector3f control, Vector3f end, EnergyVfxPrimitives.GlowColor color,
                                   float alpha, float width, float ageInTicks, float phase) {
        EnergyVfxPrimitives.forQuadraticSegments(start, control, end, 18, (i, t, previous, current) -> {
            float flow = (float) Math.sin(ageInTicks * 0.34f - t * 18.0f + phase);
            float pulse = 0.62f + 0.38f * flow * flow;
            float taper = 0.62f + (float) Math.sin(t * Math.PI) * 0.42f;
            EnergyVfxPrimitives.crossSegment(matrix, consumer, previous, current, color, alpha * pulse, width * taper);
        });
    }

    private static void drawMotes(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                  Vector3f control, Vector3f end, EnergyVfxPrimitives.GlowColor color,
                                  float alpha, float width, float ageInTicks) {
        for (int i = 0; i < 8; i++) {
            float t = (ageInTicks * 0.064f + i * 0.125f) % 1.0f;
            Vector3f p = EnergyVfxPrimitives.quadraticPoint(start, control, end, t, SCRATCH_POINT);
            p.add((float) Math.sin(t * 18.0f + ageInTicks * 0.11f) * width * 1.15f,
                    (float) Math.cos(t * 14.0f + ageInTicks * 0.09f) * width * 0.75f,
                    (float) Math.sin(t * 16.0f) * width * 1.00f);
            float headGlow = 0.22f + 0.78f * (float) Math.sin(t * Math.PI);
            EnergyVfxPrimitives.spark(matrix, consumer, p, color, alpha * headGlow, width * 1.12f);
        }
    }

    private static EnergyVfxPrimitives.GlowColor glow(VoidAspectColorLoader.Color color) {
        float r = Math.min(1.0f, color.rf() * 0.95f + 0.06f);
        float g = Math.min(1.0f, color.gf() * 0.95f + 0.06f);
        float b = Math.min(1.0f, color.bf() * 0.95f + 0.08f);
        return EnergyVfxPrimitives.rgb(r, g, b);
    }
}
