package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.guidance.GuidedObjectives;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 终端右外侧的引导侧栏。
 *
 * <p>引导原本走原版 Toast（{@code mc.getToasts().addToast}）。原版 toast 固定渲染在
 * 屏幕右上角、且盖在所有界面之上——终端开着时它就压在面板文字上，实机反馈的
 * "很多文字重叠"就是这么来的。</p>
 *
 * <p>解法不是把 toast 挪开，而是<b>换承载方式</b>：终端开着时，引导作为主窗口右外侧的
 * 独立侧栏与终端<b>同层</b>绘制，各占各的矩形，结构上不可能重叠。终端关着时才走 toast。</p>
 */
public final class GuidanceSidebar {

    /** 侧栏宽度。窄到不喧宾夺主，宽到能放下一行短句。 */
    public static final int WIDTH = 92;
    /** 侧栏与主窗口之间的缝隙。 */
    public static final int GAP = 6;

    private static final int LINE_H = 10;
    private static final int PADDING = 6;

    private GuidanceSidebar() {
    }

    /** 侧栏左边界；主窗口右缘之外。 */
    public static int x(int terminalRightEdge) {
        return terminalRightEdge + GAP;
    }

    /**
     * 画侧栏。没有引导内容时整块不画——空面板比没有面板更碍眼。
     *
     * @param rightEdge 主窗口右缘
     * @param top       与主窗口顶部对齐
     */
    public static void render(GuiGraphics g, int rightEdge, int top, int maxHeight) {
        List<Component> steps = GuidedObjectives.currentSteps();
        if (steps.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int px = x(rightEdge);
        int innerW = WIDTH - PADDING * 2;

        // 先量高度再画底板：底板高度必须跟内容走，否则要么截断要么留一大片空白。
        int lines = 0;
        for (Component step : steps) {
            lines += font.split(step, innerW).size();
        }
        int height = Math.min(maxHeight, PADDING * 2 + LINE_H + lines * LINE_H + 2);

        ArsenalScreenStyle.drawPanel(g, px, top, WIDTH, height);
        g.drawString(font, Component.translatable("gui.arsenalgraft.guidance"),
                px + PADDING, top + PADDING, ArsenalScreenStyle.ACCENT, false);

        int y = top + PADDING + LINE_H + 2;
        for (Component step : steps) {
            for (var line : font.split(step, innerW)) {
                if (y + LINE_H > top + height - PADDING) {
                    return;
                }
                g.drawString(font, line, px + PADDING, y, ArsenalScreenStyle.TEXT_DIM, false);
                y += LINE_H;
            }
        }
    }
}
