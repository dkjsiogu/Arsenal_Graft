package com.arsenalgraft.client.renderer;

import com.arsenalgraft.data.VoidAspectColorLoader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class VoidAspectBeamRenderer {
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
        Vector3f control = new Vector3f(start).lerp(end, 0.5f)
                .add((float) Math.sin(ageInTicks * 0.13f) * 0.018f, -0.035f, -0.030f);
        render(poseStack, buffer, start, control, end, color, alpha, ageInTicks, width);
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffer,
                              Vector3f start, Vector3f control, Vector3f end,
                              VoidAspectColorLoader.Color color, float alpha, float ageInTicks, float width) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        float coreWidth = Math.max(0.004f, width);
        Vector3f sway = new Vector3f((float) Math.sin(ageInTicks * 0.09f) * 0.055f,
                (float) Math.cos(ageInTicks * 0.07f) * 0.020f,
                (float) Math.sin(ageInTicks * 0.11f) * 0.020f);
        drawRibbon(matrix, consumer, start, control, end, color, alpha * 0.26f, coreWidth * 0.78f, ageInTicks, 0.0f);
        drawRibbon(matrix, consumer, start, control, end, color, alpha * 0.98f, coreWidth * 0.20f, ageInTicks, 1.3f);
        drawRibbon(matrix, consumer, new Vector3f(start).add(sway), new Vector3f(control).add(sway),
                end, color, alpha * 0.58f, coreWidth * 0.12f, ageInTicks, 2.1f);
        drawRibbon(matrix, consumer, new Vector3f(start).sub(sway), new Vector3f(control).sub(sway),
                end, color, alpha * 0.48f, coreWidth * 0.10f, ageInTicks, 4.2f);
        drawFilament(matrix, consumer, start, control, end, color, alpha * 0.68f, coreWidth * 0.08f, ageInTicks);
        drawMotes(matrix, consumer, start, control, end, color, alpha, coreWidth, ageInTicks);
        drawSpark(matrix, consumer, start, color, alpha * 0.66f, coreWidth * 0.82f);
        drawSpark(matrix, consumer, end, color, alpha * 0.72f, coreWidth * 0.92f);
    }

    public static void renderMoteChain(PoseStack poseStack, MultiBufferSource buffer,
                                       Vector3f start, Vector3f end, VoidAspectColorLoader.Color color,
                                       float alpha, float ageInTicks, float width) {
        Vector3f control = new Vector3f(start).lerp(end, 0.5f)
                .add((float) Math.sin(ageInTicks * 0.11f) * 0.08f, 0.18f, 0.05f);
        renderMoteChain(poseStack, buffer, start, control, end, color, alpha, ageInTicks, width);
    }

    public static void renderMoteChain(PoseStack poseStack, MultiBufferSource buffer,
                                       Vector3f start, Vector3f control, Vector3f end,
                                       VoidAspectColorLoader.Color color, float alpha, float ageInTicks,
                                       float width) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        for (int i = 0; i < 10; i++) {
            float t = (ageInTicks * 0.052f + i / 10.0f) % 1.0f;
            Vector3f p = point(start, control, end, t);
            float wave = (float) Math.sin(ageInTicks * 0.18f + i * 1.7f);
            p.add(wave * width * 1.2f, (float) Math.cos(ageInTicks * 0.13f + i) * width * 0.65f, 0.0f);
            float headGlow = 0.35f + 0.65f * (float) Math.sin(t * Math.PI);
            drawSpark(matrix, consumer, p, color, alpha * headGlow * (0.62f + 0.34f * wave * wave), width * 0.94f);
        }
    }

    public static void renderNode(PoseStack poseStack, MultiBufferSource buffer, Vector3f point,
                                  VoidAspectColorLoader.Color color, float alpha, float radius,
                                  float ageInTicks) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        float pulse = 0.82f + 0.18f * (float) Math.sin(ageInTicks * 0.22f);
        drawSpark(matrix, consumer, point, color, alpha * pulse, radius);
        drawSpark(matrix, consumer, point, color, alpha * 0.42f * pulse, radius * 1.85f);
        Vector3f x = new Vector3f(radius * 1.8f, 0.0f, 0.0f);
        Vector3f y = new Vector3f(0.0f, radius * 1.8f, 0.0f);
        Vector3f z = new Vector3f(0.0f, 0.0f, radius * 1.8f);
        drawSegment(matrix, consumer, new Vector3f(point).sub(x), new Vector3f(point).add(x),
                color, alpha * 0.58f, radius * 0.18f);
        drawSegment(matrix, consumer, new Vector3f(point).sub(y), new Vector3f(point).add(y),
                color, alpha * 0.52f, radius * 0.16f);
        drawSegment(matrix, consumer, new Vector3f(point).sub(z), new Vector3f(point).add(z),
                color, alpha * 0.50f, radius * 0.16f);
    }

    public static void renderGlyph(PoseStack poseStack, MultiBufferSource buffer, Vector3f point,
                                   VoidAspectColorLoader.Color color, float alpha, float radius,
                                   float ageInTicks, float phase) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        float spin = ageInTicks * 0.075f + phase;
        float pulse = 0.78f + 0.22f * (float) Math.sin(ageInTicks * 0.28f + phase * 2.0f);
        drawSpark(matrix, consumer, point, color, alpha * 0.45f * pulse, radius * 0.70f);
        for (int i = 0; i < 6; i++) {
            float angle = spin + i * ((float) Math.PI / 3.0f);
            float nextAngle = spin + (i + 1) * ((float) Math.PI / 3.0f);
            Vector3f a = glyphPoint(point, radius, angle, pulse);
            Vector3f b = glyphPoint(point, radius, nextAngle, pulse);
            drawSegment(matrix, consumer, a, b, color, alpha * (i % 2 == 0 ? 0.70f : 0.46f), radius * 0.070f);
        }
        for (int i = 0; i < 3; i++) {
            float angle = -spin * 1.45f + i * ((float) Math.PI * 2.0f / 3.0f);
            Vector3f a = glyphPoint(point, radius * 0.44f, angle, pulse);
            Vector3f b = glyphPoint(point, radius * 1.12f, angle + 0.14f, pulse);
            drawSegment(matrix, consumer, a, b, color, alpha * 0.62f, radius * 0.060f);
        }
    }

    private static Vector3f glyphPoint(Vector3f center, float radius, float angle, float pulse) {
        return new Vector3f(center).add(
                (float) Math.cos(angle) * radius * pulse,
                (float) Math.sin(angle) * radius * pulse,
                (float) Math.sin(angle * 1.7f) * radius * 0.18f);
    }

    private static void drawFilament(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                     Vector3f control, Vector3f end, VoidAspectColorLoader.Color color,
                                     float alpha, float width, float ageInTicks) {
        Vector3f previous = point(start, control, end, 0.0f);
        for (int i = 1; i <= 16; i++) {
            float t = i / 16.0f;
            Vector3f current = point(start, control, end, t);
            float wave = (float) Math.sin(ageInTicks * 0.42f + t * 26.0f) * width * 1.25f;
            Vector3f offset = new Vector3f(0.0f, wave, (float) Math.cos(ageInTicks * 0.23f + t * 18.0f) * width * 0.90f);
            drawSegment(matrix, consumer, new Vector3f(previous).add(offset), new Vector3f(current).add(offset),
                    color, alpha * (0.55f + 0.30f * (float) Math.sin(ageInTicks * 0.25f + t * 15.0f)), width);
            previous = current;
        }
    }

    private static void drawRibbon(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                   Vector3f control, Vector3f end, VoidAspectColorLoader.Color color,
                                   float alpha, float width, float ageInTicks, float phase) {
        Vector3f previous = point(start, control, end, 0.0f);
        for (int i = 1; i <= 18; i++) {
            float t = i / 18.0f;
            Vector3f current = point(start, control, end, t);
            float flow = (float) Math.sin(ageInTicks * 0.34f - t * 18.0f + phase);
            float pulse = 0.62f + 0.38f * flow * flow;
            float taper = 0.62f + (float) Math.sin(t * Math.PI) * 0.42f;
            drawSegment(matrix, consumer, previous, current, color, alpha * pulse, width * taper);
            previous = current;
        }
    }

    private static void drawMotes(Matrix4f matrix, VertexConsumer consumer, Vector3f start,
                                  Vector3f control, Vector3f end, VoidAspectColorLoader.Color color,
                                  float alpha, float width, float ageInTicks) {
        for (int i = 0; i < 8; i++) {
            float t = (ageInTicks * 0.064f + i * 0.125f) % 1.0f;
            Vector3f p = point(start, control, end, t);
            p.add((float) Math.sin(t * 18.0f + ageInTicks * 0.11f) * width * 1.15f,
                    (float) Math.cos(t * 14.0f + ageInTicks * 0.09f) * width * 0.75f,
                    (float) Math.sin(t * 16.0f) * width * 1.00f);
            float headGlow = 0.22f + 0.78f * (float) Math.sin(t * Math.PI);
            drawSpark(matrix, consumer, p, color, alpha * headGlow, width * 1.12f);
        }
    }

    private static Vector3f point(Vector3f a, Vector3f b, Vector3f c, float t) {
        float inv = 1.0f - t;
        return new Vector3f(a).mul(inv * inv)
                .add(new Vector3f(b).mul(2.0f * inv * t))
                .add(new Vector3f(c).mul(t * t));
    }

    private static void drawSegment(Matrix4f matrix, VertexConsumer consumer,
                                    Vector3f a, Vector3f b, VoidAspectColorLoader.Color color,
                                    float alpha, float width) {
        Vector3f dir = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(-dir.z, 0.0f, dir.x);
        if (side.lengthSquared() < 0.000001f) {
            side.set(width, 0.0f, 0.0f);
        } else {
            side.normalize(width);
        }
        emitSegmentQuad(matrix, consumer, a, b, side, color, alpha);

        Vector3f cross = new Vector3f(dir).cross(side);
        if (cross.lengthSquared() > 0.000001f) {
            cross.normalize(width * 0.72f);
            emitSegmentQuad(matrix, consumer, a, b, cross, color, alpha * 0.70f);
        }
    }

    private static void emitSegmentQuad(Matrix4f matrix, VertexConsumer consumer,
                                        Vector3f a, Vector3f b, Vector3f side,
                                        VoidAspectColorLoader.Color color, float alpha) {
        vertex(matrix, consumer, new Vector3f(a).add(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(a).sub(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(b).sub(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(b).add(side), color, alpha);
    }

    private static void drawSpark(Matrix4f matrix, VertexConsumer consumer, Vector3f p,
                                  VoidAspectColorLoader.Color color, float alpha, float radius) {
        Vector3f x = new Vector3f(radius, 0.0f, 0.0f);
        Vector3f y = new Vector3f(0.0f, radius, 0.0f);
        vertex(matrix, consumer, new Vector3f(p).sub(x), color, alpha);
        vertex(matrix, consumer, new Vector3f(p).add(y), color, alpha);
        vertex(matrix, consumer, new Vector3f(p).add(x), color, alpha);
        vertex(matrix, consumer, new Vector3f(p).sub(y), color, alpha);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer, Vector3f point,
                               VoidAspectColorLoader.Color color, float alpha) {
        float r = Math.min(1.0f, color.rf() * 0.95f + 0.06f);
        float g = Math.min(1.0f, color.gf() * 0.95f + 0.06f);
        float b = Math.min(1.0f, color.bf() * 0.95f + 0.08f);
        consumer.addVertex(matrix, point.x, point.y, point.z)
                .setColor(r, g, b, Math.max(0.0f, Math.min(1.0f, alpha)));
    }
}
