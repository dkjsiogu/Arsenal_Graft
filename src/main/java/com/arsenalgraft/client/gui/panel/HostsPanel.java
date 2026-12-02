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
import com.arsenalgraft.client.gui.ModificationIcons;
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
 * 宿主标签:上排选自身协议,左下列附近实体宿主,右下按「已装 / 可装」两页给选中宿主装拆改造。
 * 宿主数据来自 {@link SyncHostConfigPacket};只有行尾按钮会发装拆请求,点行本身不动任何东西。
 */
public class HostsPanel extends ArsenalPanel {

    private static final BodyHostType[] PROTOCOL_ORDER = {
            BodyHostType.PLAYER_BODY,
            BodyHostType.MAGIC_GOLEM,
            BodyHostType.MECHANICAL_AUTOMATON,
            BodyHostType.FLESH_GOLEM
    };
    private static final int CARD_Y = 11;
    private static final int CARD_H = 30;
    private static final int CARD_GAP = 4;
    private static final int SECTION_Y = 47;
    private static final int LIST_Y = 59;
    private static final int LIST_W = 150;
    private static final int GAP = 8;
    private static final int HOST_ROW_H = 26;
    private static final int GRAFT_ROW_H = 20;
    private static final int ACTION_W = 36;
    private static final int PILL_H = 12;

    private final List<SyncHostConfigPacket.HostRow> hosts = new ArrayList<>();
    private final List<int[]> actionBoxes = new ArrayList<>();
    private final List<int[]> pillBoxes = new ArrayList<>();
    private int selectedHostId = -1;
    private int hostScroll;
    private int graftScroll;
    private boolean showAvailable;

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
            showAvailable = hosts.get(0).installedTemplateIds().isEmpty();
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
        actionBoxes.clear();
        pillBoxes.clear();
        ArsenalScreenStyle.drawSection(g, font, x, y, w, Component.translatable("gui.arsenalgraft.host_protocol"));
        BodyHostType selected = selectedType();
        for (int i = 0; i < PROTOCOL_ORDER.length; i++) {
            renderProtocolCard(g, mouseX, mouseY, PROTOCOL_ORDER[i], i, PROTOCOL_ORDER[i] == selected);
        }
        ArsenalScreenStyle.drawSection(g, font, x, y + SECTION_Y, LIST_W,
                Component.translatable("gui.arsenalgraft.host_deploy_title"));
        renderHostList(g, mouseX, mouseY);
        renderGrafts(g, mouseX, mouseY);
        renderFooter(g);
    }

    private int cardW() {
        return (w - CARD_GAP * (PROTOCOL_ORDER.length - 1)) / PROTOCOL_ORDER.length;
    }

    private int cardX(int index) {
        return x + index * (cardW() + CARD_GAP);
    }

    private void renderProtocolCard(GuiGraphics g, int mouseX, int mouseY, BodyHostType type, int index, boolean selected) {
        int cx = cardX(index), cy = y + CARD_Y, cw = cardW();
        boolean hovered = contains(mouseX, mouseY, cx, cy, cw, CARD_H);
        ArsenalScreenStyle.drawCard(g, cx, cy, cw, CARD_H, selected);
        if (hovered && !selected) {
            ArsenalScreenStyle.border1px(g, cx, cy, cw, CARD_H, ArsenalScreenStyle.COPPER);
        }
        BodyHostProfile profile = BodyHostProfile.forType(type);
        g.drawString(font, ClientTextUtil.trimToWidth(font,
                        Component.translatable(type.translationKey()).getString(), cw - 12),
                cx + 6, cy + 5, selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
        String capacity = Component.translatable("gui.arsenalgraft.host_capacity_short",
                profile.capacity(BodyResource.NEURAL_CAPACITY),
                profile.capacity(BodyResource.STRUCTURAL_LOAD),
                profile.capacity(BodyResource.METABOLIC_LOAD),
                profile.capacity(BodyResource.ARCANE_STABILITY)).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, capacity, cw - 10),
                cx + 6, cy + 18, ArsenalScreenStyle.TEXT_FAINT, false);
    }

    private int listH() {
        return h - LIST_Y;
    }

    private void renderHostList(GuiGraphics g, int mouseX, int mouseY) {
        int top = y + LIST_Y, height = listH();
        ArsenalScreenStyle.drawInset(g, x, top, LIST_W, height);
        if (hosts.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, x, top, LIST_W, height,
                    Component.translatable("gui.arsenalgraft.host_config_none").getString(),
                    Component.translatable("gui.arsenalgraft.host_config_none_hint").getString());
            return;
        }
        int visible = (height - 4) / HOST_ROW_H;
        hostScroll = clamp(hostScroll, 0, Math.max(0, hosts.size() - visible));
        for (int i = 0; i < visible && i + hostScroll < hosts.size(); i++) {
            SyncHostConfigPacket.HostRow row = hosts.get(i + hostScroll);
            int ry = top + 2 + i * HOST_ROW_H;
            boolean selected = row.hostId() == selectedHostId;
            boolean hovered = contains(mouseX, mouseY, x + 2, ry, LIST_W - 4, HOST_ROW_H - 2);
            ArsenalScreenStyle.drawListRow(g, x + 2, ry, LIST_W - 4, HOST_ROW_H - 2, selected, hovered,
                    selected ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);
            String name = row.customName() == null || row.customName().isEmpty()
                    ? Component.translatable(row.type().translationKey()).getString()
                    : row.customName();
            g.drawString(font, ClientTextUtil.trimToWidth(font, name, LIST_W - 16),
                    x + 8, ry + 3, selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
            g.drawString(font, Component.translatable("gui.arsenalgraft.host_config_count",
                            row.installedTemplateIds().size()),
                    x + 8, ry + 14, ArsenalScreenStyle.TEXT_FAINT, false);
        }
        ArsenalScreenStyle.drawScrollbar(g, x + LIST_W - 3, top + 2, height - 4,
                hostScroll * HOST_ROW_H, hosts.size() * HOST_ROW_H);
    }

    private int graftX() {
        return x + LIST_W + GAP;
    }

    private void renderGrafts(GuiGraphics g, int mouseX, int mouseY) {
        int rx = graftX(), rw = w - LIST_W - GAP, top = y + LIST_Y, height = listH();
        ArsenalScreenStyle.drawInset(g, rx, top, rw, height);
        SyncHostConfigPacket.HostRow host = findHost(selectedHostId);
        if (host == null) {
            ArsenalScreenStyle.drawSection(g, font, rx, y + SECTION_Y, rw,
                    Component.translatable("gui.arsenalgraft.host_config_title"));
            ArsenalScreenStyle.drawEmptyState(g, font, rx, top, rw, height,
                    Component.translatable("gui.arsenalgraft.host_config_select").getString(),
                    Component.translatable("gui.arsenalgraft.host_deploy_hint").getString());
            return;
        }
        List<Row> installed = installedRows(host);
        List<Row> available = availableRows(host);
        int px = drawPill(g, mouseX, mouseY, rx,
                Component.translatable("gui.arsenalgraft.host_tab_installed", installed.size()), false);
        drawPill(g, mouseX, mouseY, px + 4,
                Component.translatable("gui.arsenalgraft.host_tab_available", available.size()), true);

        List<Row> rows = showAvailable ? available : installed;
        if (rows.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, rx, top, rw, height,
                    Component.translatable("gui.arsenalgraft.host_empty_installed").getString(),
                    Component.translatable("gui.arsenalgraft.host_empty_installed_hint").getString());
            return;
        }
        int visible = (height - 4) / GRAFT_ROW_H;
        graftScroll = clamp(graftScroll, 0, Math.max(0, rows.size() - visible));
        int chips = countGrafts();
        for (int i = 0; i < visible && i + graftScroll < rows.size(); i++) {
            renderGraftRow(g, mouseX, mouseY, rows.get(i + graftScroll), i + graftScroll,
                    rx + 3, top + 2 + i * GRAFT_ROW_H, rw - 9, chips);
        }
        ArsenalScreenStyle.drawScrollbar(g, rx + rw - 4, top + 2, height - 4,
                graftScroll * GRAFT_ROW_H, rows.size() * GRAFT_ROW_H);
    }

    private void renderGraftRow(GuiGraphics g, int mouseX, int mouseY, Row row, int index,
                                int rowX, int rowY, int rowW, int chips) {
        boolean hovered = contains(mouseX, mouseY, rowX, rowY, rowW, GRAFT_ROW_H - 2);
        ArsenalScreenStyle.drawListRow(g, rowX, rowY, rowW, GRAFT_ROW_H - 2, false, hovered,
                row.remove() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);
        ModificationIcons.draw(g, row.templateId(), rowX + 4, rowY + 1, ModificationIcons.SIZE);
        int buttonX = rowX + rowW - ACTION_W - 2;
        int infoRight = buttonX - 6;
        if (!row.remove() && row.cost() > 0) {
            Component cost = Component.translatable("gui.arsenalgraft.host_cost", row.cost());
            infoRight -= font.width(cost);
            g.drawString(font, cost, infoRight, rowY + 5,
                    chips >= row.cost() ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.DANGER, false);
            infoRight -= 6;
        }
        if (row.slot() != null) {
            Component slot = Component.translatable(row.slot().getTranslationKey());
            infoRight -= font.width(slot);
            g.drawString(font, slot, infoRight, rowY + 5, ArsenalScreenStyle.TEXT_FAINT, false);
            infoRight -= 6;
        }
        g.drawString(font, ClientTextUtil.trimToWidth(font, row.label(), infoRight - rowX - 24),
                rowX + 24, rowY + 5, ArsenalScreenStyle.TEXT, false);
        boolean overButton = contains(mouseX, mouseY, buttonX, rowY + 2, ACTION_W, GRAFT_ROW_H - 6);
        ArsenalScreenStyle.drawButton(g, buttonX, rowY + 2, ACTION_W, GRAFT_ROW_H - 6, overButton, true,
                row.remove() ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.OK);
        g.drawCenteredString(font, Component.translatable(row.remove()
                        ? "gui.arsenalgraft.host_config_remove"
                        : "gui.arsenalgraft.host_config_install"),
                buttonX + ACTION_W / 2, rowY + 5, overButton ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM);
        actionBoxes.add(new int[]{buttonX, rowY + 2, ACTION_W, GRAFT_ROW_H - 6, index});
    }

    private int drawPill(GuiGraphics g, int mouseX, int mouseY, int px, Component label, boolean available) {
        int pw = font.width(label) + 14, py = y + SECTION_Y - 2;
        boolean active = showAvailable == available;
        ArsenalScreenStyle.drawPill(g, px, py, pw, PILL_H, active,
                contains(mouseX, mouseY, px, py, pw, PILL_H), ArsenalScreenStyle.ACCENT);
        g.drawString(font, label, px + 7, py + 2,
                active ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_FAINT, false);
        pillBoxes.add(new int[]{px, py, pw, PILL_H, available ? 1 : 0});
        return px + pw;
    }

    private void renderFooter(GuiGraphics g) {
        int fy = screen.footerY(), fw = w - 60;
        ArsenalScreenStyle.drawInset(g, x, fy, fw, ArsenalScreenStyle.BUTTON_H);
        Component chips = Component.translatable("gui.arsenalgraft.host_config_grafts", countGrafts());
        g.drawString(font, chips, x + 6, fy + 4, ArsenalScreenStyle.COPPER, false);
        int hintX = x + 14 + font.width(chips);
        g.drawString(font, ClientTextUtil.trimToWidth(font,
                        Component.translatable("gui.arsenalgraft.host_footer_hint").getString(), x + fw - hintX - 4),
                hintX, fy + 4, ArsenalScreenStyle.TEXT_FAINT, false);
    }

    /** 右栏一行:已装改造(remove=true)或候选模板。 */
    private record Row(String label, ResourceLocation templateId, SlotType slot, int cost, boolean remove) {
    }

    private static List<Row> installedRows(SyncHostConfigPacket.HostRow host) {
        List<Row> rows = new ArrayList<>();
        for (ResourceLocation id : host.installedTemplateIds()) {
            TemplateSummary summary = ClientModificationCatalog.get(id);
            rows.add(new Row(ClientModificationCatalog.displayName(id), id,
                    summary == null ? null : summary.slot(), 0, true));
        }
        return rows;
    }

    private static List<Row> availableRows(SyncHostConfigPacket.HostRow host) {
        List<Row> rows = new ArrayList<>();
        BodyHostProfile profile = BodyHostProfile.forType(host.type());
        for (TemplateSummary summary : ClientModificationCatalog.all()) {
            if (profile.accepts(summary.slot())) {
                rows.add(new Row(summary.name(), summary.id(), summary.slot(), summary.chipCost(), false));
            }
        }
        return rows;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        for (int i = 0; i < PROTOCOL_ORDER.length; i++) {
            if (contains(mouseX, mouseY, cardX(i), y + CARD_Y, cardW(), CARD_H)) {
                selectProtocol(PROTOCOL_ORDER[i]);
                return true;
            }
        }
        int top = y + LIST_Y;
        if (contains(mouseX, mouseY, x, top + 2, LIST_W, listH() - 4)) {
            int index = (int) ((mouseY - top - 2) / HOST_ROW_H) + hostScroll;
            if (index >= 0 && index < hosts.size()) {
                selectedHostId = hosts.get(index).hostId();
                showAvailable = hosts.get(index).installedTemplateIds().isEmpty();
                graftScroll = 0;
                return true;
            }
        }
        for (int[] pill : pillBoxes) {
            if (contains(mouseX, mouseY, pill[0], pill[1], pill[2], pill[3])) {
                showAvailable = pill[4] == 1;
                graftScroll = 0;
                return true;
            }
        }
        SyncHostConfigPacket.HostRow host = findHost(selectedHostId);
        if (host == null) {
            return false;
        }
        List<Row> rows = showAvailable ? availableRows(host) : installedRows(host);
        for (int[] box : actionBoxes) {
            if (contains(mouseX, mouseY, box[0], box[1], box[2], box[3]) && box[4] < rows.size()) {
                Row row = rows.get(box[4]);
                PacketDistributor.sendToServer(new HostModificationActionPacket(
                        row.remove() ? HostModificationActionPacket.Action.REMOVE
                                : HostModificationActionPacket.Action.INSTALL,
                        host.hostId(), row.templateId(), java.util.UUID.randomUUID()));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = scrollY > 0 ? -1 : 1;
        if (contains(mouseX, mouseY, x, y + LIST_Y, LIST_W, listH())) {
            hostScroll = Math.max(0, hostScroll + delta);
            return true;
        }
        if (contains(mouseX, mouseY, graftX(), y + LIST_Y, w - LIST_W - GAP, listH())) {
            graftScroll = Math.max(0, graftScroll + delta);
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
