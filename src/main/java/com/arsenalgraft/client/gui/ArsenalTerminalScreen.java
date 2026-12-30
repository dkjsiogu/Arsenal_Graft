package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.panel.ArsenalPanel;
import com.arsenalgraft.client.gui.panel.HostsPanel;
import com.arsenalgraft.client.gui.panel.OverviewPanel;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.client.gui.panel.WorkshopPanel;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.hud.HudSkin;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * ArsenalTerminalScreen - 改造终端主界面(唯一管理入口)
 *
 * 顶部标签栏切换,内容委托给对应 {@link ArsenalPanel}。四个常驻标签:概览/工坊/宿主/镇守。
 * 镇守(Rift)控制台不再隐藏——右键祭坛切到该标签;宿主标签融合"自身协议"与"部署宿主"两节。
 * 临床手术风(见 {@link ArsenalScreenStyle})。
 */
public class ArsenalTerminalScreen extends ArsenalBaseScreen {

    public enum Tab {
        OVERVIEW("gui.arsenalgraft.tab_overview"),
        WORKSHOP("gui.arsenalgraft.tab_workshop"),
        HOSTS("gui.arsenalgraft.tab_hosts"),
        RIFT("gui.arsenalgraft.tab_rift");

        public final String key;
        Tab(String key) { this.key = key; }
    }

    private int leftPos;
    private int topPos;

    // 标签栏布局
    private int tabBarX, tabBarY, tabW;
    private static final int TAB_H = ArsenalScreenStyle.TAB_H;

    // 底部按钮行 Y
    private int footerY;

    private final Map<Tab, ArsenalPanel> panels = new EnumMap<>(Tab.class);
    private List<Tab> visibleTabs = List.of();
    private Tab activeTab = Tab.OVERVIEW;
    private ArsenalPanel activePanel;
    private ArsenalButton opening;
    private ArsenalButton composerBtn;

    public ArsenalTerminalScreen() {
        super(Component.translatable("gui.arsenalgraft.modification_manager"));
    }

    public ArsenalTerminalScreen(Tab initialTab) {
        this();
        this.activeTab = initialTab;
    }

    @Override
    protected void init() {
        super.init();
        this.leftPos = GuidanceSidebar.terminalLeft(this.width, RiftPanelLayout.TERMINAL_W);
        this.topPos = (this.height - RiftPanelLayout.TERMINAL_H) / 2;

        this.tabBarX = RiftPanelLayout.contentX(leftPos);
        this.tabBarY = topPos + RiftPanelLayout.TAB_BAR_Y_OFFSET;
        this.footerY = RiftPanelLayout.footerY(topPos);

        // 首次创建面板
        if (panels.isEmpty()) {
            panels.put(Tab.OVERVIEW, new OverviewPanel(this));
            panels.put(Tab.WORKSHOP, new WorkshopPanel(this));
            panels.put(Tab.HOSTS, new HostsPanel(this));
            panels.put(Tab.RIFT, new RiftPanel(this));
        }
        this.visibleTabs = new ArrayList<>(List.of(Tab.values()));
        this.tabW = RiftPanelLayout.tabWidth(visibleTabs.size());
        this.activePanel = panels.get(activeTab);
        rebuild();
    }

    /** 切换标签时清空并重建按钮 + 重新 init 当前面板。 */
    private void rebuild() {
        clearWidgets();
        opening = addRenderableWidget(ArsenalButton.primary(leftPos + 181, topPos + 4, 102, 16,
                Component.translatable("opening.arsenalgraft.title"),
                b -> minecraft.setScreen(new OpeningJourneyScreen(this))));
        composerBtn = addRenderableWidget(ArsenalButton.of(leftPos + 287, topPos + 4, 48, 16,
                Component.translatable("gui.arsenalgraft.terminal.open_composer"),
                b -> minecraft.setScreen(new ArcaneArtsScreen()), ArsenalScreenStyle.ACCENT));

        // 关闭按钮（底部右侧）
        addRenderableWidget(ArsenalButton.of(
                RiftPanelLayout.closeX(rightEdge()), footerY, RiftPanelLayout.CLOSE_W, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.close"),
                b -> onClose(), ArsenalScreenStyle.DANGER));

        // 内容区域
        int contentX = RiftPanelLayout.contentX(leftPos);
        int contentY = RiftPanelLayout.contentY(topPos);
        int contentW = RiftPanelLayout.contentW();
        int contentH = RiftPanelLayout.contentH(footerY, contentY);
        activePanel.setBounds(contentX, contentY, contentW, contentH);
        activePanel.init();
    }

    public void switchTab(Tab tab) {
        setActiveTab(tab);
    }

    private void setActiveTab(Tab tab) {
        if (tab != activeTab) {
            activeTab = tab;
            activePanel = panels.get(tab);
            rebuild();
        }
    }

    /** 供面板注册按钮使用。 */
    public <T extends AbstractWidget> T addWidget(T widget) {
        return addRenderableWidget(widget);
    }

    /** 底部按钮行 Y（供面板放置动作按钮）。 */
    public int footerY() {
        return footerY;
    }

    public int leftPos() { return leftPos; }
    public int rightEdge() { return leftPos + RiftPanelLayout.TERMINAL_W; }

    /** 当前激活面板(供客户端网络 handler 把数据投给正确面板)。 */
    public ArsenalPanel activePanel() {
        return activePanel;
    }

    @Override
    public void render(@Nonnull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x62090D11);

        Component screenTitle = switch (activeTab) {
            case OVERVIEW -> Component.translatable("gui.arsenalgraft.modification_manager");
            case WORKSHOP -> Component.translatable("gui.arsenalgraft.workshop_terminal");
            case HOSTS -> Component.translatable("gui.arsenalgraft.host_terminal");
            case RIFT -> Component.translatable("gui.arsenalgraft.rift_terminal");
        };
        ArsenalScreenStyle.drawPanel(g, leftPos, topPos,
                RiftPanelLayout.TERMINAL_W, RiftPanelLayout.TERMINAL_H);
        GuidanceSidebar.render(g, leftPos, rightEdge(), topPos, Math.max(RiftPanelLayout.TERMINAL_H, height - topPos - 4), width);

        int titleY = topPos + 5;
        opening.visible = minecraft.player != null && !minecraft.player.isCreative() && !minecraft.player.isSpectator()
                && minecraft.player.level().dimension().location().equals(com.arsenalgraft.progression.OpeningJourney.OVERWORLD);
        if (opening.visible) {
            var journey = com.arsenalgraft.client.guidance.GuidedObjectives.journey();
            opening.setMessage(com.arsenalgraft.client.guidance.GuidedObjectives.chapter(journey, true));
            boolean s2 = journey.available(com.arsenalgraft.progression.OpeningJourney.Offer.S2);
            int chapterAccent = ArsenalScreenStyle.chapterAccent(s2);
            g.fill(opening.getX() + 2, opening.getY() + 1,
                    opening.getX() + opening.getWidth() - 2, opening.getY() + 3, chapterAccent);
        }
        HudSkin.icon(g, HudSkin.ICON_GRAFT, leftPos + 12, titleY, 16);
        Component boldTitle = screenTitle.copy().withStyle(ChatFormatting.BOLD);
        if (opening.visible && font.width(boldTitle) > 145) {
            g.drawString(font, ClientTextUtil.trimToWidth(font, boldTitle.getString(), 145), leftPos + 32,
                    titleY + 4, ArsenalScreenStyle.TEXT, true);
        } else g.drawString(font, boldTitle, leftPos + 32, titleY + 4, ArsenalScreenStyle.TEXT, true);

        boolean sovereignField = minecraft != null && minecraft.player != null
                && !minecraft.player.isCreative()
                && com.arsenalgraft.body.WillSovereignty.of(minecraft.player).tier().fieldReconstruct();
        boolean nearTable = minecraft != null && minecraft.player != null
                && (minecraft.player.isCreative() || SurgicalTableProximityCache.isNearby(minecraft.player));
        Component modeBadge = Component.translatable(sovereignField
                ? "gui.arsenalgraft.terminal.mode_sovereign"
                : nearTable
                ? "gui.arsenalgraft.terminal.mode_clinical"
                : "gui.arsenalgraft.terminal.mode_remote");
        int badgeW = font.width(modeBadge) + 18;
        int badgeX = rightEdge() - 32 - badgeW;
        int badgeY = titleY + 2;
        int badgeLeftGuard = composerBtn != null
                ? composerBtn.getX() + composerBtn.getWidth() + 4
                : (opening.visible ? opening.getX() + opening.getWidth() + 3 : leftPos + 38 + font.width(boldTitle));
        if (badgeX > badgeLeftGuard) {
            int badgeAccent = sovereignField ? 0xFF5CE6F5 : (nearTable ? ArsenalScreenStyle.OK : ArsenalScreenStyle.COPPER);
            int badgeBg = sovereignField ? 0xFF0E232B : (nearTable ? 0xFF102420 : 0xFF221A12);
            int badgeBorder = sovereignField ? 0xFF3E9AB0 : (nearTable ? 0xFF2D6654 : 0xFF6B4B2A);
            g.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 12, badgeBg);
            ArsenalScreenStyle.border1px(g, badgeX, badgeY, badgeW, 12, badgeBorder);
            HudSkin.icon(g, sovereignField ? HudSkin.ICON_CHIP : HudSkin.ICON_TABLE, badgeX + 3, badgeY + 2, 8);
            g.drawString(font, modeBadge, badgeX + 14, badgeY + 2, badgeAccent, false);
        }

        boolean closeHovered = mouseX >= rightEdge() - 25 && mouseX < rightEdge() - 11
                && mouseY >= titleY + 1 && mouseY < titleY + 15;
        if (closeHovered) {
            g.fill(rightEdge() - 25, titleY + 1, rightEdge() - 11, titleY + 15, 0xFF3A1E1E);
            ArsenalScreenStyle.border1px(g, rightEdge() - 25, titleY + 1, 14, 14, ArsenalScreenStyle.DANGER);
        }
        g.drawString(font, "×", rightEdge() - 21, titleY + 4,
                closeHovered ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.DANGER, false);
        g.fill(leftPos + 12, topPos + 22, rightEdge() - 12, topPos + 23, ArsenalScreenStyle.LINE);

        // 标签栏
        renderTabs(g, mouseX, mouseY);

        // 底部分隔线
        ArsenalScreenStyle.drawSeparator(g, leftPos + RiftPanelLayout.TERMINAL_INSET,
                footerY - 6, RiftPanelLayout.contentW());

        // 当前面板
        if (activePanel != null) {
            activePanel.render(g, mouseX, mouseY, partialTick);
        }

        // 控件（按钮）
        super.render(g, mouseX, mouseY, partialTick);
        if (activePanel != null) {
            activePanel.renderOverlay(g, mouseX, mouseY);
        }
    }

    private void renderTabs(GuiGraphics g, int mouseX, int mouseY) {
        for (int i = 0; i < visibleTabs.size(); i++) {
            Tab tab = visibleTabs.get(i);
            int tx = tabBarX + i * tabW;
            boolean selected = tab == activeTab;
            boolean hovered = mouseX >= tx && mouseX < tx + tabW && mouseY >= tabBarY && mouseY < tabBarY + TAB_H;
            ArsenalScreenStyle.drawTab(g, tx, tabBarY, tabW, TAB_H, selected, hovered);
            int color = selected ? ArsenalScreenStyle.TEXT
                    : hovered ? ArsenalScreenStyle.TEXT_DIM
                              : ArsenalScreenStyle.TEXT_FAINT;
            Component label = Component.translatable(tab.key);
            int iconSize = 10;
            int total = iconSize + 4 + font.width(label);
            int start = tx + Math.max(4, (tabW - total) / 2);
            HudSkin.icon(g, tabIcon(tab), start, tabBarY + 4, iconSize, selected ? 1.0F : 0.72F);
            g.drawString(font, label, start + iconSize + 4, tabBarY + 5, color, selected);
        }
    }

    private static net.minecraft.resources.ResourceLocation tabIcon(Tab tab) {
        return switch (tab) {
            case OVERVIEW -> HudSkin.ICON_CHIP;
            case WORKSHOP -> HudSkin.ICON_GRAFT;
            case HOSTS -> HudSkin.ICON_GENE;
            case RIFT -> HudSkin.ICON_RIFT;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && GuidanceSidebar.mouseClicked(mouseX, mouseY)) {
            return true;
        }
        if (button == 0 && mouseX >= rightEdge() - 24 && mouseX < rightEdge() - 10
                && mouseY >= topPos + 5 && mouseY < topPos + 21) {
            onClose();
            return true;
        }
        // 标签点击
        if (button == 0 && mouseY >= tabBarY && mouseY < tabBarY + TAB_H) {
            for (int i = 0; i < visibleTabs.size(); i++) {
                int tx = tabBarX + i * tabW;
                if (mouseX >= tx && mouseX < tx + tabW) {
                    setActiveTab(visibleTabs.get(i));
                    return true;
                }
            }
        }
        // 面板优先处理列表行和人体图等交互。
        if (activePanel != null && activePanel.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activePanel != null && activePanel.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** 打开改造终端(默认落在概览)。 */
    public static void open() {
        open(Tab.OVERVIEW);
    }

    /** 打开改造终端并选中指定标签。 */
    public static void open(Tab tab) {
        Minecraft.getInstance().setScreen(new ArsenalTerminalScreen(tab));
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        // 先给面板:改造库的搜索框需要吃字符。面板不要才交回原版(快捷键等)。
        if (activePanel != null && activePanel.charTyped(ch, modifiers)) {
            return true;
        }
        return super.charTyped(ch, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activePanel != null && activePanel.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

}
