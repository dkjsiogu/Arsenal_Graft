package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** HUD strip for active rift rituals. */
public final class RiftHudRenderer {
    static final int HUD_W = 164;
    static final int HUD_H = 68;
    static final int RIGHT_MARGIN = 10;
    static final int BOTTOM_MARGIN = 12;
    static final int TEXT_X = 6;
    static final int PHASE_X = 86;
    static final int METRIC_BAR_X = 74;
    static final int METRIC_BAR_W = 78;
    static final int BOTTOM_RIGHT_X = 92;

    private RiftHudRenderer() {
    }

    public static void render(GuiGraphics graphics, Minecraft mc) {
        if (mc.screen != null || !ClientRiftRitualState.shouldRender(mc)) {
            return;
        }
        RiftRitualVisualState state = ClientRiftRitualState.visual(mc, 0.0F);
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        int x = hudX(screenW);
        int y = hudY(screenW, screenH);

        ArsenalScreenStyle.drawInset(graphics, x, y, HUD_W, HUD_H);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_title"),
                x + TEXT_X, y + 5, state.primaryColor(), false);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_phase",
                        phaseName(state.phase().id())),
                x + PHASE_X, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

        drawMetric(graphics, mc, x + TEXT_X, y + 18, "gui.arsenalgraft.rift_extraction",
                state.extractionRate(), state.primaryColor());
        drawMetric(graphics, mc, x + TEXT_X, y + 30, "gui.arsenalgraft.rift_vessel",
                state.vesselFill(), state.accentColor());
        drawMetric(graphics, mc, x + TEXT_X, y + 42, "gui.arsenalgraft.rift_hud_integrity",
                state.altarIntegrity(),
                state.phase().dangerous() || state.altarIntegrity() < 0.45F
                        ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK);
        Component threatText = state.governorStability() > 0.05F
                ? Component.translatable("gui.arsenalgraft.rift_hud_stabilizing",
                ArsenalScreenStyle.percent(state.governorStability()))
                : state.vesselExposure() > 0.05F
                ? Component.translatable("gui.arsenalgraft.rift_hud_vessel_open",
                        ArsenalScreenStyle.percent(state.vesselExposure()))
                : Component.translatable("gui.arsenalgraft.rift_hud_threat", state.backlashThreat());
        int threatColor = state.governorStability() > 0.05F
                ? RiftPalette.GOVERNOR_BLUE
                : state.vesselExposure() > 0.05F || state.phase().dangerous()
                ? ArsenalScreenStyle.DANGER
                : ArsenalScreenStyle.TEXT_DIM;
        graphics.drawString(mc.font, threatText, x + TEXT_X, y + 55, threatColor, false);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_depletion",
                        Component.translatable(state.depletionBand().translationKey()),
                        ArsenalScreenStyle.percent(state.dimensionDepletion())),
                x + BOTTOM_RIGHT_X, y + 55, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private static void drawMetric(GuiGraphics graphics, Minecraft mc, int x, int y,
                                   String key, float progress, int color) {
        graphics.drawString(mc.font, Component.translatable(key, ArsenalScreenStyle.percent(progress)),
                x, y, ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawProgressBar(graphics, x + METRIC_BAR_X - TEXT_X, y - 1,
                METRIC_BAR_W, 8, progress, color);
    }

    private static Component phaseName(String id) {
        return Component.translatable("gui.arsenalgraft.rift_phase_" + id);
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }

    static int hudX(int screenW) {
        return Math.max(8, screenW - HUD_W - RIGHT_MARGIN);
    }

    static int hudY(int screenH) {
        return Math.max(10, screenH - HUD_H - BOTTOM_MARGIN);
    }

    static int hudY(int screenW, int screenH) {
        int x = hudX(screenW);
        int centerX = screenW / 2;
        if (x < centerX + 180) {
            return Math.max(10, screenH - HUD_H - 116);
        }
        return hudY(screenH);
    }
}
