package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.network.HostModificationActionPacket;
import com.arsenalgraft.network.SelectBodyHostPacket;
import com.arsenalgraft.network.SyncHostConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 宿主标签 - 融合两套"宿主"语义。
 *
 * <p>上半"自身协议":为玩家自己选择身体协议(决定玩家身体容量档位)。
 * 下半"部署宿主":列出附近 16 格内的实体宿主,可给它们装/拆改造(原部署点右键的
 * {@code HostConfigScreen} 逻辑收敛到这里)。数据来自 {@link SyncHostConfigPacket}。
 */
public class HostsPanel extends ArsenalPanel {

    private static final BodyHostType[] PROTOCOL_ORDER = {
            BodyHostType.PLAYER_BODY,
            BodyHostType.MAGIC_GOLEM,
            BodyHostType.MECHANICAL_AUTOMATON,
            BodyHostType.FLESH_GOLEM
    };
    private static final int PROTOCOL_ROW_H = 22;
    private static final int PROTOCOL_ROW_GAP = 4;
    /** 协议行排 2 列,4 个类型 2×2,上半区(高 72)放得下。 */
    private static final int PROTOCOL_COLS = 2;

    // 部署宿主区
    private static final int LEFT_W = 148;
    private static final int GAP = 8;
    private static final int RIGHT_X = LEFT_W + GAP;
    private static final int ROW_H = 16;
    private static final int DEPLOY_TOP = 92;

    private final List<SyncHostConfigPacket.HostRow> hosts = new ArrayList<>();
    private int selectedHostId = -1;
    private int leftScroll = 0;
    private int rightScroll = 0;

    public HostsPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
    }

    /** 服务端下发宿主列表;面板已激活时展示这批宿主。 */
    public void accept(SyncHostConfigPacket packet) {
        hosts.clear();
        hosts.addAll(packet.hosts());
        if (selectedHostId != -1 && findHost(selectedHostId) == null) {
            selectedHostId = -1;
        }
        if (selectedHostId == -1 && !hosts.isEmpty()) {
            selectedHostId = hosts.get(0).hostId();
        }
    }

    private SyncHostConfigPacket.HostRow findHost(int hostId) {
        for (SyncHostConfigPacket.HostRow row : hosts) {
            if (row.hostId() == hostId) {
                return row;
            }
        }
        return null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 上半:自身协议
        ArsenalScreenStyle.drawInset(g, x, y, w, 72);
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_protocol"),
                x + 8, y + 4, ArsenalScreenStyle.ACCENT, false);
        BodyHostType selected = selectedType();
        g.drawString(font, Component.translatable("gui.arsenalgraft.selected_host",
                Component.translatable(selected.translationKey())), x + 120, y + 4,
                ArsenalScreenStyle.TEXT_DIM, false);
        int colW = (w - 16) / PROTOCOL_COLS;
        int rowY = y + 18;
        for (int i = 0; i < PROTOCOL_ORDER.length; i++) {
            BodyHostType type = PROTOCOL_ORDER[i];
            int col = i % PROTOCOL_COLS;
            int row = i / PROTOCOL_COLS;
            int rowX = x + 8 + col * colW;
            int ry = y + 18 + row * (PROTOCOL_ROW_H + PROTOCOL_ROW_GAP);
            renderProtocolRow(g, mouseX, mouseY, type, rowX, ry, colW, type == selected);
        }
        ArsenalScreenStyle.drawSeparator(g, x + 8, y + 74, w - 16);

        // 下半:部署宿主
        renderDeploySection(g, mouseX, mouseY);
    }

    private void renderProtocolRow(GuiGraphics g, int mouseX, int mouseY, BodyHostType type,
                                   int rowX, int rowY, int rowW, boolean selected) {
        BodyHostProfile profile = BodyHostProfile.forType(type);
        boolean hovered = contains(mouseX, mouseY, rowX, rowY, rowW, PROTOCOL_ROW_H);
        ArsenalScreenStyle.drawListRow(g, rowX, rowY, rowW, PROTOCOL_ROW_H, selected, hovered,
                selected ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);
        int textX = rowX + 8;
        g.drawString(font, ClientTextUtil.trimToWidth(font,
                        Component.translatable(type.translationKey()).getString(), rowW - 12),
                textX, rowY + 2, selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
        String detail = Component.translatable("gui.arsenalgraft.host_capacity_line",
                profile.capacity(BodyResource.NEURAL_CAPACITY),
                profile.capacity(BodyResource.STRUCTURAL_LOAD),
                profile.capacity(BodyResource.METABOLIC_LOAD),
                profile.capacity(BodyResource.ARCANE_STABILITY)).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, detail, rowW - 12),
                textX, rowY + 12, ArsenalScreenStyle.TEXT_FAINT, false);
    }

    private void renderDeploySection(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_deploy_title"),
                x + 8, y + DEPLOY_TOP - 14, ArsenalScreenStyle.ACCENT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_deploy_hint"),
                x + 8, y + DEPLOY_TOP - 4, ArsenalScreenStyle.TEXT_FAINT, false);

        int dy = y + DEPLOY_TOP + 6;
        int dh = h - (dy - y);
        ArsenalScreenStyle.drawInset(g, x + 8, dy, LEFT_W, dh);
        if (hosts.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, x + 8, dy, LEFT_W, dh,
                    Component.translatable("gui.arsenalgraft.host_config_none").getString(),
                    Component.translatable("gui.arsenalgraft.host_config_none_hint").getString());
        } else {
            g.enableScissor(x + 9, dy + 1, x + 8 + LEFT_W - 1, dy + dh - 1);
            int ry = dy + 2 - leftScroll * ROW_H;
            for (SyncHostConfigPacket.HostRow row : hosts) {
                if (ry + ROW_H >= dy && ry < dy + dh) {
                    boolean selected = row.hostId() == selectedHostId;
                    boolean hovered = mouseX >= x + 8 && mouseX < x + 8 + LEFT_W
                            && mouseY >= ry && mouseY < ry + ROW_H;
                    ArsenalScreenStyle.drawListRow(g, x + 8, ry, LEFT_W, ROW_H, selected, hovered,
                            selected ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);
                    String name = row.customName() == null || row.customName().isEmpty()
                            ? Component.translatable(row.type().translationKey()).getString()
                            : row.customName();
                    g.drawString(font, ClientTextUtil.trimToWidth(font, name, LEFT_W - 14),
                            x + 10, ry + 2, selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
                    String sub = Component.translatable("gui.arsenalgraft.host_config_count",
                            row.installedTemplateIds().size()).getString();
                    g.drawString(font, ClientTextUtil.trimToWidth(font, sub, LEFT_W - 14),
                            x + 10, ry + 9, ArsenalScreenStyle.TEXT_FAINT, false);
                }
                ry += ROW_H;
            }
            g.disableScissor();
        }

        // 右侧:选中宿主的已装/候选
        int rx = x + 8 + LEFT_W + GAP;
        int rw = w - (rx - x) - 8;
        ArsenalScreenStyle.drawInset(g, rx, dy, rw, dh);
        SyncHostConfigPacket.HostRow host = findHost(selectedHostId);
        if (host == null) {
            ArsenalScreenStyle.drawEmptyState(g, font, rx, dy, rw, dh,
                    Component.translatable("gui.arsenalgraft.host_config_select").getString(),
                    Component.translatable("gui.arsenalgraft.host_config_select_hint").getString());
            return;
        }
        int grafts = countGrafts();
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_config_grafts", grafts).getString(),
                rx + 4, dy + 3, ArsenalScreenStyle.ACCENT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_config_installed").getString(),
                rx + 4, dy + 16, ArsenalScreenStyle.TEXT_DIM, false);

        List<Row> rows = buildRightRows(host);
        int rowsTop = dy + 28;
        int visible = Math.max(1, (dh - 30) / ROW_H);
        rightScroll = clamp(rightScroll, 0, Math.max(0, rows.size() - visible));
        g.enableScissor(rx + 1, rowsTop, rx + rw - 1, dy + dh - 1);
        int rowY = rowsTop;
        int drawn = 0;
        for (int i = rightScroll; i < rows.size() && drawn < visible; i++) {
            Row r = rows.get(i);
            int rowX = rx + 4;
            int rowW = rw - 8 - 30;
            boolean hovered = mouseX >= rowX && mouseX < rowX + rowW
                    && mouseY >= rowY && mouseY < rowY + ROW_H;
            ArsenalScreenStyle.drawListRow(g, rowX, rowY, rowW, ROW_H, false, hovered,
                    r.remove() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);
            g.drawString(font, ClientTextUtil.trimToWidth(font, r.label(), rowW - 6),
                    rowX + 4, rowY + 2, r.remove() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM, false);
            if (r.cost() > 0 && !r.remove()) {
                g.drawString(font, Integer.toString(r.cost()), rowX + rowW - 20, rowY + 2,
                        ArsenalScreenStyle.DANGER, false);
            }
            ArsenalScreenStyle.drawButton(g, rx + rw - 26, rowY + 2, 22, ROW_H - 4, false, true,
                    r.remove() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK);
            g.drawCenteredString(font, Component.translatable(r.remove()
                            ? "gui.arsenalgraft.host_config_remove"
                            : "gui.arsenalgraft.host_config_install"),
                    rx + rw - 15, rowY + 4, ArsenalScreenStyle.TEXT_DIM);
            rowY += ROW_H;
            drawn++;
        }
        g.disableScissor();
    }

    /** 右栏每一行:已装改造(remove=true)或候选模板(remove=false)。 */
    private record Row(String label, ResourceLocation templateId, int cost, boolean remove) {
    }

    private List<Row> buildRightRows(SyncHostConfigPacket.HostRow host) {
        List<Row> rows = new ArrayList<>();
        for (ResourceLocation id : host.installedTemplateIds()) {
            rows.add(new Row(ClientModificationCatalog.displayName(id), id, 0, true));
        }
        rows.add(new Row("————", null, 0, false));
        BodyHostProfile profile = BodyHostProfile.forType(host.type());
        for (TemplateSummary summary : ClientModificationCatalog.all()) {
            if (profile.accepts(summary.slot())) {
                rows.add(new Row(summary.name(), summary.id(), summary.chipCost(), false));
            }
        }
        return rows;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        // 上半:自身协议(2×2 列,与渲染一致)
        int colW = (w - 16) / PROTOCOL_COLS;
        for (int i = 0; i < PROTOCOL_ORDER.length; i++) {
            int col = i % PROTOCOL_COLS;
            int row = i / PROTOCOL_COLS;
            int rowX = x + 8 + col * colW;
            int ry = y + 18 + row * (PROTOCOL_ROW_H + PROTOCOL_ROW_GAP);
            if (contains(mouseX, mouseY, rowX, ry, colW, PROTOCOL_ROW_H)) {
                selectProtocol(PROTOCOL_ORDER[i]);
                return true;
            }
        }
        // 下半:宿主列表
        int dy = y + DEPLOY_TOP + 6;
        int dh = h - (dy - y);
        if (mouseX >= x + 8 && mouseX < x + 8 + LEFT_W && mouseY >= dy && mouseY < dy + dh) {
            int index = (int) ((mouseY - dy - 2) / ROW_H) + leftScroll;
            if (index >= 0 && index < hosts.size()) {
                selectedHostId = hosts.get(index).hostId();
                rightScroll = 0;
                return true;
            }
        }
        // 右侧行:装/拆
        SyncHostConfigPacket.HostRow host = findHost(selectedHostId);
        if (host != null) {
            int rx = x + 8 + LEFT_W + GAP;
            int rw = w - (rx - x) - 8;
            int rowsTop = dy + 28;
            if (mouseX >= rx && mouseX < rx + rw && mouseY >= rowsTop && mouseY < dy + dh) {
                int index = rightScroll + (int) ((mouseY - rowsTop) / ROW_H);
                List<Row> rows = buildRightRows(host);
                if (index >= 0 && index < rows.size()) {
                    Row r = rows.get(index);
                    if (r.templateId() != null) {
                        PacketDistributor.sendToServer(new HostModificationActionPacket(
                                r.remove() ? HostModificationActionPacket.Action.REMOVE
                                        : HostModificationActionPacket.Action.INSTALL,
                                host.hostId(), r.templateId(), java.util.UUID.randomUUID()));
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int dy = y + DEPLOY_TOP + 6;
        int dh = h - (dy - y);
        int delta = scrollY > 0 ? -1 : 1;
        if (mouseX >= x + 8 && mouseX < x + 8 + LEFT_W && mouseY >= dy && mouseY < dy + dh) {
            int visible = (dh) / ROW_H;
            leftScroll = clamp(leftScroll + delta, 0, Math.max(0, hosts.size() - visible));
            return true;
        }
        return false;
    }

    private void selectProtocol(BodyHostType type) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.setSelectedBodyHostType(type);
        PacketDistributor.sendToServer(new SelectBodyHostPacket(type));
    }

    private static BodyHostType selectedType() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return BodyHostType.PLAYER_BODY;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getSelectedBodyHostType();
    }

    private int countGrafts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            for (com.arsenalgraft.api.GraftTier tier : com.arsenalgraft.api.GraftTier.values()) {
                if (stack.is(tier.item())) {
                    count += stack.getCount();
                    break;
                }
            }
        }
        return count;
    }

    private static boolean contains(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
