package com.arsenalgraft.client.renderer;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** 临床手术暗角与不可逆同化色差边缘覆层渲染。 */
@OnlyIn(Dist.CLIENT)
public final class SurgeryVignetteRenderer {

    private static final long SURGERY_DURATION_MS = 3500L;
    private static final long ASSIMILATION_DURATION_MS = 4000L;

    private static long surgeryStartMs;
    private static boolean surgeryImplant;
    private static long assimilationStartMs;
    private static long pulseStartMs;
    private static long pulseDurationMs;
    private static int pulseRgb;
    private static float pulseMaxAlpha;
    private static int pulseThickness;

    private SurgeryVignetteRenderer() {}

    public static void triggerSurgery(boolean implant) {
        surgeryStartMs = Util.getMillis();
        surgeryImplant = implant;
    }

    public static void triggerAssimilation() {
        assimilationStartMs = Util.getMillis();
    }

    public static void triggerEdgePulse(int rgb, float maxAlpha, long durationMs, int thickness) {
        pulseStartMs = Util.getMillis();
        pulseRgb = rgb & 0xFFFFFF;
        pulseMaxAlpha = Math.max(0.0F, Math.min(1.0F, maxAlpha));
        pulseDurationMs = Math.max(1L, durationMs);
        pulseThickness = Math.max(1, thickness);
    }

    public static void render(GuiGraphics g, Minecraft mc) {
        long now = Util.getMillis();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();

        if (surgeryStartMs > 0L) {
            long elapsed = now - surgeryStartMs;
            if (elapsed >= SURGERY_DURATION_MS) {
                surgeryStartMs = 0L;
            } else {
                float t = elapsed / (float) SURGERY_DURATION_MS;
                float heartbeat = 0.72F + 0.28F * (float) Math.sin(t * Math.PI * 6.0D);
                float alpha = (1.0F - t) * 0.58F * heartbeat;
                int rgb = surgeryImplant ? 0x160409 : 0x090D18;
                drawVignetteFrame(g, w, h, rgb, alpha, 46);
            }
        }

        if (assimilationStartMs > 0L) {
            long elapsed = now - assimilationStartMs;
            if (elapsed >= ASSIMILATION_DURATION_MS) {
                assimilationStartMs = 0L;
            } else {
                float t = elapsed / (float) ASSIMILATION_DURATION_MS;
                float wave = (float) Math.sin(t * Math.PI * 5.0D);
                float alpha = (1.0F - t) * 0.44F;
                drawVignetteFrame(g, w, h, 0x2CE8FF, alpha * (0.65F + 0.35F * Math.max(0.0F, wave)), 34);
                drawVignetteFrame(g, w, h, 0xC85CFF, alpha * (0.55F + 0.45F * Math.max(0.0F, -wave)), 20);
            }
        }

        if (pulseStartMs > 0L) {
            long elapsed = now - pulseStartMs;
            if (elapsed >= pulseDurationMs) {
                pulseStartMs = 0L;
            } else {
                float t = elapsed / (float) pulseDurationMs;
                float alpha = pulseMaxAlpha * (1.0F - t) * (1.0F - t);
                drawVignetteFrame(g, w, h, pulseRgb, alpha, pulseThickness);
            }
        }
    }

    private static void drawVignetteFrame(GuiGraphics g, int w, int h, int rgb, float alpha, int thickness) {
        int bands = 4;
        int step = Math.max(2, thickness / bands);
        for (int i = 0; i < bands; i++) {
            float bandAlpha = alpha * (1.0F - i / (float) bands);
            int a = Math.max(0, Math.min(255, Math.round(bandAlpha * 255.0F)));
            if (a <= 0) continue;
            int color = (a << 24) | (rgb & 0xFFFFFF);
            int inset = i * step;
            g.fill(inset, inset, w - inset, inset + step, color);
            g.fill(inset, h - inset - step, w - inset, h - inset, color);
            g.fill(inset, inset + step, inset + step, h - inset - step, color);
            g.fill(w - inset - step, inset + step, w - inset, h - inset - step, color);
        }
    }
}
