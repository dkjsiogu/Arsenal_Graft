package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 工坊:改造的单一浏览与安装入口,按路线分组。 */
import com.arsenalgraft.client.gui.ModificationIcons;

public class WorkshopPanel extends ArsenalPanel {

    private static final int LEFT_W = 150;
    private static final int GAP = 6;
    /** 列表行高;验收脚本有最坏情况点击坐标,保持包内/外部可见的单一布局常量。 */
    public static final int ENTRY_H = 13;

    private final List<CatalogRouteLayout.Row> rows = new ArrayList<>();
    private String selectedInstalledId;
    private ResourceLocation selectedTemplateId;
    private int scroll = 0;
    private int maxScroll = 0;
    private int detailScroll = 0;
    private int detailMaxScroll = 0;
    private long catalogRevision = Long.MIN_VALUE;
    private int cachedListHeight = -1;
    private long materialCountTick = Long.MIN_VALUE;
    private int cachedGrafts = 0;

    private Button installBtn;
    private Button toggleBtn;
    private Button uninstallBtn;

    public WorkshopPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        int btnW = (rightW - 8) / 3;
        int btnY = y + h - ArsenalScreenStyle.BUTTON_H;
        installBtn = screen.addWidget(ArsenalButton.of(rightX, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.install"), b -> primaryAction(),
                ArsenalScreenStyle.OK));
        toggleBtn = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.activate"), b -> toggleSelected()));
        uninstallBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 2, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.uninstall"), b -> uninstallSelected(),
                ArsenalScreenStyle.DANGER));
        updateButtons();
    }

    private void refresh() {
        long revision = ClientModificationCatalog.revision();
        if (revision == catalogRevision && cachedListHeight == h) {
            return;
        }
        rows.clear();
        rows.addAll(CatalogRouteLayout.buildRows(ClientModificationCatalog.all()));
        maxScroll = Math.max(0, rows.size() * ENTRY_H - (h - 16));
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        catalogRevision = revision;
        cachedListHeight = h;
        if (selectedTemplateId != null && ClientModificationCatalog.get(selectedTemplateId) == null) {
            selectedTemplateId = null;
        }
        if (selectedInstalledId != null && selectedInstalled() == null) {
            selectedInstalledId = null;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();
        renderList(g, mouseX, mouseY);

        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        renderDetail(g, rightX, y, rightW);
        updateButtons();
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY) {
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        ArsenalScreenStyle.drawInset(g, listX, listY, listW, listH);
        g.drawString(font, Component.translatable("gui.arsenalgraft.workshop_list"),
                listX + 4, y + 4, ArsenalScreenStyle.ACCENT, false);

        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.catalog_empty"),
                    listX + listW / 2, listY + listH / 2 - 4, ArsenalScreenStyle.TEXT_FAINT);
            return;
        }

        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int ry = listY + 2 - scroll;
        for (CatalogRouteLayout.Row row : rows) {
            if (ry + ENTRY_H >= listY && ry < listY + listH) {
                if (row.route() != null) {
                    g.drawString(font, Component.translatable(row.route().translationKey()).getString().toUpperCase(),
                            listX + 4, ry + 3, ArsenalScreenStyle.ACCENT, false);
                } else if (row.stage() != null) {
                    g.drawString(font, Component.translatable(row.stage().translationKey()).getString().toUpperCase(),
                            listX + 10, ry + 3, ArsenalScreenStyle.ACCENT_DIM, false);
                } else {
                    TemplateSummary s = row.summary();
                    InstalledModification installed = installedFor(s.id());
                    boolean isSel = s.id().equals(selectedTemplateId)
                            || (installed != null && installed.getId().equals(selectedInstalledId));
                    boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ENTRY_H;
                    int statusColor = installed != null
                            ? installed.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE
                            : s.requiresAxiomCore() ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_DIM;
                    ArsenalScreenStyle.drawListRow(g, listX + 1, ry, listW - 2, ENTRY_H - 1, isSel, hov, statusColor);
                    boolean hasIcon = com.arsenalgraft.client.gui.ModificationIcons.draw(
                            g, s.id(), listX + 2, ry + (ENTRY_H - ModificationIcons.COMPACT) / 2,
                            ModificationIcons.COMPACT);
                    int textX = hasIcon ? listX + 12 : listX + 6;
                    String prefix = installed != null ? "* " : "";
                    g.drawString(font, prefix + ClientTextUtil.trimToWidth(font, s.name(), listW - (textX - listX) - 6),
                            textX, ry + 2, ArsenalScreenStyle.TEXT, false);
                }
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(listX + listW - 3, barY, listX + listW - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    private void renderDetail(GuiGraphics g, int dx, int dy, int dw) {
        int detailH = h - ArsenalScreenStyle.BUTTON_H - 4;
        ArsenalScreenStyle.drawInset(g, dx, dy, dw, detailH);
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        if (installed == null && template == null) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_to_install"),
                    dx + 6, dy + 6, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        int contentY = dy - detailScroll;
        g.enableScissor(dx + 1, dy + 1, dx + dw - 1, dy + detailH - 1);
        int contentEnd;
        if (installed != null) {
            contentEnd = renderInstalledDetail(g, installed, dx + 6, contentY + 6, dw - 12);
        } else {
            contentEnd = renderTemplateDetail(g, template, dx + 6, contentY + 6, dw - 12);
        }
        g.disableScissor();
        // 视口下边界:预留滚动条宽度。
        int viewBottom = contentY + detailH;
        detailMaxScroll = Math.max(0, contentEnd - viewBottom);
        detailScroll = Math.max(0, Math.min(detailScroll, detailMaxScroll));
        if (detailMaxScroll > 0) {
            int barH = Math.max(8, detailH * 4 / 10);
            int barY = dy + (int) ((float) detailScroll / detailMaxScroll * (detailH - barH));
            g.fill(dx + dw - 3, barY, dx + dw - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    private int renderInstalledDetail(GuiGraphics g, InstalledModification mod, int dx, int dy, int dw) {
        int cy = dy;
        g.drawString(font, ClientTextUtil.trimToWidth(font, displayName(mod), dw), dx, cy, ArsenalScreenStyle.TEXT, false);
        cy += 12;
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(mod.getSlotType().getTranslationKey())),
                dx, cy, ArsenalScreenStyle.TEXT_DIM, false);
        cy += 12;
        Component statusVal = Component.translatable(mod.isActive()
                ? "gui.arsenalgraft.status_active" : "gui.arsenalgraft.status_inactive");
        g.drawString(font, Component.translatable("gui.arsenalgraft.status", statusVal),
                dx, cy, mod.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE, false);
        cy += 14;
        TemplateSummary summary = summaryFor(mod);
        if (summary != null) {
            int chainEnd = com.arsenalgraft.client.gui.SignalChainCard.render(g, font, summary, dx, cy, dw);
            if (chainEnd > cy) {
                cy = chainEnd + 6;
            }
        }
        cy = renderPlayerLoad(g, dx, cy, dw);
        return cy;
    }

    @Nullable
    private TemplateSummary summaryFor(InstalledModification mod) {
        TemplateSummary summary = ClientModificationCatalog.get(mod.getTemplateId());
        if (summary != null) {
            return summary;
        }
        ModificationTemplate template = mod.getTemplate();
        return template == null ? null : TemplateSummary.from(template);
    }

    /**
     * 模板详情:分区卡片布局。头部(名称+槽位) → 契约链 → 效果 → 路线目标 → 材料。
     * 每个区块用强调色小节标题 + 区块间距,不再挤成一坨灰字。
     */
    private int renderTemplateDetail(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        int cy = dy;

        // 头部:名称 + 槽位,单独一块,与下方内容分隔。
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(), dw), dx, cy, ArsenalScreenStyle.TEXT, false);
        cy += 12;
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(summary.slot().getTranslationKey())),
                dx, cy, ArsenalScreenStyle.TEXT_DIM, false);
        cy += 10;
        cy = renderSlotOccupancy(g, summary, dx, cy, dw);
        cy = renderSynergyPreview(g, summary, dx, cy, dw);
        cy += 4;

        // 信号契约(条件→结果→代价)。
        int chainEnd = com.arsenalgraft.client.gui.SignalChainCard.render(g, font, summary, dx, cy, dw);
        if (chainEnd > cy) {
            cy = chainEnd + 6;
        }

        // 效果描述。
        if (!summary.description().isEmpty()) {
            cy = renderSectionTitle(g, dx, cy, dw, "gui.arsenalgraft.detail_description");
            for (String line : summary.description()) {
                for (var split : font.split(Component.literal(line), dw)) {
                    g.drawString(font, split, dx, cy, ArsenalScreenStyle.TEXT_DIM, false);
                    cy += 10;
                }
            }
            cy += 6;
        }

        cy = renderRouteGoals(g, summary, dx, cy, dw);
        cy = renderMaterials(g, summary, dx, cy, dw);
        cy = renderPlayerLoad(g, dx, cy, dw);
        return cy;
    }

    /**
     * 身体负载区:显示当前已装改造的负载/压力(滚动到详情末尾才可见)。
     * 修复:滚动视口重构时 renderLoad 被整体删除,工坊里看不到身体负载。
     */
    private int renderPlayerLoad(GuiGraphics g, int dx, int dy, int dw) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return dy;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        BodyHostProfile host = BodyProfilePanelSupport.selectedHostProfile();
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(data.getAllModifications(), host);
        dy = renderSectionTitle(g, dx, dy, dw, "gui.arsenalgraft.body_load");
        return BodyProfilePanelSupport.renderLoad(g, font, dx, dy, dw, snapshot, host);
    }

    /** 槽位占用:当前该槽位已装 x / 有效容量。满了显示危险色。 */
    private int renderSlotOccupancy(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return dy;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        SlotType slot = summary.slot();
        int usage = data.slotUsage(slot);
        int capacity = data.effectiveSlotCapacity(slot);
        boolean full = usage >= capacity;
        String line = Component.translatable("gui.arsenalgraft.slot_occupancy",
                Component.translatable(slot.getTranslationKey()), usage, capacity).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, line, dw),
                dx, dy, full ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM, false);
        return dy + 10;
    }

    /** 协同预览:该模板标签命中的协同规则(装了能激活哪些)。 */
    private int renderSynergyPreview(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        if (summary.tags().isEmpty()) {
            return dy;
        }
        List<com.arsenalgraft.synergy.SynergyRule> matched = com.arsenalgraft.synergy.SynergyResolver.resolve(
                new java.util.HashSet<>(summary.tags()));
        if (matched.isEmpty()) {
            return dy;
        }
        int cy = dy;
        g.drawString(font, Component.translatable("gui.arsenalgraft.synergy_tags",
                        String.join(", ", summary.tags())),
                dx, cy, ArsenalScreenStyle.ACCENT, false);
        cy += 10;
        for (com.arsenalgraft.synergy.SynergyRule rule : matched) {
            g.drawString(font, ClientTextUtil.trimToWidth(font,
                            Component.translatable(rule.descriptionKey()).getString(), dw),
                    dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        return cy;
    }

    /** 区块小节标题:强调色小字 + 1px 下划线,把内容块从上一块分隔开。 */
    private int renderSectionTitle(GuiGraphics g, int dx, int dy, int dw, String key) {
        g.drawString(font, Component.translatable(key), dx, dy, ArsenalScreenStyle.ACCENT, false);
        ArsenalScreenStyle.hLine(g, dx, dy + 11, Math.min(dw, 64), ArsenalScreenStyle.LINE);
        return dy + 16;
    }

    private int renderRouteGoals(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        if (!BodyRouteGuide.hasGoals(summary.bodyProfile().route())) {
            return dy;
        }
        dy = renderSectionTitle(g, dx, dy, dw, "gui.arsenalgraft.route_goals");
        int ly = dy;
        for (BodyStage stage : BodyRouteGuide.GOAL_STAGES) {
            Component line = Component.translatable("gui.arsenalgraft.route_goal_line",
                    Component.translatable(stage.translationKey()),
                    Component.translatable(BodyRouteGuide.goalKey(summary.bodyProfile().route(), stage)));
            g.drawString(font, ClientTextUtil.trimToWidth(font, line.getString(), dw),
                    dx + 4, ly, ArsenalScreenStyle.TEXT_DIM, false);
            ly += 10;
        }
        Component acquisition = Component.translatable("gui.arsenalgraft.acquisition",
                Component.translatable(BodyRouteGuide.acquisitionKey(
                        summary.bodyProfile().route(), summary.bodyProfile().stage())));
        g.drawString(font, ClientTextUtil.trimToWidth(font, acquisition.getString(), dw),
                dx, ly, ArsenalScreenStyle.TEXT_DIM, false);
        return ly + 12;
    }


    private int renderMaterials(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        // 按**该阶段要求的品级**统计,而不是一律数基础芯片。数错的后果不只是显示不准:
        // 手里只有共鸣芯片时会判定不可装并禁用按钮,而服务端其实允许——把玩家锁在外面。
        GraftTier required = GraftTier.requiredFor(summary.bodyProfile().stage());
        int grafts = usableChips(required);
        boolean modsOk = summary.hasRequiredMods();
        dy = renderSectionTitle(g, dx, dy, dw, "gui.arsenalgraft.materials");
        int costY = dy;
        boolean chipOk = creative || grafts >= summary.chipCost();
        g.drawString(font, materialLine(required.translationKey(), summary.chipCost(), grafts),
                dx + 4, costY, chipOk ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        for (TemplateRequirement requirement : summary.requirements()) {
            int have = count(requirement.itemId());
            boolean ok = creative || have >= requirement.count();
            costY += 10;
            g.drawString(font, materialLine(requirement.itemId(), requirement.count(), have),
                    dx + 4, costY, ok ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        }
        if (!modsOk) {
            costY += 10;
            g.drawString(font, Component.translatable("tooltip.arsenalgraft.requires_mods", summary.missingRequiredMods()),
                    dx + 4, costY, ArsenalScreenStyle.DANGER, false);
        }
        return costY;
    }

    private void updateButtons() {
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        boolean hasInstalled = installed != null;
        boolean hasTemplate = template != null;
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        boolean canInstall = hasTemplate
                && template.hasRequiredMods()
                && (creative || hasItemRequirements(template))
                && (creative || usableChips(GraftTier.requiredFor(template.bodyProfile().stage()))
                        >= template.chipCost());

        installBtn.visible = hasTemplate || hasInstalled;
        installBtn.active = canInstall || (hasInstalled && ModificationComponentMenu.hasConfigurableComponent(installed));
        installBtn.setMessage(hasInstalled && ModificationComponentMenu.hasConfigurableComponent(installed)
                ? Component.translatable("gui.arsenalgraft.configure")
                : Component.translatable("gui.arsenalgraft.install"));
        toggleBtn.visible = hasInstalled;
        toggleBtn.active = hasInstalled;
        if (hasInstalled) {
            toggleBtn.setMessage(Component.translatable(installed.isActive()
                    ? "gui.arsenalgraft.deactivate" : "gui.arsenalgraft.activate"));
        }
        uninstallBtn.visible = hasInstalled;
        uninstallBtn.active = hasInstalled;
    }

    private void primaryAction() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            if (ModificationComponentMenu.hasConfigurableComponent(installed)) {
                PacketDistributor.sendToServer(new OpenModificationConfigPacket(installed.getId()));
            }
            return;
        }
        TemplateSummary template = selectedTemplate();
        if (template != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.install(template.id()));
        }
    }

    private void toggleSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.toggle(installed.getId()));
        }
    }

    private void uninstallSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.uninstall(installed.getId()));
            selectedInstalledId = null;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            int idx = (int) ((mouseY - listY - 2 + scroll) / ENTRY_H);
            if (idx >= 0 && idx < rows.size()) {
                CatalogRouteLayout.Row row = rows.get(idx);
                if (row.summary() != null) {
                    TemplateSummary s = row.summary();
                    InstalledModification installed = installedFor(s.id());
                    if (installed != null) {
                        selectedInstalledId = installed.getId();
                        selectedTemplateId = null;
                    } else {
                        selectedTemplateId = s.id();
                        selectedInstalledId = null;
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listX = x, listY = y + 16, listW = LEFT_W, listH = h - 16;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (scrollY * 12)));
            return true;
        }
        int detailX = x + LEFT_W + GAP;
        int detailW = w - LEFT_W - GAP;
        int detailH = h - ArsenalScreenStyle.BUTTON_H - 4;
        if (mouseX >= detailX && mouseX < detailX + detailW && mouseY >= y && mouseY < y + detailH) {
            detailScroll = Math.max(0, Math.min(detailMaxScroll,
                    detailScroll - (int) (scrollY * 12)));
            return true;
        }
        return false;
    }

    private InstalledModification installedFor(ResourceLocation templateId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getTemplateId().equals(templateId)) {
                return mod;
            }
        }
        return null;
    }

    @Nullable
    private InstalledModification selectedInstalled() {
        if (selectedInstalledId == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getId().equals(selectedInstalledId)) {
                return mod;
            }
        }
        return null;
    }

    @Nullable
    private TemplateSummary selectedTemplate() {
        return selectedTemplateId == null ? null : ClientModificationCatalog.get(selectedTemplateId);
    }

    /** 供实机验收脚本选中工坊列表第一个模板行,避免坐标在 UI 缩放下漂移。 */
    public void selectFirstTemplateForValidation() {
        refresh();
        for (CatalogRouteLayout.Row row : rows) {
            if (row.summary() != null) {
                TemplateSummary s = row.summary();
                InstalledModification installed = installedFor(s.id());
                if (installed != null) {
                    selectedInstalledId = installed.getId();
                    selectedTemplateId = null;
                } else {
                    selectedTemplateId = s.id();
                    selectedInstalledId = null;
                }
                return;
            }
        }
    }


    private String displayName(InstalledModification mod) {
        ModificationTemplate template = mod.getTemplate();
        return template != null ? template.getDisplayName().getString()
                : ClientModificationCatalog.displayName(mod.getTemplateId());
    }

    private String materialLine(String itemKey, int need, int have) {
        return trim(Component.translatable(itemKey).getString() + "  " + have + " / " + need, 176);
    }

    private String materialLine(ResourceLocation itemId, int need, int have) {
        return trim(itemName(itemId) + "  " + have + " / " + need, 176);
    }

    private String trim(String text, int maxW) {
        return com.arsenalgraft.client.gui.ClientTextUtil.trimToWidth(font, text, Math.max(8, maxW));
    }

    private String itemName(ResourceLocation itemId) {
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            return itemId.toString();
        }
        return BuiltInRegistries.ITEM.get(itemId).getDescription().getString();
    }

    private boolean hasItemRequirements(TemplateSummary summary) {
        for (TemplateRequirement requirement : summary.requirements()) {
            if (count(requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return true;
    }

    private int cachedCount(Item item) {
        Minecraft mc = Minecraft.getInstance();
        long tick = mc.level != null ? mc.level.getGameTime() : 0;
        if (tick == materialCountTick) {
            return cachedGrafts;
        }
        cachedGrafts = count(item);
        materialCountTick = tick;
        return cachedGrafts;
    }

    private int count(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(item)) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    private int count(ResourceLocation itemId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        int count = 0;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(inventory.getItem(i).getItem()))) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    /** 手里能用于该门槛的芯片总数(高品级顶替低品级),语义与服务端 GraftTier.countUsable 一致。 */
    private int usableChips(GraftTier required) {
        int total = 0;
        for (GraftTier tier : GraftTier.values()) {
            if (tier.satisfies(required)) {
                total += cachedCount(tier.item());
            }
        }
        return total;
    }

}
