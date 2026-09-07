package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * OverviewPanel - 概览：按身体区域分组列出已装改造 + 人体状态图 + 详情 + 启停/卸载。
 */
import com.arsenalgraft.client.gui.ModificationIcons;

public class OverviewPanel extends ArsenalPanel {

    /** 身体区域（视觉分组）→ 槽位类型集合。 */
    private enum BodyRegion {
        HEAD("gui.arsenalgraft.region_head", EnumSet.of(SlotType.HEAD)),
        TORSO("gui.arsenalgraft.region_torso", EnumSet.of(SlotType.CHEST, SlotType.BACK, SlotType.INTERNAL)),
        ARMS("gui.arsenalgraft.region_arms", EnumSet.of(SlotType.HAND)),
        LEGS("gui.arsenalgraft.region_legs", EnumSet.of(SlotType.LEGS)),
        FEET("gui.arsenalgraft.region_feet", EnumSet.of(SlotType.FEET)),
        CORE("gui.arsenalgraft.region_core", EnumSet.of(SlotType.UNIVERSAL));

        final String key;
        final Set<SlotType> slots;
        BodyRegion(String key, Set<SlotType> slots) { this.key = key; this.slots = slots; }

        static BodyRegion of(SlotType type) {
            for (BodyRegion r : values()) {
                if (r.slots.contains(type)) return r;
            }
            return CORE;
        }
    }

    private static final int LEFT_W = 140;
    private static final int GAP = 6;
    /** 列表行高;验收脚本有最坏情况点击坐标,保持包内/外部可见的单一布局常量。 */
    public static final int ENTRY_H = 13;

    private final List<InstalledModification> mods = new ArrayList<>();
    private String selectedId = null;
    private int scroll = 0;
    private int maxScroll = 0;
    private int detailScroll;
    private int maxDetailScroll;
    private long dataSignature = Long.MIN_VALUE;

    // 列表行：header 与 mod 二选一
    private record Row(BodyRegion header, InstalledModification mod) {}
    private final List<Row> rows = new ArrayList<>();

    private Button toggleBtn;
    private Button uninstallBtn;
    private Button configureBtn;

    public OverviewPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        int btnW = (rightW - 8) / 3;
        int btnY = y + h - ArsenalScreenStyle.BUTTON_H;

        configureBtn = screen.addWidget(ArsenalButton.of(rightX, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.configure"), b -> configureSelected()));
        toggleBtn = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.status_active"), b -> toggleSelected()));
        uninstallBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 2, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.uninstall"), b -> uninstallSelected(),
                ArsenalScreenStyle.DANGER));
        configureBtn.visible = false;
        toggleBtn.visible = false;
        uninstallBtn.visible = false;
    }

    private void refresh() {
        List<InstalledModification> latest = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            latest.addAll(data.getAllModifications());
        }
        long signature = signature(latest);
        if (signature == dataSignature) {
            return;
        }
        mods.clear();
        mods.addAll(latest);
        dataSignature = signature;
        if (selectedId != null && selected() == null) {
            selectedId = null;
        }
        rebuildRows();
    }

    private long signature(List<InstalledModification> latest) {
        long result = latest.size();
        for (InstalledModification mod : latest) {
            result = 31 * result + mod.getSlotId().hashCode();
            result = 31 * result + mod.getTemplateId().hashCode();
            result = 31 * result + mod.getSlotType().ordinal();
            result = 31 * result + (mod.isActive() ? 1 : 0);
        }
        return result;
    }

    private void rebuildRows() {
        rows.clear();
        for (BodyRegion region : BodyRegion.values()) {
            List<InstalledModification> inRegion = new ArrayList<>();
            for (InstalledModification mod : mods) {
                if (region.slots.contains(mod.getSlotType())) {
                    inRegion.add(mod);
                }
            }
            if (!inRegion.isEmpty()) {
                rows.add(new Row(region, null));
                for (InstalledModification mod : inRegion) {
                    rows.add(new Row(null, mod));
                }
            }
        }
        int totalH = rows.size() * ENTRY_H;
        int listH = h - 16;
        maxScroll = Math.max(0, totalH - listH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
    }

    private InstalledModification selected() {
        if (selectedId == null) return null;
        for (InstalledModification mod : mods) {
            if (mod.getId().equals(selectedId)) return mod;
        }
        return null;
    }

    /** 供实机验收脚本选中第一件已安装改造,避免坐标在 UI 缩放下漂移。 */
    public void selectFirstInstalledForValidation() {
        refresh();
        for (InstalledModification mod : mods) {
            selectedId = mod.getId();
            return;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();

        Minecraft mc = Minecraft.getInstance();
        int max = 10;
        int used = mods.size();
        if (mc.player != null) {
            PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            max = data.getMaxModifications();
        }

        // 顶部容量条
        String capLabel = Component.translatable("gui.arsenalgraft.capacity").getString();
        g.drawString(font, capLabel, x, y + 2, ArsenalScreenStyle.TEXT_DIM, false);
        int capBarX = x + font.width(capLabel) + 6;
        int capBarW = LEFT_W - font.width(capLabel) - 6;
        float pct = max > 0 ? (float) used / max : 0f;
        int capColor = pct >= 1f ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.ACCENT;
        ArsenalScreenStyle.drawProgressBar(g, capBarX, y + 1, Math.max(20, capBarW), 9, pct, capColor);
        g.drawString(font, used + " / " + max, capBarX + Math.max(20, capBarW) + 4, y + 2,
                ArsenalScreenStyle.TEXT_DIM, false);

        // 左侧列表
        renderList(g, mouseX, mouseY);

        // 右侧：人体状态图 + 详情 + 下一步目标
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        BodyHostProfile host = BodyProfilePanelSupport.selectedHostProfile();
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(mods, host);
        int bodyW = Math.min(58, Math.max(48, rightW / 3));
        int loadW = Math.max(108, rightW - bodyW - GAP);
        int viewportTop = y + 14;
        int viewportH = h - 34;
        int topY = viewportTop - detailScroll;
        g.enableScissor(rightX, viewportTop, x + w - 4, viewportTop + viewportH);
        int loadBottom = BodyProfilePanelSupport.renderLoad(g, font, rightX, topY, loadW, snapshot, host);
        renderBody(g, rightX + loadW + GAP, topY + 2, bodyW, mouseX, mouseY);
        int flowBottom = renderSignalFlow(g, rightX, loadBottom + 2, rightW);
        int diagnosticsY = Math.max(flowBottom + 4, topY + 78);
        int detailY = renderSignalDiagnostics(g, rightX, diagnosticsY, rightW) + 4;
        int detailBottom = renderDetail(g, rightX, detailY, rightW - 4);
        g.disableScissor();
        int contentH = detailBottom - topY + 4;
        maxDetailScroll = Math.max(0, contentH - viewportH);
        detailScroll = Math.min(detailScroll, maxDetailScroll);
        ArsenalScreenStyle.drawScrollbar(g, x + w - 3, viewportTop, viewportH, detailScroll, contentH);
        renderNextObjective(g, x, screen.footerY(), w - 60);
    }

    private int renderSignalFlow(GuiGraphics g, int dx, int dy, int dw) {
        List<InstalledModification> active = new ArrayList<>();
        for (InstalledModification mod : mods) {
            if (mod.isActive()) {
                active.add(mod);
            }
        }
        if (active.size() < 2) {
            return dy; // 一两个改造画不出组合,留给详情链
        }
        var sense = new java.util.ArrayList<InstalledModification>();
        var action = new java.util.ArrayList<InstalledModification>();
        var store = new java.util.ArrayList<InstalledModification>();
        for (InstalledModification mod : active) {
            ModificationBodyProfile p = BodyProfilePanelSupport.profileFor(mod);
            switch (p.role()) {
                case SENSOR -> sense.add(mod);
                case ACTUATOR, CONVERTER -> action.add(mod);
                case RESERVOIR, GOVERNOR, SUPPORT -> store.add(mod);
            }
        }
        if (sense.isEmpty() || action.isEmpty()) {
            return dy; // 没有形成"感知→执行"闭环就不画,减少噪声
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.signal_flow"),
                dx, dy, ArsenalScreenStyle.ACCENT, false);
        int cy = dy + 10;
        int col = dw / 3;
        int maxRows = Math.max(drawFlowColumn(g, dx, cy, "gui.arsenalgraft.chain_sense", sense, col),
                Math.max(drawFlowColumn(g, dx + col, cy, "gui.arsenalgraft.chain_action", action, col),
                        drawFlowColumn(g, dx + col * 2, cy, "gui.arsenalgraft.chain_store", store, col)));
        g.drawString(font, "→", dx + col - 4, cy + 2, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, "→", dx + col * 2 - 4, cy + 2, ArsenalScreenStyle.TEXT_DIM, false);
        return cy + maxRows * 10 + 2;
    }

    private int drawFlowColumn(GuiGraphics g, int dx, int dy, String labelKey,
                               java.util.List<InstalledModification> column, int colW) {
        g.drawString(font, Component.translatable(labelKey), dx, dy, ArsenalScreenStyle.TEXT_DIM, false);
        int cy = dy + 10;
        int rows = 0;
        for (InstalledModification mod : column) {
            if (rows >= 3) {
                break; // 最多 3 行,避免挤占详情
            }
            String name = ClientTextUtil.trimToWidth(font, displayName(mod), colW - 4);
            g.drawString(font, name, dx, cy, ArsenalScreenStyle.TEXT_FAINT, false);
            cy += 10;
            rows++;
        }
        return rows;
    }

    private void renderNextObjective(GuiGraphics g, int dx, int dy, int dw) {
        int boxH = ArsenalScreenStyle.BUTTON_H;
        ArsenalScreenStyle.drawInset(g, dx, dy, dw, boxH);
        // "下一步:" + 标题 单行,标题限宽不超出框。
        String prefix = Component.translatable("gui.arsenalgraft.next_objective").getString() + " ";
        String title = com.arsenalgraft.client.guidance.GuidedObjectives.currentTitle();
        g.drawString(font, prefix, dx + 4, dy + 5, ArsenalScreenStyle.ACCENT, false);
        int titleX = dx + 4 + font.width(prefix);
        g.drawString(font, ClientTextUtil.trimToWidth(font, title, dw - font.width(prefix) - 10),
                titleX, dy + 5, ArsenalScreenStyle.TEXT, false);
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY) {
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        ArsenalScreenStyle.drawInset(g, listX, listY, listW, listH);

        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.no_modifications"),
                    listX + listW / 2, listY + listH / 2 - 4, ArsenalScreenStyle.TEXT_FAINT);
            return;
        }

        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int ry = listY + 2 - scroll;
        InstalledModification sel = selected();
        for (Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < listY + listH) {
                if (row.header != null) {
                    g.drawString(font, Component.translatable(row.header.key).getString().toUpperCase(),
                            listX + 4, ry + 3, ArsenalScreenStyle.ACCENT_DIM, false);
                } else {
                    InstalledModification mod = row.mod;
                    boolean isSel = sel != null && sel.getId().equals(mod.getId());
                    boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ENTRY_H;
                    int statusColor = mod.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE;
                    ArsenalScreenStyle.drawListRow(g, listX + 1, ry, listW - 2, ENTRY_H - 1, isSel, hov, statusColor);
                    boolean hasIcon = com.arsenalgraft.client.gui.ModificationIcons.draw(
                            g, mod.getTemplateId(), listX + 2, ry + (ENTRY_H - ModificationIcons.COMPACT) / 2,
                            ModificationIcons.COMPACT);
                    int textX = hasIcon ? listX + 12 : listX + 7;
                    String name = ClientTextUtil.trimToWidth(font, displayName(mod), listW - (textX - listX) - 6);
                    g.drawString(font, name, textX, ry + 2, ArsenalScreenStyle.TEXT, false);
                }
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        // 滚动条
        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(listX + listW - 3, barY, listX + listW - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    /** 人体状态图：各区域按是否含激活/停用改造着色，选中改造的区域高亮。 */
    private void renderBody(GuiGraphics g, int bx, int by, int bw, int mouseX, int mouseY) {
        int cx = bx + bw / 2;
        InstalledModification sel = selected();
        BodyRegion selRegion = sel != null ? BodyRegion.of(sel.getSlotType()) : null;

        // 各区域矩形
        int headS = 12;
        drawRegionBox(g, cx - headS / 2, by, headS, headS, BodyRegion.HEAD, selRegion);            // 头
        drawRegionBox(g, cx - 12, by + 14, 24, 26, BodyRegion.TORSO, selRegion);                    // 躯干
        drawRegionBox(g, cx - 22, by + 15, 8, 22, BodyRegion.ARMS, selRegion);                      // 左臂
        drawRegionBox(g, cx + 14, by + 15, 8, 22, BodyRegion.ARMS, selRegion);                      // 右臂
        drawRegionBox(g, cx - 11, by + 42, 9, 22, BodyRegion.LEGS, selRegion);                      // 左腿
        drawRegionBox(g, cx + 2, by + 42, 9, 22, BodyRegion.LEGS, selRegion);                       // 右腿
        drawRegionBox(g, cx - 11, by + 65, 9, 5, BodyRegion.FEET, selRegion);                       // 左脚
        drawRegionBox(g, cx + 2, by + 65, 9, 5, BodyRegion.FEET, selRegion);                        // 右脚

        // 通用核心标记（躯干中心点）
        boolean coreActive = regionState(BodyRegion.CORE) == 2;
        boolean coreAny = regionState(BodyRegion.CORE) > 0;
        int coreColor = coreActive ? ArsenalScreenStyle.OK : coreAny ? ArsenalScreenStyle.INACTIVE : ArsenalScreenStyle.LINE;
        g.fill(cx - 2, by + 24, cx + 2, by + 28, coreColor);
    }

    private void drawRegionBox(GuiGraphics g, int rx, int ry, int rw, int rh, BodyRegion region, BodyRegion selRegion) {
        int state = regionState(region);
        // 不透明分层:无改造=暗面,仅停用=暗灰绿,激活=鼠尾草绿;边框亮度对应。
        int fill = state == 2 ? 0xFF2C4538 : state == 1 ? 0xFF20282C : 0xFF1A242B;
        g.fill(rx, ry, rx + rw, ry + rh, fill);
        int border = region == selRegion ? ArsenalScreenStyle.ACCENT
                : state == 2 ? ArsenalScreenStyle.OK
                : state == 1 ? ArsenalScreenStyle.INACTIVE
                             : ArsenalScreenStyle.LINE_SOFT;
        ArsenalScreenStyle.border1px(g, rx, ry, rw, rh, border);
    }

    /** 0=无改造 1=仅停用 2=有激活。 */
    private int regionState(BodyRegion region) {
        boolean any = false, active = false;
        for (InstalledModification mod : mods) {
            if (region.slots.contains(mod.getSlotType())) {
                any = true;
                if (mod.isActive()) { active = true; break; }
            }
        }
        return active ? 2 : any ? 1 : 0;
    }

    private int renderDetail(GuiGraphics g, int dx, int dy, int dw) {
        InstalledModification sel = selected();
        if (sel == null) {
            configureBtn.visible = false;
            toggleBtn.visible = false;
            uninstallBtn.visible = false;
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_modification"),
                    dx, dy, ArsenalScreenStyle.TEXT_FAINT, false);
            return dy + 10;
        }
        boolean configurable = ModificationComponentMenu.hasConfigurableComponent(sel);
        configureBtn.visible = configurable;
        configureBtn.active = configurable;
        toggleBtn.visible = true;
        uninstallBtn.visible = true;
        toggleBtn.setMessage(Component.translatable(sel.isActive()
                ? "gui.arsenalgraft.deactivate" : "gui.arsenalgraft.activate"));

        // 名称
        g.drawString(font, ClientTextUtil.trimToWidth(font, displayName(sel), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        // 槽位 + 状态
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(sel.getSlotType().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        Component statusVal = Component.translatable(sel.isActive()
                ? "gui.arsenalgraft.status_active" : "gui.arsenalgraft.status_inactive");
        g.drawString(font, Component.translatable("gui.arsenalgraft.status", statusVal),
                dx, dy + 22, sel.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE, false);

        // 组件
        g.drawString(font, Component.translatable("gui.arsenalgraft.components"), dx, dy + 34,
                ArsenalScreenStyle.ACCENT, false);
        int cy = dy + 44;
        for (String type : sel.getComponents().keySet()) {
            g.drawString(font, "· " + type, dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        cy = renderActiveSynergies(g, dx, cy, dw);
        return BodyProfilePanelSupport.renderProfile(g, font, BodyProfilePanelSupport.profileFor(sel),
                dx, cy + 2, dw, ArsenalScreenStyle.ACCENT);
    }

    /** 已激活协同:当前已装激活模板命中的协同规则,装了才显示。 */
    private int renderActiveSynergies(GuiGraphics g, int dx, int dy, int dw) {
        java.util.Set<String> tags = new java.util.HashSet<>();
        for (InstalledModification mod : mods) {
            if (!mod.isActive() || mod.getTemplate() == null) {
                continue;
            }
            tags.addAll(mod.getTemplate().getTags());
        }
        var active = com.arsenalgraft.synergy.SynergyResolver.resolve(tags);
        if (active.isEmpty()) {
            return dy;
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.active_synergies"),
                dx, dy, ArsenalScreenStyle.ACCENT, false);
        int cy = dy + 12;
        for (var rule : active) {
            g.drawString(font, ClientTextUtil.trimToWidth(font,
                            Component.translatable(rule.descriptionKey()).getString(), dw),
                    dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        return cy;
    }

    private int renderSignalDiagnostics(GuiGraphics g, int dx, int dy, int dw) {
        BodySignalDiagnostics.Summary summary = BodySignalDiagnostics.summarize(mods);
        // 诊断是"变量神经栈"器官的解锁功能:装了才显示;没装时不再渲染"未解锁"占位框,
        // 空间归还给下方详情(占位框对未接触该器官的玩家只是噪音)。
        if (!summary.enabled()) {
            return dy;
        }
        int boxH = 46;
        ArsenalScreenStyle.drawInset(g, dx, dy, dw, boxH);
        g.drawString(font, Component.translatable("gui.arsenalgraft.signal_diagnostics"),
                dx + 4, dy + 4, ArsenalScreenStyle.ACCENT, false);

        int cy = dy + 14;
        drawDiagnosticLine(g, dx + 4, cy, dw - 8,
                Component.translatable("gui.arsenalgraft.signal_diagnostics_variables",
                        summary.variablesLine()).getString(), ArsenalScreenStyle.TEXT_DIM);
        cy += 10;
        drawDiagnosticLine(g, dx + 4, cy, dw - 8,
                Component.translatable("gui.arsenalgraft.signal_diagnostics_contract",
                        summary.listensOutputsLine()).getString(), ArsenalScreenStyle.TEXT_DIM);
        cy += 10;
        drawDiagnosticLine(g, dx + 4, cy, dw - 8,
                Component.translatable("gui.arsenalgraft.signal_diagnostics_governors",
                        summary.governorLine()).getString(), ArsenalScreenStyle.OK);
        return dy + boxH;
    }

    private void drawDiagnosticLine(GuiGraphics g, int dx, int dy, int dw, String line, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, line, dw), dx, dy, color, false);
    }

    private String displayName(InstalledModification mod) {
        ModificationTemplate t = mod.getTemplate();
        if (t != null) return t.getDisplayName().getString();
        return ClientModificationCatalog.displayName(mod.getTemplateId());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            int idx = (int) ((mouseY - listY - 2 + scroll) / ENTRY_H);
            if (idx >= 0 && idx < rows.size()) {
                Row row = rows.get(idx);
                if (row.mod != null) {
                    selectedId = row.mod.getId();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= x + LEFT_W + GAP && mouseX < x + w && mouseY >= y + 14 && mouseY < y + h - 20) {
            detailScroll = Math.max(0, Math.min(maxDetailScroll, detailScroll - (int) (scrollY * 18)));
            return true;
        }
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (scrollY * 12)));
            return true;
        }
        return false;
    }

    private void toggleSelected() {
        InstalledModification sel = selected();
        if (sel != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.toggle(sel.getId()));
        }
    }

    private void configureSelected() {
        InstalledModification sel = selected();
        if (sel != null && ModificationComponentMenu.hasConfigurableComponent(sel)) {
            PacketDistributor.sendToServer(new OpenModificationConfigPacket(sel.getId()));
        }
    }

    private void uninstallSelected() {
        InstalledModification sel = selected();
        if (sel != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.uninstall(sel.getId()));
            selectedId = null;
        }
    }
}
