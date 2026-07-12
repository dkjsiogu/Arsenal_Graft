package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Screen-space proxy for dimension-wide rift depletion and returning recovery. */
public final class RiftEnvironmentVisuals {
    private static final int COLD_WASH = 0xFF10141E;
    private static final int DESATURATION_WASH = 0xFF82858A;
    private static final int EDGE_DARK = 0xFF07090D;
    private static final int RETURNING_WASH = 0xFF173C2A;
    private static final int RETURNING_SEED = 0xFF76B06A;
    private static final int FAR_GLINT = 0xFFB6C1D6;
    /** 验收录制开关(与 autoshot 同源):生产路径短路 recordGlobal,消除每帧 Frame 分配。 */
    private static final boolean VALIDATION_RECORDING =
            com.arsenalgraft.client.RiftAcceptanceAutoShot.validationRecordingEnabled();

    private RiftEnvironmentVisuals() {
    }

    public static void render(GuiGraphics graphics, Minecraft mc) {
        if (mc.screen != null || mc.level == null || mc.player == null || !ClientRiftRitualState.shouldRender(mc)) {
            return;
        }
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        RiftRitualVisualState state = ClientRiftRitualState.visual(mc, 0.0F);
        EnvironmentFrame frame = frame(state, width, height, mc.player.tickCount);
        if (!frame.visible()) {
            return;
        }

        if (frame.depletionTintBands() > 0) {
            renderDepletionWash(graphics, width, height, frame);
        }
        if (frame.restorationBands() > 0) {
            renderReturningWash(graphics, width, height, frame);
        }
        if (frame.farGlints() > 0) {
            renderFarGlints(graphics, width, height, frame, state.primaryColor(), mc.player.tickCount);
        }
        if (frame.returningSeeds() > 0) {
            renderReturningSeeds(graphics, width, height, frame, mc.player.tickCount);
        }

        if (VALIDATION_RECORDING) {
            RiftEnvironmentVisualValidation.recordGlobal(state.route().visualSide(), state.phase(),
                    frame.depletionTintBands(), frame.farGlints(), frame.returningSeeds(),
                    frame.restorationBands(), mc.level.getGameTime());
        }
    }

    public static EnvironmentFrame frame(RiftRitualVisualState state, int width, int height, float ticks) {
        if (state == null || width <= 0 || height <= 0) {
            return EnvironmentFrame.NONE;
        }
        float depletion = clamp01(state.dimensionDepletion());
        if (state.phase() == RiftRitualPhase.RETURNING) {
            float restoration = 0.18F + depletion * 0.16F;
            int restorationBands = 3 + Math.round(depletion * 2.0F);
            int returningSeeds = 6 + Math.round(depletion * 6.0F);
            return new EnvironmentFrame(0, 0, returningSeeds, restorationBands,
                    0.0F, 0.0F, 0.0F, restoration, ticks);
        }
        if (depletion < 0.25F || state.phase() == RiftRitualPhase.INACTIVE) {
            return EnvironmentFrame.NONE;
        }

        int tintBands = depletion >= 0.85F ? 4 : depletion >= 0.55F ? 3 : 2;
        int farGlints = depletion >= 0.82F
                ? 8 + Math.round((depletion - 0.82F) * 12.0F)
                : depletion >= 0.55F ? 3 + Math.round((depletion - 0.55F) * 8.0F) : 0;
        float coldAlpha = 0.10F + depletion * 0.28F;
        float desaturationAlpha = depletion >= 0.85F ? 0.16F + (depletion - 0.85F) * 0.48F
                : depletion >= 0.55F ? 0.08F + (depletion - 0.55F) * 0.20F : 0.04F;
        float edgeAlpha = depletion >= 0.85F ? 0.30F + (depletion - 0.85F) * 0.42F
                : depletion >= 0.55F ? 0.15F + (depletion - 0.55F) * 0.25F : 0.06F;
        return new EnvironmentFrame(tintBands, farGlints, 0, 0,
                coldAlpha, desaturationAlpha, edgeAlpha, 0.0F, ticks);
    }

    private static void renderDepletionWash(GuiGraphics graphics, int width, int height,
                                            EnvironmentFrame frame) {
        graphics.fill(0, 0, width, height, argb(COLD_WASH, frame.coldAlpha()));
        graphics.fill(0, 0, width, height, argb(DESATURATION_WASH, frame.desaturationAlpha()));

        int skyBand = Math.max(12, height / 6);
        int groundBand = Math.max(10, height / 7);
        graphics.fill(0, 0, width, skyBand, argb(EDGE_DARK, frame.edgeAlpha()));
        graphics.fill(0, height - groundBand, width, height, argb(EDGE_DARK, frame.edgeAlpha() * 0.78F));
        if (frame.depletionTintBands() >= 4) {
            int edgeW = Math.max(8, width / 18);
            graphics.fill(0, 0, edgeW, height, argb(EDGE_DARK, frame.edgeAlpha() * 0.58F));
            graphics.fill(width - edgeW, 0, width, height, argb(EDGE_DARK, frame.edgeAlpha() * 0.58F));
        }
    }

    private static void renderReturningWash(GuiGraphics graphics, int width, int height,
                                            EnvironmentFrame frame) {
        graphics.fill(0, 0, width, height, argb(RETURNING_WASH, frame.restorationAlpha()));
        int upper = Math.max(14, height / 5);
        int lower = Math.max(18, height - height / 5);
        graphics.fill(0, upper, width, upper + 2, argb(RETURNING_SEED, frame.restorationAlpha() * 2.1F));
        graphics.fill(0, lower, width, lower + 2, argb(RETURNING_SEED, frame.restorationAlpha() * 1.7F));
        if (frame.restorationBands() >= 5) {
            int middle = height / 2;
            graphics.fill(0, middle, width, middle + 1, argb(RETURNING_SEED, frame.restorationAlpha() * 1.35F));
        }
    }

    private static void renderFarGlints(GuiGraphics graphics, int width, int height,
                                        EnvironmentFrame frame, int primaryColor, float ticks) {
        int horizon = Math.max(20, height / 3);
        int verticalRange = Math.max(16, height / 5);
        for (int i = 0; i < frame.farGlints(); i++) {
            int x = 12 + Math.round(wave(ticks, i, 0.021F) * Math.max(1, width - 24));
            int y = horizon + Math.round(wave(ticks, i + 31, 0.015F) * verticalRange);
            int radius = 2 + i % 3;
            float pulse = 0.36F + wave(ticks, i + 73, 0.035F) * 0.42F;
            int color = i % 2 == 0 ? primaryColor : FAR_GLINT;
            drawGlint(graphics, x, y, radius, argb(color, pulse));
        }
    }

    private static void renderReturningSeeds(GuiGraphics graphics, int width, int height,
                                             EnvironmentFrame frame, float ticks) {
        int bandTop = Math.max(18, height / 4);
        int verticalRange = Math.max(24, height / 3);
        for (int i = 0; i < frame.returningSeeds(); i++) {
            int x = 14 + Math.round(wave(ticks, i + 97, 0.018F) * Math.max(1, width - 28));
            int y = bandTop + Math.round(wave(ticks, i + 131, 0.012F) * verticalRange);
            int radius = 2 + i % 2;
            float alpha = 0.36F + wave(ticks, i + 167, 0.040F) * 0.44F;
            drawGlint(graphics, x, y, radius, argb(RETURNING_SEED, alpha));
        }
    }

    private static void drawGlint(GuiGraphics graphics, int x, int y, int radius, int color) {
        graphics.fill(x - radius, y, x + radius + 1, y + 1, color);
        graphics.fill(x, y - radius, x + 1, y + radius + 1, color);
        graphics.fill(x - 1, y - 1, x + 2, y + 2, argb(color, ((color >>> 24) & 0xFF) / 255.0F * 0.55F));
    }

    private static float wave(float ticks, int seed, float speed) {
        return 0.5F + 0.5F * (float) Math.sin(ticks * speed + seed * 1.6180339F);
    }

    private static int argb(int color, float alpha) {
        int a = Math.round(clamp01(alpha) * 255.0F);
        return a << 24 | color & 0x00FFFFFF;
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    public record EnvironmentFrame(
            int depletionTintBands,
            int farGlints,
            int returningSeeds,
            int restorationBands,
            float coldAlpha,
            float desaturationAlpha,
            float edgeAlpha,
            float restorationAlpha,
            float ticks
    ) {
        static final EnvironmentFrame NONE = new EnvironmentFrame(0, 0, 0, 0,
                0.0F, 0.0F, 0.0F, 0.0F, 0.0F);

        public boolean visible() {
            return depletionTintBands > 0 || farGlints > 0 || returningSeeds > 0 || restorationBands > 0;
        }
    }
}
