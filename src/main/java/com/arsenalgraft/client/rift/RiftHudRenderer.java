package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.GeneticClient;
import com.arsenalgraft.client.RangedWeaponClient;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.hud.HudLayout;
import com.arsenalgraft.client.hud.HudSkin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 镇守仪式 HUD。
 *
 * <p>位置从“右下角固定，和中心安全区冲突就整块上跳”改为右侧状态栈的最上层：武器与基因
 * 面板在下，镇守在上，三者共用一个宽度和右缘，仪式进行中不会互相压字。真正需要抢注意力
 * 的只有受击/临界，仪表本身保持低对比。</p>
 */
public final class RiftHudRenderer {
    static final int HUD_W = HudLayout.RIGHT_W;
    static final int HUD_H = HudLayout.RIFT_PANEL_H;
    /** 兼容旧调用点；实际右缘统一由 {@link HudLayout#rightX(int)} 决定。 */
    static final int RIGHT_MARGIN = HudLayout.MARGIN;
    /** 兼容旧调用点；实际底边统一由 {@link HudLayout#RAIL_BOTTOM} 决定。 */
    static final int BOTTOM_MARGIN = HudLayout.RAIL_BOTTOM;
    static final int TEXT_X = 6;
    static final int PHASE_X = 78;
    static final int METRIC_BAR_X = 74;
    static final int METRIC_BAR_W = 68;
    static final int BOTTOM_RIGHT_X = 78;

    private RiftHudRenderer() {
    }

    public static void render(GuiGraphics graphics, Minecraft mc) {
        if (mc.screen != null || !ClientRiftRitualState.shouldRender(mc)) {
            return;
        }
        RiftRitualVisualState state = ClientRiftRitualState.visual(mc, 0.0F);
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        int weapons = mc.player == null ? 0 : RangedWeaponClient.activeCount(mc.player);
        boolean genetic = mc.player != null && GeneticClient.present(mc.player);
        int x = hudX(screenW);
        int y = hudY(screenH, weapons, genetic);

        HudSkin.panel(graphics, x, y, HUD_W, HUD_H);
        HudSkin.icon(graphics, HudSkin.ICON_RIFT, x + 6, y + 3, 16);
        graphics.drawString(mc.font, trimmed(mc, Component.translatable("gui.arsenalgraft.rift_hud_title"),
                        PHASE_X - 27 - 4), x + 27, y + 5, state.primaryColor(), false);
        graphics.drawString(mc.font, trimmed(mc, Component.translatable("gui.arsenalgraft.rift_hud_phase",
                        phaseName(state.phase().id())), HUD_W - PHASE_X - 4),
                x + PHASE_X, y + 5, ArsenalScreenStyle.TEXT_DIM, false);

        drawMetric(graphics, mc, x + TEXT_X, y + 20, "gui.arsenalgraft.rift_extraction",
                state.extractionRate(), state.primaryColor());
        drawMetric(graphics, mc, x + TEXT_X, y + 32, "gui.arsenalgraft.rift_vessel",
                state.vesselFill(), state.accentColor());
        drawMetric(graphics, mc, x + TEXT_X, y + 44, "gui.arsenalgraft.rift_hud_integrity",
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
        graphics.drawString(mc.font, trimmed(mc, threatText, BOTTOM_RIGHT_X - TEXT_X - 4),
                x + TEXT_X, y + 56, threatColor, false);
        graphics.drawString(mc.font, trimmed(mc, Component.translatable("gui.arsenalgraft.rift_hud_depletion",
                        Component.translatable(state.depletionBand().translationKey()),
                        ArsenalScreenStyle.percent(state.dimensionDepletion())),
                        HUD_W - BOTTOM_RIGHT_X - 4),
                x + BOTTOM_RIGHT_X, y + 56, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private static void drawMetric(GuiGraphics graphics, Minecraft mc, int x, int y,
                                   String key, float progress, int color) {
        Component label = Component.translatable(key, ArsenalScreenStyle.percent(progress));
        graphics.drawString(mc.font,
                trimmed(mc, label, METRIC_BAR_X - TEXT_X - 2),
                x, y, ArsenalScreenStyle.TEXT_DIM, false);
        HudSkin.bar(graphics, x + METRIC_BAR_X - TEXT_X, y - 1, METRIC_BAR_W, 8, progress, color);
    }

    private static String trimmed(Minecraft mc, Component text, int width) {
        return ClientTextUtil.trimToWidth(mc.font, text.getString(), Math.max(1, width));
    }

    private static Component phaseName(String id) {
        return Component.translatable("gui.arsenalgraft.rift_phase_" + id);
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }

    static int hudX(int screenW) {
        return HudLayout.rightX(screenW);
    }

    static int hudY(int screenH) {
        return HudLayout.riftY(screenH, 0, false);
    }

    /** 兼容两参调用：假定没有武器/基因面板，供静态几何检查。 */
    static int hudY(int screenW, int screenH) {
        return hudY(screenH);
    }

    /** 有武器与基因面板时的真实 y；渲染与验收共用。 */
    static int hudY(int screenH, int weaponCount, boolean geneticPresent) {
        return HudLayout.riftY(screenH, weaponCount, geneticPresent);
    }
}
