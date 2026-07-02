package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Terminal page for the rift warding ritual. */
public class RiftPanel extends ArsenalPanel {
    public RiftPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 0), "gui.arsenalgraft.rift_start_mechanical",
                RiftRitualActionPacket.Action.START_MECHANICAL, ArsenalScreenStyle.ACCENT);
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 1), "gui.arsenalgraft.rift_start_magic",
                RiftRitualActionPacket.Action.START_MAGIC, 0xFF8F6EE8);
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 2), "gui.arsenalgraft.rift_start_bio",
                RiftRitualActionPacket.Action.START_SURVIVAL, 0xFFB86A70);
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 3), "gui.arsenalgraft.rift_start_hybrid",
                RiftRitualActionPacket.Action.START_HYBRID, 0xFFE1C46A);
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.interruptX(screen.rightEdge()),
                screen.footerY(),
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_interrupt"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.INTERRUPT)),
                ArsenalScreenStyle.DANGER));
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.maintainX(screen.rightEdge()),
                screen.footerY(),
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_maintain"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.MAINTAIN)),
                ArsenalScreenStyle.OK));
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.returnX(screen.rightEdge()),
                screen.footerY(),
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_return"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.RETURN)),
                ArsenalScreenStyle.ACCENT));
    }

    private void routeButton(int bx, String key, RiftRitualActionPacket.Action action, int color) {
        screen.addWidget(ArsenalButton.of(
                bx,
                screen.footerY(),
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable(key),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(action)),
                color));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        RiftRitualVisualState state = ClientRiftRitualState.visual(Minecraft.getInstance(), partialTick);

        int leftW = 138;
        drawStatusStack(g, state, x + 8, y + 8, leftW);
        drawBars(g, state, x + leftW + 16, y + 8, w - leftW - 24);
        drawHostsAndWarnings(g, state, x + leftW + 16, y + 74, w - leftW - 24);
    }

    private void drawStatusStack(GuiGraphics g, RiftRitualVisualState state, int sx, int sy, int sw) {
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_status"),
                sx, sy, state.primaryColor(), false);
        sy += 14;
        line(g, sx, sy, "gui.arsenalgraft.rift_dimension",
                Component.literal(state.dimensionKey().toString()), ArsenalScreenStyle.TEXT_DIM);
        sy += 12;
        line(g, sx, sy, "gui.arsenalgraft.rift_route",
                Component.translatable("gui.arsenalgraft.rift_route_" + state.route().id()),
                state.primaryColor());
        sy += 12;
        line(g, sx, sy, "gui.arsenalgraft.rift_phase",
                Component.translatable("gui.arsenalgraft.rift_phase_" + state.phase().id()),
                phaseColor(state.phase(), state.primaryColor()));
        sy += 14;
        ArsenalScreenStyle.drawProgressBar(g, sx, sy, sw, 8, state.altarIntegrity(),
                state.phase().dangerous() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK);
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_integrity",
                        percent(state.altarIntegrity())),
                sx, sy + 12, ArsenalScreenStyle.TEXT_FAINT, false);
    }

    private void drawBars(GuiGraphics g, RiftRitualVisualState state, int bx, int by, int bw) {
        metric(g, bx, by, bw, "gui.arsenalgraft.rift_extraction", state.extractionRate(), state.primaryColor());
        metric(g, bx, by + 22, bw, "gui.arsenalgraft.rift_vessel", state.vesselFill(), state.accentColor());
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_depletion",
                        Component.translatable(state.depletionBand().translationKey()),
                        percent(state.dimensionDepletion())),
                bx, by + 44, ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawProgressBar(g, bx, by + 54, bw, 8, state.dimensionDepletion(),
                state.phase().dangerous() ? ArsenalScreenStyle.DANGER : state.primaryColor());
    }

    private void drawHostsAndWarnings(GuiGraphics g, RiftRitualVisualState state, int bx, int by, int bw) {
        ArsenalScreenStyle.drawCard(g, bx, by, bw, 58, state.phase().dangerous());
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_threat",
                        state.backlashThreat()),
                bx + 7, by + 6, state.phase().dangerous() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM,
                false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_hosts",
                        state.deployedHosts()),
                bx + 7, by + 18, ArsenalScreenStyle.TEXT_FAINT, false);
        Component linkState = Component.translatable(state.deployedHosts() > 0
                ? "gui.arsenalgraft.rift_host_link_active"
                : "gui.arsenalgraft.rift_host_link_inactive");
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_host_link", linkState),
                bx + 7, by + 30, state.deployedHosts() > 0 ? state.accentColor() : ArsenalScreenStyle.TEXT_FAINT,
                false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_host_routes"),
                bx + 7, by + 42, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private void metric(GuiGraphics g, int x, int y, int w, String key, float value, int color) {
        g.drawString(font, Component.translatable(key, percent(value)), x, y, ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawProgressBar(g, x, y + 10, w, 8, value, color);
    }

    private void line(GuiGraphics g, int x, int y, String key, Component value, int color) {
        g.drawString(font, Component.translatable(key, value), x, y, color, false);
    }

    private int phaseColor(RiftRitualPhase phase, int fallback) {
        if (phase == RiftRitualPhase.INACTIVE) {
            return ArsenalScreenStyle.TEXT_FAINT;
        }
        if (phase.dangerous()) {
            return ArsenalScreenStyle.DANGER;
        }
        return fallback;
    }

    private static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }
}
