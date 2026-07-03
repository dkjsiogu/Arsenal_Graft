package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.panel.ArsenalPanel;
import com.arsenalgraft.client.gui.panel.CatalogPanel;
import com.arsenalgraft.client.gui.panel.DomainPanel;
import com.arsenalgraft.client.gui.panel.HostPanel;
import com.arsenalgraft.client.gui.panel.OverviewPanel;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import com.arsenalgraft.client.gui.panel.RiftPanelLayout;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;
import java.util.EnumMap;
import java.util.Map;

/**
 * ArsenalTerminalScreen - 改造终端主界面
 *
 * 单屏多标签：机械侧 / 魔法侧。顶部标签栏切换，内容委托给对应 {@link ArsenalPanel}。
 * 临床手术风（见 {@link ArsenalScreenStyle}）。
 */
public class ArsenalTerminalScreen extends ArsenalBaseScreen {

    public enum Tab {
        OVERVIEW("gui.arsenalgraft.tab_overview"),
        CATALOG("gui.arsenalgraft.tab_catalog"),
        HOSTS("gui.arsenalgraft.tab_hosts"),
        RIFT("gui.arsenalgraft.tab_rift"),
        MECHANICAL("gui.arsenalgraft.tab_mechanical"),
        MAGIC("gui.arsenalgraft.tab_magic");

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
    private Tab activeTab = Tab.MECHANICAL;
    private ArsenalPanel activePanel;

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
        this.leftPos = (this.width - RiftPanelLayout.TERMINAL_W) / 2;
        this.topPos = (this.height - RiftPanelLayout.TERMINAL_H) / 2;

        this.tabBarX = RiftPanelLayout.contentX(leftPos);
        this.tabBarY = topPos + RiftPanelLayout.TAB_BAR_Y_OFFSET;
        this.tabW = RiftPanelLayout.tabWidth();
        this.footerY = RiftPanelLayout.footerY(topPos);

        // 首次创建面板
        if (panels.isEmpty()) {
            panels.put(Tab.OVERVIEW, new OverviewPanel(this));
            panels.put(Tab.CATALOG, new CatalogPanel(this));
            panels.put(Tab.HOSTS, new HostPanel(this));
            panels.put(Tab.RIFT, new RiftPanel(this));
            panels.put(Tab.MECHANICAL, new DomainPanel(this, DomainPanel.Domain.MECHANICAL));
            panels.put(Tab.MAGIC, new DomainPanel(this, DomainPanel.Domain.MAGIC));
        }
        this.activePanel = panels.get(activeTab);
        rebuild();
    }

    /** 切换标签时清空并重建按钮 + 重新 init 当前面板。 */
    private void rebuild() {
        clearWidgets();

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

    @Override
    public void render(@Nonnull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 轻微暗化背景以聚焦（克制，不全黑）
        g.fill(0, 0, width, height, 0x50101418);

        boolean magic = activeTab == Tab.MAGIC;
        if (magic) {
            ArsenalScreenStyle.drawMagicPanel(g, leftPos, topPos,
                    RiftPanelLayout.TERMINAL_W, RiftPanelLayout.TERMINAL_H);
        } else {
            ArsenalScreenStyle.drawPanel(g, leftPos, topPos,
                    RiftPanelLayout.TERMINAL_W, RiftPanelLayout.TERMINAL_H);
        }
        Component screenTitle = Component.translatable(magic
                ? "gui.arsenalgraft.magic_terminal"
                : activeTab == Tab.OVERVIEW
                ? "gui.arsenalgraft.modification_manager"
                : activeTab == Tab.CATALOG
                ? "gui.arsenalgraft.catalog_terminal"
                : activeTab == Tab.HOSTS
                ? "gui.arsenalgraft.host_terminal"
                : activeTab == Tab.RIFT
                ? "gui.arsenalgraft.rift_terminal"
                : "gui.arsenalgraft.mechanical_terminal");
        g.drawString(font, screenTitle, leftPos + 12, topPos + 6,
                magic ? ArsenalScreenStyle.MAGIC_TEXT : ArsenalScreenStyle.TEXT, false);

        // 标签栏
        renderTabs(g, mouseX, mouseY);

        // 底部分隔线
        if (magic) {
            g.fill(leftPos + RiftPanelLayout.TERMINAL_INSET, footerY - 4,
                    leftPos + RiftPanelLayout.TERMINAL_W - RiftPanelLayout.TERMINAL_INSET,
                    footerY - 3, ArsenalScreenStyle.MAGIC_LINE);
        } else {
            ArsenalScreenStyle.drawSeparator(g, leftPos + RiftPanelLayout.TERMINAL_INSET,
                    footerY - 4, RiftPanelLayout.contentW());
        }

        // 当前面板
        if (activePanel != null) {
            activePanel.render(g, mouseX, mouseY, partialTick);
        }

        // 控件（按钮）
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderTabs(GuiGraphics g, int mouseX, int mouseY) {
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            int tx = tabBarX + i * tabW;
            boolean selected = tabs[i] == activeTab;
            boolean hovered = mouseX >= tx && mouseX < tx + tabW && mouseY >= tabBarY && mouseY < tabBarY + TAB_H;
            if (activeTab == Tab.MAGIC) {
                ArsenalScreenStyle.drawMagicTab(g, tx, tabBarY, tabW, TAB_H, selected, hovered);
            } else {
                ArsenalScreenStyle.drawTab(g, tx, tabBarY, tabW, TAB_H, selected, hovered);
            }
            int color = selected ? (activeTab == Tab.MAGIC ? ArsenalScreenStyle.MAGIC_TEXT : ArsenalScreenStyle.TEXT)
                    : hovered ? ArsenalScreenStyle.TEXT_DIM
                              : ArsenalScreenStyle.TEXT_FAINT;
            g.drawCenteredString(font, Component.translatable(tabs[i].key), tx + tabW / 2, tabBarY + 4, color);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 标签点击
        if (button == 0 && mouseY >= tabBarY && mouseY < tabBarY + TAB_H) {
            Tab[] tabs = Tab.values();
            for (int i = 0; i < tabs.length; i++) {
                int tx = tabBarX + i * tabW;
                if (mouseX >= tx && mouseX < tx + tabW) {
                    setActiveTab(tabs[i]);
                    return true;
                }
            }
        }
        // 面板优先处理（列表行 / 人体图 / 技能槽等）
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

    /** 打开改造终端。 */
    public static void open() {
        open(Tab.MECHANICAL);
    }

    /** 打开改造终端并选中指定标签。 */
    public static void open(Tab tab) {
        Minecraft.getInstance().setScreen(new ArsenalTerminalScreen(tab));
    }
}
