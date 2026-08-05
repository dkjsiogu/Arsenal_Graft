package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.TemplateRequirement;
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

/**
 * 工坊 - 改造的单一入口。左侧按路线/阶段分组列出全部模板(含路线目标与获得来源),
 * 右侧显示已装/可装详情 + 安装/配置/启停/卸载。合并了原改造库(Catalog)与机械/魔法
 * (Domain)的重叠能力:玩家只需要认这一个地方。
 */
public class WorkshopPanel extends ArsenalPanel {

    private static final int LEFT_W = 150;
    private static final int GAP = 6;
    private static final int ENTRY_H = 13;

    private final List<CatalogRouteLayout.Row> rows = new ArrayList<>();
    private String selectedInstalledId;
    private ResourceLocation selectedTemplateId;
    private int scroll = 0;
    private int maxScroll = 0;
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
                            g, s.id(), listX + 2, ry + (ENTRY_H - 12) / 2, 12);
                    int textX = hasIcon ? listX + 16 : listX + 6;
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
        ArsenalScreenStyle.drawInset(g, dx, dy, dw, h - ArsenalScreenStyle.BUTTON_H - 4);
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        if (installed == null && template == null) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.select_to_install"),
                    dx + 6, dy + 6, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        BodyHostProfile host = BodyProfilePanelSupport.selectedHostProfile();
        BodyLoadSnapshot snapshot = BodyProfilePanelSupport.loadSnapshot(allInstalled(), host);
        int loadBottom = BodyProfilePanelSupport.renderLoad(g, font, dx + 6, dy + 6, dw - 12, snapshot, host);
        ArsenalScreenStyle.drawSeparator(g, dx + 6, loadBottom + 2, dw - 12);
        int detailY = loadBottom + 10;
        if (installed != null) {
            renderInstalledDetail(g, installed, dx + 6, detailY, dw - 12);
        } else {
            renderTemplateDetail(g, template, dx + 6, detailY, dw - 12);
        }
    }

    private void renderInstalledDetail(GuiGraphics g, InstalledModification mod, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, displayName(mod), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(mod.getSlotType().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        Component statusVal = Component.translatable(mod.isActive()
                ? "gui.arsenalgraft.status_active" : "gui.arsenalgraft.status_inactive");
        g.drawString(font, Component.translatable("gui.arsenalgraft.status", statusVal),
                dx, dy + 24, mod.isActive() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.INACTIVE, false);
        // 已装改造也显示信号链,让玩家装完就知道"它感知什么→做什么→付什么代价"。
        TemplateSummary summary = summaryFor(mod);
        int cy = dy + 36;
        if (summary != null) {
            cy = renderSignalChain(g, summary, dx, cy, dw);
        }
        for (String type : mod.getComponents().keySet()) {
            g.drawString(font, "- " + type, dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        BodyProfilePanelSupport.renderProfile(g, font, BodyProfilePanelSupport.profileFor(mod),
                dx, cy + 2, dw, ArsenalScreenStyle.ACCENT);
    }

    /** 从模板摘要构造信号链数据(已装改造的 body 契约来自模板)。 */
    @Nullable
    private TemplateSummary summaryFor(InstalledModification mod) {
        TemplateSummary summary = ClientModificationCatalog.get(mod.getTemplateId());
        if (summary != null) {
            return summary;
        }
        ModificationTemplate template = mod.getTemplate();
        return template == null ? null : TemplateSummary.from(template);
    }

    private void renderTemplateDetail(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, summary.name(), dw), dx, dy, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, Component.translatable("gui.arsenalgraft.slot_type",
                        Component.translatable(summary.slot().getTranslationKey())),
                dx, dy + 12, ArsenalScreenStyle.TEXT_DIM, false);
        int cy = dy + 26;
        // 信号链放最前:玩家第一眼看到"这个改造感知什么→做什么→付什么代价"。
        cy = renderSignalChain(g, summary, dx, cy, dw);
        for (String line : summary.description()) {
            for (var split : font.split(Component.literal(line), dw)) {
                g.drawString(font, split, dx, cy, ArsenalScreenStyle.TEXT_DIM, false);
                cy += 10;
            }
        }
        // 路线目标(成长指引):描述之后,引导未来走向。
        cy = renderRouteGoals(g, summary, dx, cy, dw);
        cy = BodyProfilePanelSupport.renderProfile(g, font, summary.bodyProfile(), dx, cy + 2, dw,
                ArsenalScreenStyle.ACCENT);
        cy = renderTemplateComponents(g, summary, dx, cy);
        renderMaterials(g, summary, dx, dw);
    }

    /**
     * 把改造的 body 契约翻译成「感知→执行→代价→抑制」链,按行纵排。
     * 关键区分:感知行只画 listens 里的感知信号(它响应什么),执行行只画 outputs 里的
     * 动作信号(它触发什么),代价行画 outputs 里的压力(它付出什么),抑制行画调节。
     * 这样玩家看到的是「它感知什么→它做什么→它付什么代价」,而不是一堆混排的信号名。
     */
    private int renderSignalChain(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        var profile = summary.bodyProfile();
        if (!profile.hasLoadData()) {
            return dy;
        }
        int cy = dy;
        g.drawString(font, Component.translatable("gui.arsenalgraft.signal_chain"),
                dx, cy, ArsenalScreenStyle.ACCENT, false);
        cy += 10;

        // listens → 输入侧;outputs → 输出侧
        var listenSense = new java.util.ArrayList<BodySignal>();
        var listenCost = new java.util.ArrayList<BodySignal>();
        for (BodySignal s : profile.listens()) {
            switch (com.arsenalgraft.client.gui.SignalIcons.role(s)) {
                case SENSE -> listenSense.add(s);
                case COST -> listenCost.add(s);
                default -> {
                }
            }
        }
        var outputAction = new java.util.ArrayList<BodySignal>();
        var outputCost = new java.util.ArrayList<BodySignal>();
        var outputRelief = new java.util.ArrayList<BodySignal>();
        for (BodySignal s : profile.outputs()) {
            switch (com.arsenalgraft.client.gui.SignalIcons.role(s)) {
                case ACTION -> outputAction.add(s);
                case COST -> outputCost.add(s);
                case RELIEF -> outputRelief.add(s);
                default -> {
                }
            }
        }
        // 输入侧感知 + 输出侧代价合并成"感知→代价"首行(它感知威胁、它积累代价)
        var sense = new java.util.ArrayList<BodySignal>(listenSense);
        sense.addAll(listenCost);
        var action = outputAction;
        var cost = outputCost;
        var relief = outputRelief;

        int rowH = 11;
        // 感知行
        cy = drawChainRow(g, dx, cy, dw, "gui.arsenalgraft.chain_sense", sense);
        // 执行行(有输出动作才画)
        if (!action.isEmpty()) {
            cy = drawChainRow(g, dx, cy + 1, dw, "gui.arsenalgraft.chain_action", action);
        }
        // 代价行
        if (!cost.isEmpty()) {
            cy = drawChainRow(g, dx, cy + 1, dw, "gui.arsenalgraft.chain_cost", cost);
        }
        // 抑制行
        if (!relief.isEmpty()) {
            cy = drawChainRow(g, dx, cy + 1, dw, "gui.arsenalgraft.chain_relief", relief);
        }
        if (sense.isEmpty() && action.isEmpty() && cost.isEmpty() && relief.isEmpty()) {
            return dy; // 全部为空
        }
        return cy + 2;
    }

    /** 画一行链(标签 + 信号图标),超出宽度换行,返回下一行 y。 */
    private int drawChainRow(GuiGraphics g, int dx, int dy, int dw, String labelKey,
                             java.util.List<BodySignal> signals) {
        int cx = dx;
        int cy = dy;
        g.drawString(font, Component.translatable(labelKey), cx, cy, ArsenalScreenStyle.TEXT_DIM, false);
        cx += font.width(Component.translatable(labelKey)) + 3;
        for (BodySignal signal : signals) {
            if (cx + 8 > dx + dw) {
                cx = dx;
                cy += 11;
                g.drawString(font, "·", cx, cy, ArsenalScreenStyle.TEXT_FAINT, false);
                cx += 8;
            }
            int color = com.arsenalgraft.client.gui.SignalIcons.signalColor(signal);
            g.drawString(font, com.arsenalgraft.client.gui.SignalIcons.glyph(signal), cx, cy, color, false);
            cx += 8;
        }
        return cy;
    }

    private int renderRouteGoals(GuiGraphics g, TemplateSummary summary, int dx, int dy, int dw) {
        if (!BodyRouteGuide.hasGoals(summary.bodyProfile().route())) {
            return dy;
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.route_goals"),
                dx, dy, ArsenalScreenStyle.ACCENT, false);
        int ly = dy + 10;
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
        return ly + 10;
    }

    private int renderTemplateComponents(GuiGraphics g, TemplateSummary summary, int dx, int cy) {
        if (summary.componentTypes().isEmpty()) {
            return cy;
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.components"), dx, cy, ArsenalScreenStyle.ACCENT, false);
        cy += 10;
        for (String type : summary.componentTypes()) {
            g.drawString(font, "- " + type, dx + 4, cy, ArsenalScreenStyle.TEXT_DIM, false);
            cy += 10;
        }
        return cy;
    }

    private void renderMaterials(GuiGraphics g, TemplateSummary summary, int dx, int dw) {
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        int grafts = cachedCount(ArsenalGraft.GRAFT.get());
        boolean modsOk = summary.hasRequiredMods();
        int materialLines = 1 + summary.requirements().size() + (modsOk ? 0 : 1);
        int costY = y + h - ArsenalScreenStyle.BUTTON_H - 14 - materialLines * 10;

        g.drawString(font, Component.translatable("gui.arsenalgraft.materials"), dx, costY, ArsenalScreenStyle.ACCENT, false);
        costY += 10;
        boolean chipOk = creative || grafts >= summary.chipCost();
        g.drawString(font, materialLine("item.arsenalgraft.graft", summary.chipCost(), grafts),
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
                && (creative || cachedCount(ArsenalGraft.GRAFT.get()) >= template.chipCost());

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

    private List<InstalledModification> allInstalled() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return new ArrayList<>(data.getAllModifications());
    }

    private String displayName(InstalledModification mod) {
        ModificationTemplate template = mod.getTemplate();
        return template != null ? template.getDisplayName().getString()
                : ClientModificationCatalog.displayName(mod.getTemplateId());
    }

    private String materialLine(String itemKey, int need, int have) {
        return Component.translatable(itemKey).getString() + "  " + have + " / " + need;
    }

    private String materialLine(ResourceLocation itemId, int need, int have) {
        return itemName(itemId) + "  " + have + " / " + need;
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
}
