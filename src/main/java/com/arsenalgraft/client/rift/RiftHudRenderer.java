package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.rift.RiftRitualPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** HUD strip for active rift rituals. */
public final class RiftHudRenderer {
    private static final int HUD_W = 132;
    private static final int HUD_H = 56;

    private RiftHudRenderer() {
    }

    public static void render(GuiGraphics graphics, Minecraft mc) {
        if (mc.screen != null || !ClientRiftRitualState.shouldRender(mc)) {
            return;
        }
        RiftRitualVisualState state = ClientRiftRitualState.visual(mc, 0.0F);
        renderWorldTint(graphics, mc, state);
        int x = Math.max(8, mc.getWindow().getGuiScaledWidth() - HUD_W - 10);
        int y = Math.max(10, mc.getWindow().getGuiScaledHeight() - HUD_H - 12);

        ArsenalScreenStyle.drawInset(graphics, x, y, HUD_W, HUD_H);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_title"),
                x + 6, y + 5, state.primaryColor(), false);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_phase",
                        phaseName(state.phase().id())),
                x + 66, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

        drawMetric(graphics, mc, x + 6, y + 18, "gui.arsenalgraft.rift_extraction",
                state.extractionRate(), state.primaryColor());
        drawMetric(graphics, mc, x + 6, y + 30, "gui.arsenalgraft.rift_vessel",
                state.vesselFill(), state.accentColor());
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_threat",
                        state.backlashThreat()),
                x + 6, y + 43, state.phase().dangerous() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM,
                false);
        graphics.drawString(mc.font, Component.translatable("gui.arsenalgraft.rift_hud_depletion",
                        Component.translatable(state.depletionBand().translationKey()),
                        percent(state.dimensionDepletion())),
                x + 68, y + 43, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private static void renderWorldTint(GuiGraphics graphics, Minecraft mc, RiftRitualVisualState state) {
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        if (state.phase() == RiftRitualPhase.RETURNING) {
            graphics.fill(0, 0, width, height, 0x22173C2A);
            int bandY = Math.max(12, height / 5);
            graphics.fill(0, bandY, width, bandY + 2, 0x6676B06A);
            graphics.fill(0, height - bandY, width, height - bandY + 2, 0x4476B06A);
            return;
        }
        if (state.dimensionDepletion() >= 0.85F) {
            graphics.fill(0, 0, width, height, 0x6610141E);
            graphics.fill(0, 0, width, Math.max(10, height / 6), 0x77202434);
        } else if (state.dimensionDepletion() >= 0.55F) {
            graphics.fill(0, 0, width, height, 0x33121A28);
        }
    }

    private static void drawMetric(GuiGraphics graphics, Minecraft mc, int x, int y,
                                   String key, float progress, int color) {
        graphics.drawString(mc.font, Component.translatable(key, percent(progress)),
                x, y, ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawProgressBar(graphics, x + 58, y - 1, 62, 8, progress, color);
    }

    private static Component phaseName(String id) {
        return Component.translatable("gui.arsenalgraft.rift_phase_" + id);
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }
}
