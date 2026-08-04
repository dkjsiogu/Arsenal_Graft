package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualStructure;
import com.arsenalgraft.rift.RiftRitualStructureScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;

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
        int actionY = RiftPanelLayout.actionY(screen.footerY());
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.interruptX(screen.rightEdge()),
                actionY,
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_interrupt"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.INTERRUPT)),
                ArsenalScreenStyle.DANGER));
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.stabilizeX(screen.rightEdge()),
                actionY,
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_stabilize"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.STABILIZE)),
                0xFF9FD8FF));
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.maintainX(screen.rightEdge()),
                actionY,
                RiftPanelLayout.BUTTON_W,
                ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.rift_maintain"),
                button -> PacketDistributor.sendToServer(new RiftRitualActionPacket(
                        RiftRitualActionPacket.Action.MAINTAIN)),
                ArsenalScreenStyle.OK));
        screen.addWidget(ArsenalButton.of(
                RiftPanelLayout.returnX(screen.rightEdge()),
                actionY,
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

        int rightX = RiftPanelLayout.rightColumnX(x);
        int rightW = RiftPanelLayout.rightColumnW(w);
        int layoutTop = y + RiftPanelLayout.HOST_CARD_Y_OFFSET + RiftPanelLayout.HOST_CARD_H + 6;
        drawStatusStack(g, state, x + 8, y + 8, RiftPanelLayout.STATUS_COLUMN_W);
        drawBars(g, state, rightX, y + 8, rightW);
        drawHostsAndWarnings(g, state, rightX, RiftPanelLayout.hostCardY(y), rightW);
        drawBlueprint(g, state, x + 8, layoutTop, w - 16);
    }

    /** 据点布置蓝图:按 {@link RiftRitualStructureScanner} 的 OFFSETS 列出每类外设相对坐标与已放/缺。 */
    private void drawBlueprint(GuiGraphics g, RiftRitualVisualState state, int bx, int by, int bw) {
        RiftRitualStructure structure = state.structure();
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_blueprint"),
                bx, by, ArsenalScreenStyle.ACCENT, false);
        int cy = by + 12;
        if (structure.completeStronghold()) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.rift_blueprint_complete"),
                    bx + 120, by, ArsenalScreenStyle.OK, false);
        }
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_vessel",
                        "rift_vessel", pos(RiftRitualStructureScanner.VESSEL_OFFSETS[0]),
                        structure.vesselNodes(), 1),
                bx + 4, cy, structure.vesselNodes() >= 1 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        cy += 10;
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_pipe",
                        "rift_pipeline_node", "±1/0/0, 0/0/±1", structure.pipelineNodes(), 4),
                bx + 4, cy, structure.pipelineNodes() >= 4 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        cy += 10;
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_boundary",
                        "rift_boundary_pylon", "±2/0/±2", structure.boundaryNodes(), 4),
                bx + 4, cy, structure.boundaryNodes() >= 4 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        cy += 10;
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_host",
                        "rift_host_deployment_node", "0/0/±3", structure.hostDeploymentNodes(), 2),
                bx + 4, cy, structure.hostDeploymentNodes() >= 2 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        cy += 10;
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_maintenance",
                        "rift_maintenance_table", pos(RiftRitualStructureScanner.MAINTENANCE_OFFSETS[0]),
                        structure.maintenanceNodes(), 1),
                bx + 4, cy, structure.maintenanceNodes() >= 1 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        cy += 10;
        g.drawString(font, blueprintLine("gui.arsenalgraft.rift_blueprint_stabilizer",
                        "rift_stabilizer_node", pos(RiftRitualStructureScanner.STABILIZER_OFFSETS[0]),
                        structure.stabilizerNodes(), 1),
                bx + 4, cy, structure.stabilizerNodes() >= 1 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
    }

    private String blueprintLine(String key, String block, String relPos, int have, int need) {
        return Component.translatable(key,
                Component.literal(relPos), have, need).getString();
    }

    private static String pos(net.minecraft.core.BlockPos offset) {
        return offset.getX() + "/" + offset.getY() + "/" + offset.getZ();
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
        RiftRitualStructure structure = state.structure();
        int structureColor = structure.completeStronghold() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure",
                        structure.footprintBlocks(), structure.connectedNodes()),
                sx, sy + 24, structureColor, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure_nodes",
                        structure.pipelineNodes(), structure.boundaryNodes(),
                        structure.hostDeploymentNodes(), structure.maintenanceNodes(),
                        structure.stabilizerNodes()),
                sx, sy + 36, ArsenalScreenStyle.TEXT_FAINT, false);
        // 软数值摘要:让玩家看见外设在位数换来的实际倍率(抽取/威胁)。
        int tuningColor = structure.completeStronghold() ? ArsenalScreenStyle.OK
                : structure.threatMultiplier() > 1.25F ? ArsenalScreenStyle.DANGER
                : ArsenalScreenStyle.ACCENT;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure_tuning",
                        Math.round(structure.extractionMultiplier() * 100.0F),
                        Math.round(structure.threatMultiplier() * 100.0F)),
                sx, sy + 48, tuningColor, false);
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
        ArsenalScreenStyle.drawCard(g, bx, by, bw, RiftPanelLayout.HOST_CARD_H, state.phase().dangerous());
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
        List<BodyHostEntity> hosts = visibleHosts();
        if (state.deployedHosts() > 0 && hosts.isEmpty()) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.rift_host_syncing"),
                    bx + 7, by + 44, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        if (hosts.isEmpty()) {
            Component bottom = state.governorStability() > 0.05F
                    ? Component.translatable("gui.arsenalgraft.rift_governor_stability",
                    percent(state.governorStability()))
                    : state.vesselExposure() > 0.05F
                    ? Component.translatable("gui.arsenalgraft.rift_vessel_open",
                    percent(state.vesselExposure()))
                    : Component.translatable("gui.arsenalgraft.rift_host_routes");
            g.drawString(font, bottom, bx + 7, by + 44,
                    state.governorStability() > 0.05F
                            ? 0xFF9FD8FF
                            : state.vesselExposure() > 0.05F ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM,
                    false);
            return;
        }
        for (int i = 0; i < Math.min(RiftPanelLayout.HOST_ROWS_VISIBLE, hosts.size()); i++) {
            BodyHostEntity host = hosts.get(i);
            Component name = Component.translatable(RiftPanelLayout.hostShortNameKey(
                    host.bodyHostSpec().entityId()));
            Component mode = Component.translatable(host.hasRecentNeuralRelayPulse()
                    ? "gui.arsenalgraft.rift_host_relay_short"
                    : "gui.arsenalgraft.rift_host_autonomous_short");
            Component row = Component.translatable("gui.arsenalgraft.rift_host_row",
                    i + 1, name, percent(hostHealth(host)), mode);
            g.drawString(font, row, bx + 7, by + 44 + i * 10, hostColor(host), false);
        }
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

    private static float hostHealth(BodyHostEntity host) {
        float max = host.getMaxHealth();
        return max <= 0.0F ? 0.0F : host.getHealth() / max;
    }

    private static int hostColor(BodyHostEntity host) {
        return switch (host.bodyHostSpec().hostType()) {
            case MAGIC_GOLEM -> 0xFFB8A2FF;
            case MECHANICAL_AUTOMATON -> 0xFFFFB247;
            case FLESH_GOLEM -> 0xFFB86A70;
            case PLAYER_BODY -> 0xFFD8F4FF;
        };
    }

    private static List<BodyHostEntity> visibleHosts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return List.of();
        }
        AABB area = AABB.ofSize(mc.player.position(), 128.0D, 32.0D, 128.0D);
        return mc.level.getEntitiesOfClass(BodyHostEntity.class, area,
                        host -> host.isAlive() && !host.isRemoved())
                .stream()
                .sorted(Comparator.comparingDouble(host -> host.distanceToSqr(mc.player)))
                .limit(RiftPanelLayout.HOST_ROWS_VISIBLE)
                .toList();
    }
}
