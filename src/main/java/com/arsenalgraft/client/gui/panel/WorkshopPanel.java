package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.SurgicalTableProximityCache;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.network.OpenModificationConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 工坊:躯体图(左) + 改造库(右) + 详情卡片,改造的单一浏览与安装入口。
 *
 * <p>分区几何全部走 {@link WorkshopLayout} —— 第一版渲染和详情各算各的高度,
 * 差了 100px,底板一路画到终端窗口外面。</p>
 */
public class WorkshopPanel extends ArsenalPanel {

    private String selectedInstalledId;
    private ResourceLocation selectedTemplateId;
    private long catalogRevision = Long.MIN_VALUE;
    private boolean scopeInitialized;
    private final List<TemplateSummary> ordered = new ArrayList<>();
    private final ModificationLibrary library = new ModificationLibrary();
    private Map<SlotType, int[]> slotBoxes = Map.of();

    private Button installBtn;
    private Button toggleBtn;
    private Button uninstallBtn;
    private Button assimilateBtn;
    private Button upgradeBtn;
    private Button instanceBtn;
    private Button equipGraftBtn;
    private Button podBtn;

    private int statusPillX, statusPillY, statusPillW, statusPillH;
    private int filterClearX, filterClearY, filterClearW, filterClearH;

    public WorkshopPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = WorkshopLayout.libX(x);
        int rightW = WorkshopLayout.libW(w);
        int btnW = (rightW - 12) / 4;
        int btnY = WorkshopLayout.actionRowY(y, h);
        installBtn = screen.addWidget(ArsenalButton.primary(rightX, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.install"), b -> primaryAction()));
        podBtn = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.workshop.craft_pod"), b -> craftSecondaryAction()));
        toggleBtn = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.activate"), b -> toggleSelected()));
        uninstallBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 2, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.uninstall"), b -> uninstallSelected(),
                ArsenalScreenStyle.DANGER));
        assimilateBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 3, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.assimilate"), b -> assimilateSelected(),
                ArsenalScreenStyle.DANGER));

        int footerRight = RiftPanelLayout.closeX(screen.rightEdge()) - 6;
        equipGraftBtn = screen.addWidget(ArsenalButton.of(footerRight - 64, screen.footerY(), 64, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.workshop.equipment_graft"),
                b -> PacketDistributor.sendToServer(new com.arsenalgraft.network.OpenEquipmentGraftPacket())));
        upgradeBtn = screen.addWidget(ArsenalButton.of(footerRight - 126, screen.footerY(), 58, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.workshop.upgrade"), b -> review(true, false),
                ArsenalScreenStyle.COPPER));
        instanceBtn = screen.addWidget(ArsenalButton.of(footerRight - 190, screen.footerY(), 60, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.workshop.switch_instance"), b -> cycleInstance()));

        initDefaultScope();
        updateButtons();
    }

    private void initDefaultScope() {
        if (scopeInitialized) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        scopeInitialized = true;
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (!mc.player.isCreative() && data.getInstalledCount() < 2) {
            library.setScopeFilter(ModificationLibrary.ScopeFilter.EARLY);
        } else {
            library.setScopeFilter(ModificationLibrary.ScopeFilter.ALL);
        }
    }

    private void refresh() {
        long revision = ClientModificationCatalog.revision();
        if (revision == catalogRevision) {
            return;
        }
        ordered.clear();
        ordered.addAll(CatalogRouteLayout.ordered(ClientModificationCatalog.all()));
        catalogRevision = revision;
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
        initDefaultScope();
        Minecraft mc = Minecraft.getInstance();
        PlayerModificationData data = mc.player == null
                ? null : mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean creative = mc.player != null && mc.player.isCreative();

        ArsenalScreenStyle.drawInset(g, x, y + 12, WorkshopLayout.BODY_W, h - 12);
        g.drawString(font, Component.translatable("gui.arsenalgraft.body_map"),
                x + 4, y + 2, ArsenalScreenStyle.ACCENT, false);

        SlotType activeFilter = library.slotFilter();
        filterClearW = 0;
        if (activeFilter != null) {
            Component tag = Component.translatable("gui.arsenalgraft.body_filter_active",
                    Component.translatable(activeFilter.getTranslationKey()));
            int tw = font.width(tag) + 6;
            filterClearX = x + WorkshopLayout.BODY_W - tw;
            filterClearY = y + 1;
            filterClearW = tw;
            filterClearH = 10;
            g.fill(filterClearX, filterClearY, filterClearX + tw, filterClearY + 10, 0xFF281D13);
            ArsenalScreenStyle.border1px(g, filterClearX, filterClearY, tw, 10, ArsenalScreenStyle.COPPER_DIM);
            g.drawString(font, tag, filterClearX + 3, filterClearY + 1, ArsenalScreenStyle.COPPER, false);
        } else {
            Component hint = Component.translatable("gui.arsenalgraft.body_filter_hint");
            g.drawString(font, hint, x + WorkshopLayout.BODY_W - font.width(hint) - 2, y + 2,
                    ArsenalScreenStyle.TEXT_FAINT, false);
        }

        if (data != null) {
            slotBoxes = BodySilhouette.render(g, x + 4, y + 16, WorkshopLayout.BODY_W - 8,
                    WorkshopLayout.bodyH(h), data, activeFilter);
        }

        int libX = WorkshopLayout.libX(x);
        int libW = WorkshopLayout.libW(w);
        List<TemplateSummary> shown = library.render(g, libX, y, libW, WorkshopLayout.libraryH(y, h),
                ordered, selectedTemplateId, this::isInstalled,
                t -> canCraftTemplate(t, creative), mouseX, mouseY);
        if (selectedTemplateId == null && !shown.isEmpty()) {
            select(shown.get(0).id());
        }
        ModificationDetailCard.render(g, font, libX, WorkshopLayout.detailY(y, h), libW, WorkshopLayout.DETAIL_H,
                selectedTemplate(), selectedInstalled(), data, creative,
                this::usableChips, this::count);
        updateButtons();
        renderSurgicalStatusPill(g, creative);

        TemplateSummary hovered = library.hovered();
        if (hovered != null && !hovered.id().equals(selectedTemplateId)) {
            com.arsenalgraft.client.gui.ArsenalTooltip.render(g, font,
                    ModificationDetailCard.tooltip(hovered), mouseX, mouseY);
        } else if (statusPillW > 0 && mouseX >= statusPillX && mouseX < statusPillX + statusPillW
                && mouseY >= statusPillY && mouseY < statusPillY + statusPillH) {
            com.arsenalgraft.client.gui.ArsenalTooltip.render(g, font,
                    surgicalStatusTooltip(creative), mouseX, mouseY);
        }
    }

    private boolean atSurgicalTable() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (mc.player.isCreative()
                || com.arsenalgraft.body.OrganCapabilityResolver.canFieldReconstruct(mc.player)
                || !com.arsenalgraft.config.ArsenalConfig.requireSurgicalTableForImplant()
                || SurgicalTableProximityCache.isNearby(mc.player));
    }

    private void renderSurgicalStatusPill(GuiGraphics g, boolean creative) {
        Minecraft mc = Minecraft.getInstance();
        boolean sovereign = mc.player != null && !creative
                && com.arsenalgraft.body.OrganCapabilityResolver.canFieldReconstruct(mc.player);
        boolean ready = atSurgicalTable();
        Component label = Component.translatable(sovereign
                ? "gui.arsenalgraft.terminal.mode_sovereign"
                : ready
                ? "gui.arsenalgraft.workshop.table_ready"
                : "gui.arsenalgraft.workshop.table_needed");
        statusPillX = x;
        statusPillY = screen.footerY();
        statusPillW = Math.min(182, font.width(label) + 22);
        statusPillH = ArsenalScreenStyle.BUTTON_H;
        g.fill(statusPillX, statusPillY, statusPillX + statusPillW, statusPillY + statusPillH,
                sovereign ? 0xFF0E232B : (ready ? 0xFF0E211D : 0xFF231911));
        ArsenalScreenStyle.border1px(g, statusPillX, statusPillY, statusPillW, statusPillH,
                sovereign ? 0xFF3E9AB0 : (ready ? 0xFF2F6E5A : ArsenalScreenStyle.COPPER_DIM));
        com.arsenalgraft.client.hud.HudSkin.icon(g,
                sovereign ? com.arsenalgraft.client.hud.HudSkin.ICON_CHIP : com.arsenalgraft.client.hud.HudSkin.ICON_TABLE,
                statusPillX + 4, statusPillY + 3, 10);
        g.drawString(font, label, statusPillX + 17, statusPillY + 4,
                sovereign ? 0xFF5CE6F5 : (ready ? ArsenalScreenStyle.OK : ArsenalScreenStyle.COPPER), false);
    }

    private List<Component> surgicalStatusTooltip(boolean creative) {
        boolean ready = atSurgicalTable();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(ready
                ? "gui.arsenalgraft.workshop.table_ready_tip_title"
                : "gui.arsenalgraft.workshop.table_needed_tip_title"));
        lines.add(Component.translatable(ready
                ? "gui.arsenalgraft.workshop.table_ready_tip_body"
                : "gui.arsenalgraft.workshop.table_needed_tip_body"));
        lines.add(Component.translatable("gui.arsenalgraft.workshop.table_recipe_hint"));
        return lines;
    }

    private boolean canCraftTemplate(TemplateSummary template, boolean creative) {
        return template.hasRequiredMods()
                && (creative || hasItemRequirements(template))
                && (creative || usableChips(GraftTier.requiredFor(template.id(), template.bodyProfile().stage(), 1))
                        >= template.chipCost());
    }

    private void updateButtons() {
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        boolean hasOwned = installed != null;
        boolean hasInstalled = hasOwned && equipped(installed);
        boolean hasTemplate = template != null;
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        boolean nearTable = atSurgicalTable();
        boolean canInstall = hasTemplate && canCraftTemplate(template, creative);

        int rightX = WorkshopLayout.libX(x);
        int rightW = WorkshopLayout.libW(w);
        int btnY = WorkshopLayout.actionRowY(y, h);

        List<Button> row = new ArrayList<>(4);
        installBtn.visible = false;
        podBtn.visible = false;
        toggleBtn.visible = false;
        uninstallBtn.visible = false;
        assimilateBtn.visible = false;
        boolean podInFooter = false;

        if (hasInstalled) {
            boolean configurable = ModificationComponentMenu.hasConfigurableComponent(installed);
            installBtn.visible = true;
            installBtn.active = configurable || hasTemplate;
            installBtn.setMessage(Component.translatable(configurable
                    ? "gui.arsenalgraft.configure"
                    : "gui.arsenalgraft.workshop.craft_another"));
            row.add(installBtn);

            boolean canCraftAnother = configurable && hasTemplate
                    && ownedInstances(template.id()).size() < template.maxInstallCount();
            boolean showAssimilate = !installed.isAssimilated();

            if (canCraftAnother) {
                podBtn.visible = true;
                podBtn.active = template.hasRequiredMods();
                podBtn.setMessage(Component.translatable(nearTable
                        ? "gui.arsenalgraft.workshop.craft_another"
                        : "gui.arsenalgraft.workshop.craft_pod"));
                if (!showAssimilate) {
                    row.add(podBtn);
                } else {
                    podInFooter = true;
                }
            }

            toggleBtn.visible = true;
            // 同化后仍可按意志自由静默/重启（仅不可卸载）。
            toggleBtn.active = true;
            toggleBtn.setMessage(Component.translatable(installed.isActive()
                    ? "gui.arsenalgraft.deactivate" : "gui.arsenalgraft.activate"));
            row.add(toggleBtn);

            uninstallBtn.visible = true;
            uninstallBtn.active = true;
            row.add(uninstallBtn);

            if (showAssimilate) {
                assimilateBtn.visible = true;
                assimilateBtn.active = true;
                row.add(assimilateBtn);
            }
        } else if (hasTemplate) {
            installBtn.visible = true;
            if (hasOwned) {
                installBtn.active = true;
                installBtn.setMessage(Component.translatable("gui.arsenalgraft.workshop.equip_free"));
                row.add(installBtn);

                podBtn.visible = true;
                podBtn.active = template.hasRequiredMods();
                podBtn.setMessage(Component.translatable("gui.arsenalgraft.workshop.craft_pod"));
                row.add(podBtn);
            } else if (nearTable) {
                installBtn.active = canInstall;
                installBtn.setMessage(Component.translatable("gui.arsenalgraft.workshop.implant"));
                row.add(installBtn);

                podBtn.visible = true;
                podBtn.active = template.hasRequiredMods();
                podBtn.setMessage(Component.translatable("gui.arsenalgraft.workshop.craft_pod"));
                row.add(podBtn);
            } else {
                installBtn.active = template.hasRequiredMods();
                installBtn.setMessage(Component.translatable("gui.arsenalgraft.workshop.craft_pod"));
                row.add(installBtn);
            }
        }

        if (!row.isEmpty()) {
            int gap = 4;
            int each = (rightW - gap * (row.size() - 1)) / row.size();
            int cursor = rightX;
            for (int i = 0; i < row.size(); i++) {
                Button b = row.get(i);
                int bw = (i == row.size() - 1) ? (rightX + rightW - cursor) : each;
                b.setX(cursor);
                b.setY(btnY);
                b.setWidth(bw);
                cursor += bw + gap;
            }
        }

        boolean upgradeReady = hasOwned && com.arsenalgraft.client.rift.ClientConquestState.snapshot()
                .getCompound("UpgradeOffers").getCompound(installed.getId()).getBoolean("Available");
        boolean multiInstance = hasTemplate && ownedInstances(template.id()).size() > 1;
        int cursor = equipGraftBtn.getX() - 4;
        upgradeBtn.visible = upgradeReady;
        upgradeBtn.active = upgradeReady;
        if (upgradeReady) {
            cursor -= upgradeBtn.getWidth();
            upgradeBtn.setX(cursor);
            cursor -= 4;
        }
        instanceBtn.visible = multiInstance;
        instanceBtn.active = multiInstance;
        if (multiInstance) {
            cursor -= instanceBtn.getWidth();
            instanceBtn.setX(cursor);
            cursor -= 4;
        }
        if (podInFooter) {
            podBtn.setWidth(60);
            cursor -= podBtn.getWidth();
            podBtn.setX(cursor);
            podBtn.setY(screen.footerY());
        }
    }

    private void primaryAction() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            if (!equipped(installed)) {
                PacketDistributor.sendToServer(ModificationActionPacket.equip(installed.getId()));
                return;
            }
            if (ModificationComponentMenu.hasConfigurableComponent(installed)) {
                PacketDistributor.sendToServer(new OpenModificationConfigPacket(installed.getId()));
                return;
            }
            review(false, !atSurgicalTable());
            return;
        }
        TemplateSummary template = selectedTemplate();
        if (template != null) {
            review(false, !atSurgicalTable());
        }
    }

    private void craftSecondaryAction() {
        InstalledModification installed = selectedInstalled();
        if (installed != null && equipped(installed) && ModificationComponentMenu.hasConfigurableComponent(installed)) {
            review(false, !atSurgicalTable());
            return;
        }
        review(false, true);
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

    /** 同化:实例留在身上(规则与组件照旧),只是不再占槽位;故不像卸载那样清选中。 */
    private void assimilateSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.assimilate(installed.getId()));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && filterClearW > 0
                && mouseX >= filterClearX && mouseX <= filterClearX + filterClearW
                && mouseY >= filterClearY && mouseY <= filterClearY + filterClearH) {
            library.setSlotFilter(null);
            return true;
        }
        for (var e : slotBoxes.entrySet()) {
            if (BodySilhouette.hit(e.getValue(), mouseX, mouseY)) {
                library.setSlotFilter(e.getKey());
                return true;
            }
        }
        var picked = library.mouseClicked(mouseX, mouseY, WorkshopLayout.libX(x), WorkshopLayout.libW(w));
        if (picked != null) {
            select(picked.id());
            return true;
        }
        return false;
    }

    /**
     * 选中一件改造。
     *
     * <p>关键在第二行:如果这件<b>已经装在身上</b>,必须把实例也选中。第一版只设模板 id,
     * 于是 {@code selectedInstalled()} 永远是 null,"停用"和"卸载"两个按钮在工坊里
     * 从来点不亮——重写把整条卸载路径给弄丢了,而按钮还大喇喇地摆在那儿。</p>
     */
    private void select(ResourceLocation templateId) {
        selectedTemplateId = templateId;
        InstalledModification installed = ownedInstances(templateId).stream().findFirst().orElse(null);
        selectedInstalledId = installed == null ? null : installed.getId();
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        return library.charTyped(ch);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 退格删搜索词。只在搜索框聚焦时消费,否则会吃掉 ESC/E 之类的关界面按键。
        return keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && library.backspace();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        library.scroll(scrollY);
        return true;
    }

    private boolean isInstalled(ResourceLocation templateId) {
        return installedFor(templateId) != null;
    }

    @Nullable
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        if (selectedInstalledId == null && selectedTemplateId != null) {
            var first = ownedInstances(selectedTemplateId).stream().findFirst().orElse(null);
            if (first != null) selectedInstalledId = first.getId();
        }
        for (InstalledModification mod : ownedInstances(selectedTemplateId)) {
            if (mod.getId().equals(selectedInstalledId)) {
                return mod;
            }
        }
        return null;
    }

    private boolean equipped(InstalledModification mod) {
        var player = Minecraft.getInstance().player;
        return player != null && player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getModification(mod.getSlotId()) != null;
    }

    private List<InstalledModification> ownedInstances(ResourceLocation template) {
        var player = Minecraft.getInstance().player;
        if (player == null || template == null) return List.of();
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return java.util.stream.Stream.concat(data.getAllModifications().stream(), data.getStoredModifications().stream())
                .filter(mod -> mod.getTemplateId().equals(template)).sorted(java.util.Comparator
                        .comparing((InstalledModification mod) -> !equipped(mod)).thenComparing(InstalledModification::getId)).toList();
    }

    private void cycleInstance() {
        List<InstalledModification> instances = ownedInstances(selectedTemplateId);
        if (instances.isEmpty()) return;
        var current = selectedInstalled();
        selectedInstalledId = instances.get((instances.indexOf(current) + 1) % instances.size()).getId();
    }

    private void review(boolean upgrade, boolean craftAsPod) {
        TemplateSummary template = selectedTemplate();
        if (template == null) return;
        var mod = selectedInstalled();
        if (upgrade && mod == null) return;
        Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ModificationOrderScreen(screen, template,
                upgrade ? mod.getId() : null, craftAsPod));
    }

    @Nullable
    private TemplateSummary selectedTemplate() {
        return selectedTemplateId == null ? null : ClientModificationCatalog.get(selectedTemplateId);
    }

    // =====================================================================
    // 实机验收钩子:坐标取自上一帧真正画出来的命中框,而不是脚本自己再算一遍。
    // 脚本重算坐标只能验证"我算得和我算得一样",验证不了渲染与点击是否对得上。
    // =====================================================================

    /** 选中网格里的第一件改造(与库区第一个格子一致)。 */
    public void selectFirstTemplateForValidation() {
        refresh();
        if (!ordered.isEmpty()) {
            select(ordered.get(0).id());
        }
    }

    /** 躯体图上某部位槽位点的中心坐标 {x, y};该部位没画出来时返回 null。 */
    @Nullable
    public int[] slotDotCenterForValidation(SlotType slot) {
        int[] box = slotBoxes.get(slot);
        return box == null ? null : new int[]{box[0] + box[2] / 2, box[1] + box[3] / 2};
    }

    @Nullable
    public SlotType librarySlotFilterForValidation() {
        return library.slotFilter();
    }

    public int libraryVisibleCountForValidation() {
        return library.visibleCount();
    }

    /** 网格里第一个"已装"格子的中心;用来验证选中已装改造后卸载路径是否接着。 */
    @Nullable
    public int[] installedCellCenterForValidation() {
        return library.cellCenter(this::isInstalled);
    }

    /** 网格里第一个格子的中心。 */
    @Nullable
    public int[] firstCellCenterForValidation() {
        return library.cellCenter(id -> true);
    }

    /** 搜索框中心。 */
    public int[] searchBoxCenterForValidation() {
        return library.searchBoxCenter();
    }

    /** 搜索框当前是否聚焦(聚焦才吃字符)。 */
    public boolean searchFocusedForValidation() {
        return library.searchFocused();
    }

    /** 卸载按钮当前是否真的可点(重写一度把这条路径整个弄丢了)。 */
    public boolean uninstallEnabledForValidation() {
        return uninstallBtn != null && uninstallBtn.visible && uninstallBtn.active;
    }

    public String selectedInstalledIdForValidation() { return selectedInstalledId; }

    public int[] uninstallCenterForValidation() {
        return new int[]{uninstallBtn.getX() + uninstallBtn.getWidth() / 2,
                uninstallBtn.getY() + uninstallBtn.getHeight() / 2};
    }

    /** 同化按钮当前是否真的可点(只对内腔器官、且尚未同化)。 */
    public boolean assimilateEnabledForValidation() {
        return assimilateBtn != null && assimilateBtn.visible && assimilateBtn.active;
    }

    public int[] assimilateCenterForValidation() {
        return new int[]{assimilateBtn.getX() + assimilateBtn.getWidth() / 2,
                assimilateBtn.getY() + assimilateBtn.getHeight() / 2};
    }

    /** 实机验收：按真实滚动路径把库往下滚（负值向下），好让目标格子进入已布局范围。 */
    public void scrollLibraryForValidation(double notches) {
        library.scroll(notches);
    }

    /** 详情卡片当前显示的改造名;空选时为空串。 */
    public String selectedNameForValidation() {
        TemplateSummary summary = selectedTemplate();
        return summary == null ? "" : summary.name();
    }

    private boolean hasItemRequirements(TemplateSummary summary) {
        for (TemplateRequirement requirement : summary.requirements()) {
            if (count(requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return true;
    }

    private long count(ResourceLocation requirement) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0L;
        return ClientConquestState.countRegisteredWithSubstitutes(requirement, player);
    }

    /**
     * 手里能用于该门槛的芯片总数(高品级顶替低品级),语义与服务端 GraftTier.countUsable 一致。
     */
    private long usableChips(GraftTier required) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0L;
        long total = 0;
        for (GraftTier tier : GraftTier.values()) {
            if (tier.satisfies(required)) {
                total += ClientConquestState.countExactWithInventory(tier.item(), player);
            }
        }
        return total;
    }
}
