package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** 术式与法身共用的金紫刻环，使用已有能量顶点原语。 */
final class ArcaneGlyphRenderer {
    static final EnergyVfxPrimitives.GlowColor GOLD = EnergyVfxPrimitives.argb(0xFFEAD27B);
    static final EnergyVfxPrimitives.GlowColor VIOLET = EnergyVfxPrimitives.argb(0xFFB39CFF);
    static final EnergyVfxPrimitives.GlowColor WHITE = EnergyVfxPrimitives.argb(0xFFF5ECFF);

    private ArcaneGlyphRenderer() {}

    static void ring(PoseStack pose, MultiBufferSource buffer, float radius, float y, float rotation,
                     float alpha, EnergyVfxPrimitives.GlowColor color, boolean glyphs) {
        var consumer = buffer.getBuffer(RenderType.lightning());
        var matrix = pose.last().pose();
        for (int i = 0; i < 48; i++) {
            float a = rotation + i * (float) Math.PI / 24;
            float b = rotation + (i + 1) * (float) Math.PI / 24;
            line(matrix, consumer, (float) Math.cos(a) * radius, y, (float) Math.sin(a) * radius,
                    (float) Math.cos(b) * radius, y, (float) Math.sin(b) * radius, color, alpha, 0.022f);
            if (glyphs && i % 4 == 0) {
                float inner = radius * 0.83f;
                line(matrix, consumer, (float) Math.cos(a) * inner, y, (float) Math.sin(a) * inner,
                        (float) Math.cos(a) * radius, y, (float) Math.sin(a) * radius, color, alpha, 0.035f);
                line(matrix, consumer, (float) Math.cos(a) * inner, y, (float) Math.sin(a) * inner,
                        (float) Math.cos(a + 0.1f) * inner, y, (float) Math.sin(a + 0.1f) * inner, color, alpha, 0.035f);
            }
        }
    }

    static void line(Matrix4f matrix, VertexConsumer consumer, float x0, float y0, float z0,
                     float x1, float y1, float z1, EnergyVfxPrimitives.GlowColor color, float alpha, float width) {
        EnergyVfxPrimitives.crossSegment(matrix, consumer, x0, y0, z0, x1, y1, z1, color, alpha, width);
    }
}
