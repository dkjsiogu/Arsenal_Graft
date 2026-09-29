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

    /**
     * 侧栏宽度。窄到不喧宾夺主,宽到能放下一行短句。
     *
     * <p>从 92 放到 120:侧栏现在还挂着采集指引("铜:地下 Y0~112 的洞穴与石层"),
     * 92 宽在默认字体下每行只放得下 8 个汉字,指引会被折成锯齿状读不成句。
     * 120 仍只有终端(360)的三分之一,并且 GUI 缩放 2 下 1280×720 也还塞得下。</p>
     */
    public static final int WIDTH = 120;
    /** 侧栏与主窗口之间的缝隙。 */
    public static final int GAP = 6;

    private static final int LINE_H = 10;
    private static final int PADDING = 6;

    private GuidanceSidebar() {
    }

    /**
     * 侧栏左边界。优先放主窗口右外侧；右边塞不下就放左外侧；两边都塞不下返回
     * {@link #NO_ROOM}，此时整块不画。
     *
     * <p>必须做这个回退：GUI 缩放 3 下 1280×720 的有效界面宽度只有 427，而终端就占 360，
     * 两侧各只剩 33——放不下 {@link #WIDTH} 宽的侧栏。硬画的结果就是压在面板上，
     * 正是这个类本来要消掉的那个重叠。</p>
     */
    public static int x(int terminalLeft, int terminalRightEdge, int screenWidth) {
        int right = terminalRightEdge + GAP;
        if (right + WIDTH <= screenWidth) {
            return right;
        }
        int left = terminalLeft - GAP - WIDTH;
        if (left >= 0) {
            return left;
        }
        return NO_ROOM;
    }

    /** 两侧都放不下的哨兵值。 */
    public static final int NO_ROOM = Integer.MIN_VALUE;

    /**
     * 内容换行后的总行数。
     *
     * <p>渲染与实机验证共用同一份换行口径：侧栏一旦被 maxHeight 截掉尾巴，
     * 玩家看到的就是"下一步写了一半"，而这件事只有量过才知道。</p>
     */
    public static int lineCount(List<Component> steps, Font font) {
        int lines = 0;
        for (Component step : steps) {
            lines += font.split(step, WIDTH - PADDING * 2).size();
        }
        return lines;
    }

    /** 给定高度下画得下的最大行数。 */
    public static int maxLines(int maxHeight) {
        return Math.max(0, (maxHeight - PADDING * 2 - LINE_H - 2) / LINE_H);
    }

    /**
     * 画侧栏。没有引导内容时整块不画——空面板比没有面板更碍眼。
     *
     * @param terminalLeft 主窗口左缘
     * @param rightEdge    主窗口右缘
     * @param top          与主窗口顶部对齐
     * @param screenWidth  当前界面宽度(GUI 缩放后的逻辑宽度)
     */
    public static void render(GuiGraphics g, int terminalLeft, int rightEdge, int top,
                              int maxHeight, int screenWidth) {
        List<Component> steps = GuidedObjectives.currentSteps();
        if (steps.isEmpty()) {
            return;
        }
        int px = x(terminalLeft, rightEdge, screenWidth);
        if (px == NO_ROOM) {
            // 宁可不显示,也不要重叠——重叠正是这个类要解决的问题。
            return;
        }
        Font font = Minecraft.getInstance().font;
        int innerW = WIDTH - PADDING * 2;

        // 先量高度再画底板：底板高度必须跟内容走，否则要么截断要么留一大片空白。
        int lines = lineCount(steps, font);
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
