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
import java.util.Map;
import java.util.Optional;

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
    private final List<TemplateSummary> ordered = new ArrayList<>();
    private final ModificationLibrary library = new ModificationLibrary();
    private Map<SlotType, int[]> slotBoxes = Map.of();

    private Button installBtn;
    private Button toggleBtn;
    private Button uninstallBtn;
    private Button assimilateBtn;
    private Button manufactureBtn;
    private Button upgradeBtn;
    private Button instanceBtn;
    private Button podBtn;

    public WorkshopPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = WorkshopLayout.libX(x);
        int rightW = WorkshopLayout.libW(w);
        int btnW = (rightW - 12) / 4;
        int btnY = WorkshopLayout.actionRowY(y, h);
        installBtn = screen.addWidget(ArsenalButton.of(rightX, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.install"), b -> primaryAction(),
                ArsenalScreenStyle.OK));
        toggleBtn = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.activate"), b -> toggleSelected()));
        uninstallBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 2, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.uninstall"), b -> uninstallSelected(),
                ArsenalScreenStyle.DANGER));
        assimilateBtn = screen.addWidget(ArsenalButton.of(rightX + (btnW + 4) * 3, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.assimilate"), b -> assimilateSelected(),
                ArsenalScreenStyle.DANGER));
        manufactureBtn = screen.addWidget(ArsenalButton.of(x, screen.footerY(), 64, 18,
                Component.translatable("gui.arsenalgraft.workshop.manufacture"), b -> review(false)));
        upgradeBtn = screen.addWidget(ArsenalButton.of(x + 68, screen.footerY(), 60, 18,
                Component.translatable("gui.arsenalgraft.workshop.upgrade"), b -> review(true)));
        instanceBtn = screen.addWidget(ArsenalButton.of(x + 132, screen.footerY(), 64, 18,
                Component.translatable("gui.arsenalgraft.workshop.switch_instance"), b -> cycleInstance()));
        screen.addWidget(ArsenalButton.of(x + 200, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.workshop.equipment_graft"), b -> PacketDistributor.sendToServer(new com.arsenalgraft.network.OpenEquipmentGraftPacket())));
        podBtn = screen.addWidget(ArsenalButton.of(x + 272, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.workshop.craft_pod"), b -> craftPodSelected()));
        updateButtons();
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
        Minecraft mc = Minecraft.getInstance();
        PlayerModificationData data = mc.player == null
                ? null : mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean creative = mc.player != null && mc.player.isCreative();

        // 左:玩家躯体(空间信息用空间表达)。右:改造库(搜索/筛选/网格)。
        // 取代原来的"列表左 + 详情右"——130 个改造用列表浏览要不停滚动逐行读名字,
        // 这正是"器官配置效率太低"的来源。
        ArsenalScreenStyle.drawInset(g, x, y + 12, WorkshopLayout.BODY_W, h - 12);
        g.drawString(font, Component.translatable("gui.arsenalgraft.body_map"),
                x + 4, y + 2, ArsenalScreenStyle.ACCENT, false);
        if (data != null) {
            slotBoxes = BodySilhouette.render(g, x + 4, y + 16, WorkshopLayout.BODY_W - 8,
                    WorkshopLayout.bodyH(h), data, library.slotFilter());
        }

        int libX = WorkshopLayout.libX(x);
        int libW = WorkshopLayout.libW(w);
        library.render(g, libX, y, libW, WorkshopLayout.libraryH(y, h),
                ordered, selectedTemplateId, this::isInstalled, mouseX, mouseY);
        ModificationDetailCard.render(g, font, libX, WorkshopLayout.detailY(y, h), libW, WorkshopLayout.DETAIL_H,
                selectedTemplate(), selectedInstalled(), data, creative,
                this::usableChips, this::count);
        updateButtons();

        // tooltip 最后画:它要压在网格之上,而不是被下一个格子盖掉。
        TemplateSummary hovered = library.hovered();
        if (hovered != null) {
            com.arsenalgraft.client.gui.ArsenalTooltip.render(g, font,
                    ModificationDetailCard.tooltip(hovered), mouseX, mouseY);
        }
    }

    private void updateButtons() {
        InstalledModification installed = selectedInstalled();
        TemplateSummary template = selectedTemplate();
        boolean hasOwned = installed != null;
        boolean hasInstalled = hasOwned && equipped(installed);
        boolean hasTemplate = template != null;
        Minecraft mc = Minecraft.getInstance();
        boolean creative = mc.player != null && mc.player.isCreative();
        boolean canInstall = hasTemplate
                && template.hasRequiredMods()
                && (creative || hasItemRequirements(template))
                && (creative || usableChips(GraftTier.requiredFor(template.id(), template.bodyProfile().stage(), 1))
                        >= template.chipCost());

        installBtn.visible = hasTemplate || hasInstalled;
        installBtn.active = hasOwned && !hasInstalled || canInstall || (hasInstalled && ModificationComponentMenu.hasConfigurableComponent(installed));
        installBtn.setMessage(hasInstalled && ModificationComponentMenu.hasConfigurableComponent(installed)
                ? Component.translatable("gui.arsenalgraft.configure")
                : Component.translatable(hasOwned && !hasInstalled
                ? "gui.arsenalgraft.workshop.equip_free"
                : "gui.arsenalgraft.workshop.craft"));
        toggleBtn.visible = hasInstalled;
        toggleBtn.active = hasInstalled && !installed.isAssimilated();
        assimilateBtn.visible = hasInstalled;
        assimilateBtn.active = hasInstalled && installed.getSlotType() == SlotType.INTERNAL
                && !installed.isAssimilated();
        if (hasInstalled) {
            toggleBtn.setMessage(Component.translatable(installed.isActive()
                    ? "gui.arsenalgraft.deactivate" : "gui.arsenalgraft.activate"));
        }
        uninstallBtn.visible = hasInstalled;
        uninstallBtn.active = hasInstalled;
        manufactureBtn.active = hasTemplate;
        if (podBtn != null) podBtn.active = hasTemplate && template.hasRequiredMods();
        upgradeBtn.active = hasOwned && com.arsenalgraft.client.rift.ClientConquestState.snapshot()
                .getCompound("UpgradeOffers").getCompound(installed.getId()).getBoolean("Available");
        instanceBtn.active = hasTemplate && ownedInstances(template.id()).size() > 1;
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
            }
            return;
        }
        TemplateSummary template = selectedTemplate();
        if (template != null) {
            review(false);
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

    /** 同化:实例留在身上(规则与组件照旧),只是不再占槽位;故不像卸载那样清选中。 */
    private void assimilateSelected() {
        InstalledModification installed = selectedInstalled();
        if (installed != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.assimilate(installed.getId()));
        }
    }

    private void craftPodSelected() {
        TemplateSummary template = selectedTemplate();
        if (template != null) {
            PacketDistributor.sendToServer(ModificationActionPacket.craftPod(template.id()));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 点身体部位 = 把库筛到只剩装得进那儿的改造。这是"左边选位置、右边选东西"的联动。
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
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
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

    private void review(boolean upgrade) {
        TemplateSummary template = selectedTemplate();
        if (template == null) return;
        var mod = selectedInstalled();
        if (upgrade && mod == null) return;
        Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ModificationOrderScreen(screen, template,
                upgrade ? mod.getId() : null));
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

    private long count(Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        long count = com.arsenalgraft.client.rift.ClientConquestState.count(BuiltInRegistries.ITEM.getKey(item));
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) {
            if (com.arsenalgraft.rift.conquest.MaterialPayment.fungible(inventory.getItem(i)) && inventory.getItem(i).is(item)) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    private long count(ResourceLocation itemId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        long count = com.arsenalgraft.client.rift.ClientConquestState.count(itemId);
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) {
            if (com.arsenalgraft.rift.conquest.MaterialPayment.fungible(inventory.getItem(i))
                    && itemId.equals(BuiltInRegistries.ITEM.getKey(inventory.getItem(i).getItem()))) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    /**
     * 手里能用于该门槛的芯片总数(高品级顶替低品级),语义与服务端 GraftTier.countUsable 一致。
     *
     * <p>原先这里走一个"按 tick 缓存"的 {@code cachedCount},但缓存只按 tick 判有效、
     * <b>不按物品</b>——同一 tick 里连问三个品级会拿到第一次算出的那个数,
     * 于是三级芯片一律显示成基础芯片的数量,按钮的可用性也跟着错。
     * 一次全背包扫描 36 格 ×3 而已,不值得为它引一层会算错的缓存。</p>
     */
    private long usableChips(GraftTier required) {
        long total = 0;
        for (GraftTier tier : GraftTier.values()) {
            if (tier.satisfies(required)) {
                total += count(tier.item());
            }
        }
        return total;
    }
}
