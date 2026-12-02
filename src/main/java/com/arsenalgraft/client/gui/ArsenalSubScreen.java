package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 终端子界面的共用外框:与主窗同尺寸的面板、标题条和底部动作行,小窗口时整体收缩。 */
public abstract class ArsenalSubScreen extends ArsenalBaseScreen {
    protected static final int INSET = 12;
    protected static final int GAP = 8;
    private static final int CONTENT_Y = 28;
    private static final int FOOTER_H = 32;
    private static final int HOLD_COLOR = 0xFF4A1E1E;
    private static final int HOLD_FILL = 0xFFAD4242;

    protected final Screen parent;
    protected int left, top, panelW, panelH;

    protected ArsenalSubScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    /** 子类在 init 开头调用,之后的坐标都从这里取。 */
    protected void layoutPanel() {
        panelW = Math.min(464, width - 16);
        panelH = Math.min(276, height - 16);
        left = (width - panelW) / 2;
        top = (height - panelH) / 2;
    }

    protected int contentX() { return left + INSET; }

    protected int contentY() { return top + CONTENT_Y; }

    protected int contentW() { return panelW - INSET * 2; }

    protected int contentH() { return panelH - CONTENT_Y - FOOTER_H; }

    protected int footerY() { return top + panelH - 26; }

    protected void drawFrame(GuiGraphics g) {
        g.fill(0, 0, width, height, 0xB0090D11);
        ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        ArsenalScreenStyle.drawTitleBar(g, font, left, top, panelW, title);
        ArsenalScreenStyle.hLine(g, left + INSET, footerY() - 4, contentW(), ArsenalScreenStyle.LINE);
    }

    /** 危险动作的按住条:不可用时压暗,按住时红色从左向右填满。 */
    protected void drawHoldBar(GuiGraphics g, int x, int y, int w, int h, boolean available, float progress, Component label) {
        g.fill(x, y, x + w, y + h, available ? HOLD_COLOR : ArsenalScreenStyle.ROW_BG);
        if (progress > 0) g.fill(x, y, x + (int) (w * Math.min(1.0F, progress)), y + h, HOLD_FILL);
        ArsenalScreenStyle.border1px(g, x, y, w, h, available ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.LINE);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2,
                available ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_FAINT);
    }

    /** 按当前宽度折行绘制,超出下边界的行不画;返回下一行的纵坐标。 */
    protected int wrapped(GuiGraphics g, Component text, int x, int y, int w, int bottom, int color) {
        for (var row : font.split(text, w)) {
            if (y + 9 <= bottom) g.drawString(font, row, x, y, color, false);
            y += 11;
        }
        return y;
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
