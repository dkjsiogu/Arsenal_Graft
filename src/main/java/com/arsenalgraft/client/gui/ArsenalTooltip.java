package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 项目风格 tooltip：不透明深石板底 + 1px 淡青描边 + 骨白/灰文字。
 *
 * <p>取代原版 {@code renderTooltip}（半透明紫/黑混色），让提示与终端面板保持同一套
 * “临床手术风”：深色不透明、细线、克制，不跟世界/面板混色。</p>
 */
public final class ArsenalTooltip {

    private static final int PAD = 5;
    private static final int LINE_H = 10;

    private ArsenalTooltip() {
    }

    /** 在鼠标附近画项目风格 tooltip（只在鼠标位于屏幕内时显示）。 */
    public static void render(GuiGraphics g, Font font, List<Component> lines,
                              int mouseX, int mouseY) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        int w = 0;
        for (Component line : lines) {
            w = Math.max(w, font.width(line));
        }
        w += PAD * 2;
        int h = lines.size() * LINE_H + PAD * 2;

        int x = mouseX + 10;
        int y = mouseY + 8;
        x = Math.min(Math.max(2, x), g.guiWidth() - w - 2);
        y = Math.min(Math.max(2, y), g.guiHeight() - h - 2);

        g.fill(x, y, x + w, y + h, 0xF20E1418);
        ArsenalScreenStyle.border1px(g, x, y, w, h, ArsenalScreenStyle.ACCENT_DIM);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, ArsenalScreenStyle.ACCENT_DIM);

        int ty = y + PAD;
        for (Component line : lines) {
            int color = colorFor(line);
            g.drawString(font, line, x + PAD, ty, color, false);
            ty += LINE_H;
        }
    }

    private static int colorFor(Component line) {
        var style = line.getStyle();
        if (style.getColor() == null) {
            return ArsenalScreenStyle.TEXT;
        }
        int rgb = style.getColor().getValue();
        // 原版 dark_aqua/aqua 系列 → 淡青;gray/dark_gray → 灰;其它保持骨白。
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        if (r < 0x80 && g > 0x80 && b > 0x80) {
            return ArsenalScreenStyle.ACCENT;
        }
        if (Math.abs(r - g) < 12 && Math.abs(g - b) < 12 && r < 0xB0) {
            return ArsenalScreenStyle.TEXT_DIM;
        }
        return ArsenalScreenStyle.TEXT;
    }
}
