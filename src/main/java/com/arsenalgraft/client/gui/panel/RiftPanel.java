package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftPalette;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.entity.BodyHostEntity;
import com.arsenalgraft.network.RiftRitualActionPacket;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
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
    private int scroll;
    private int contentHeight;
    public RiftPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 0), "gui.arsenalgraft.rift_start_mechanical",
                RiftRitualActionPacket.Action.START_MECHANICAL, ArsenalScreenStyle.ACCENT);
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 1), "gui.arsenalgraft.rift_start_magic",
                RiftRitualActionPacket.Action.START_MAGIC, RiftRitualRoute.MAGIC.accentColor());
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 2), "gui.arsenalgraft.rift_start_bio",
                RiftRitualActionPacket.Action.START_SURVIVAL, RiftRitualRoute.SURVIVAL.accentColor());
        routeButton(RiftPanelLayout.routeX(screen.leftPos(), 3), "gui.arsenalgraft.rift_start_hybrid",
                RiftRitualActionPacket.Action.START_HYBRID, RiftRitualRoute.HYBRID.primaryColor());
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
                RiftPalette.GOVERNOR_BLUE));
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
        int viewportH = RiftPanelLayout.viewportHeight(y, h, screen.footerY());
        int top = y - scroll;
        g.enableScissor(x + 1, y + 1, x + w - 5, y + viewportH);
        int statusEnd = drawStatusStack(g, state, x + 8, top + 8, RiftPanelLayout.STATUS_COLUMN_W);
        drawBars(g, state, rightX, top + 8, rightW);
        drawHostsAndWarnings(g, state, rightX, RiftPanelLayout.hostCardY(top), rightW);
        contentHeight = drawBlueprint(g, state, x + 8, statusEnd + 4, RiftPanelLayout.STATUS_COLUMN_W) - top + 6;
        g.disableScissor();
        ArsenalScreenStyle.drawScrollbar(g, x + w - 4, y + 2, viewportH - 4, scroll, contentHeight);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int viewportH = RiftPanelLayout.viewportHeight(y, h, screen.footerY());
        if (mouseX < x || mouseX >= x + w || mouseY < y || mouseY >= y + viewportH) return false;
        scroll = net.minecraft.util.Mth.clamp(scroll - (int) (scrollY * 18), 0, Math.max(0, contentHeight - viewportH));
        return true;
    }

    /** 六类外设坐标按实际字体换行；返回最终内容底边供滚动预算使用。 */
    private int drawBlueprint(GuiGraphics g, RiftRitualVisualState state, int bx, int by, int bw) {
        RiftRitualStructure structure = state.structure();
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_blueprint"),
                bx, by, ArsenalScreenStyle.ACCENT, false);
        int cy = by + 12;
        cy = drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_vessel",
                pos(RiftRitualStructureScanner.VESSEL_OFFSETS[0]), structure.vesselNodes(), 1);
        cy = drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_pipe",
                offsetsRel(RiftRitualStructureScanner.PIPELINE_OFFSETS), structure.pipelineNodes(), 4);
        cy = drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_boundary",
                offsetsRel(RiftRitualStructureScanner.BOUNDARY_OFFSETS), structure.boundaryNodes(), 4);
        cy = drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_host",
                offsetsRel(RiftRitualStructureScanner.HOST_DEPLOYMENT_OFFSETS), structure.hostDeploymentNodes(), 2);
        cy = drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_maintenance",
                pos(RiftRitualStructureScanner.MAINTENANCE_OFFSETS[0]), structure.maintenanceNodes(), 1);
        return drawBlueprintLine(g, bx, cy, bw, "gui.arsenalgraft.rift_blueprint_stabilizer",
                pos(RiftRitualStructureScanner.STABILIZER_OFFSETS[0]), structure.stabilizerNodes(), 1);
    }

    private int drawBlueprintLine(GuiGraphics g, int bx, int by, int bw, String key,
                                  String relPos, int have, int need) {
        int color = have >= need ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER;
        for (var line : font.split(Component.literal(blueprintLine(key, relPos, have, need)), bw)) {
            g.drawString(font, line, bx, by, color, false);
            by += 10;
        }
        return by;
    }

    private String blueprintLine(String key, String relPos, int have, int need) {
        return Component.translatable(key,
                Component.literal(relPos), have, need).getString();
    }

    private static String pos(net.minecraft.core.BlockPos offset) {
        return offset.getX() + "/" + offset.getY() + "/" + offset.getZ();
    }

    /** 多个偏移合并成 "±x/±z,±x/±z" 的展示串(与 Scanner 数据联动,避免硬编码失配)。 */
    private static String offsetsRel(net.minecraft.core.BlockPos[] offsets) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < offsets.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            net.minecraft.core.BlockPos offset = offsets[i];
            sb.append(offset.getX() >= 0 ? "+" : "").append(offset.getX());
            sb.append('/');
            sb.append(offset.getZ() >= 0 ? "+" : "").append(offset.getZ());
        }
        return sb.toString();
    }

    private int drawStatusStack(GuiGraphics g, RiftRitualVisualState state, int sx, int sy, int sw) {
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
        sy += 12;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_integrity",
                        ArsenalScreenStyle.percent(state.altarIntegrity())),
                sx, sy, ArsenalScreenStyle.TEXT_FAINT, false);
        sy += 12;
        RiftRitualStructure structure = state.structure();
        int structureColor = structure.completeStronghold() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure",
                        structure.footprintBlocks(), structure.connectedNodes()),
                sx, sy, structureColor, false);
        sy += 12;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure_nodes",
                        structure.pipelineNodes(), structure.boundaryNodes(),
                        structure.hostDeploymentNodes(), structure.maintenanceNodes(),
                        structure.stabilizerNodes()),
                sx, sy, ArsenalScreenStyle.TEXT_FAINT, false);
        sy += 12;
        int tuningColor = structure.completeStronghold() ? ArsenalScreenStyle.OK
                : structure.threatMultiplier() > 1.25F ? ArsenalScreenStyle.DANGER
                : ArsenalScreenStyle.ACCENT;
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_structure_tuning",
                        Math.round(structure.extractionMultiplier() * 100.0F),
                        Math.round(structure.threatMultiplier() * 100.0F)),
                sx, sy, tuningColor, false);
        return sy + 12;
    }

    private void drawBars(GuiGraphics g, RiftRitualVisualState state, int bx, int by, int bw) {
        metric(g, bx, by, bw, "gui.arsenalgraft.rift_extraction", state.extractionRate(), state.primaryColor());
        metric(g, bx, by + 22, bw, "gui.arsenalgraft.rift_vessel", state.vesselFill(), state.accentColor());
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_depletion",
                        Component.translatable(state.depletionBand().translationKey()),
                        ArsenalScreenStyle.percent(state.dimensionDepletion())),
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
                    ArsenalScreenStyle.percent(state.governorStability()))
                    : state.vesselExposure() > 0.05F
                    ? Component.translatable("gui.arsenalgraft.rift_vessel_open",
                    ArsenalScreenStyle.percent(state.vesselExposure()))
                    : Component.translatable("gui.arsenalgraft.rift_host_routes");
            g.drawString(font, bottom, bx + 7, by + 44,
                    state.governorStability() > 0.05F
                            ? RiftPalette.GOVERNOR_BLUE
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
                    i + 1, name, ArsenalScreenStyle.percent(host.healthRatio()), mode);
            g.drawString(font, row, bx + 7, by + 44 + i * 10, hostColor(host), false);
        }
    }

    private void metric(GuiGraphics g, int x, int y, int w, String key, float value, int color) {
        g.drawString(font, Component.translatable(key, ArsenalScreenStyle.percent(value)), x, y, ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawProgressBar(g, x, y + 10, w, 8, value, color);
    }

    private void line(GuiGraphics g, int x, int y, String key, Component value, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, Component.translatable(key, value).getString(),
                RiftPanelLayout.STATUS_COLUMN_W), x, y, color, false);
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


    private static int hostColor(BodyHostEntity host) {
        return host.bodyHostSpec().hostType().hostColor();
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
