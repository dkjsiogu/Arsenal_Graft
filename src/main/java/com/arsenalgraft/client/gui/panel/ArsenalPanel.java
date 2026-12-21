package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * ArsenalPanel - 改造终端标签页面板基类
 *
 * 每个标签对应一个面板，由 {@link ArsenalTerminalScreen} 委托渲染与输入。
 * 面板可在 {@link #init()} 里通过 {@code screen.addWidget(...)} 注册按钮，
 * 这些按钮会在切换标签时被统一清空并重建。
 */
public abstract class ArsenalPanel {

    protected final ArsenalTerminalScreen screen;
    protected final Font font;

    /** 内容区域（标签栏以下、底部按钮行以上）。 */
    protected int x, y, w, h;

    protected ArsenalPanel(ArsenalTerminalScreen screen) {
        this.screen = screen;
        this.font = Minecraft.getInstance().font;
    }

    public int panelX() { return x; }
    public int panelY() { return y; }

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    /** 标签激活时调用，用于注册按钮等。 */
    public abstract void init();

    public abstract void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    /** 键盘字符输入。面板里有文本框(如改造库的搜索)时覆盖它。 */
    public boolean charTyped(char ch, int modifiers) {
        return false;
    }

    /** 按键。默认不处理;返回 true 表示已消费,屏幕不再继续分发(例如退格删字)。 */
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return false;
    }

    public void renderOverlay(GuiGraphics g, int mouseX, int mouseY) {}
}
