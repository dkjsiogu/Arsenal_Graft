package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.api.TemplateSummary;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 改造详情分区卡片:条件→结果→代价 信号链。
 *
 * <p>不再重复画名称行(详情头部已画),专注把契约翻译成玩家可读的信号链,
 * 每个分区(条件/结果/代价)用强调色小标题分隔,行距加大,避免挤成一片。
 */
public final class SignalChainCard {
    private static final int LINE_H = 12;
    private static final int LABEL_GAP = 3;

    private SignalChainCard() {
    }

    /** 渲染「条件→结果→代价」信号链,返回下一个内容 Y。分区只在有数据时画。 */
    public static int render(GuiGraphics g, Font font, TemplateSummary summary,
                             int x, int y, int width) {
        ModificationBodyProfile profile = summary.bodyProfile();
        int cy = y;

        List<BodySignal> listens = profile.listens();
        if (!listens.isEmpty()) {
            cy = renderSection(g, font, x, cy, width,
                    "gui.arsenalgraft.chain_condition", listens);
        }
        List<BodySignal> outputs = profile.outputs();
        if (!outputs.isEmpty()) {
            cy = renderSection(g, font, x, cy, width,
                    "gui.arsenalgraft.chain_result", outputs);
        }
        List<BodySignal> costs = new ArrayList<>();
        for (BodySignal s : outputs) {
            if (com.arsenalgraft.client.gui.SignalIcons.role(s) == SignalIcons.ChainRole.COST) {
                costs.add(s);
            }
        }
        if (!costs.isEmpty()) {
            cy = renderSection(g, font, x, cy, width,
                    "gui.arsenalgraft.chain_cost", costs);
        }
        return cy;
    }

    /** 一个分区:强调色小标题 + 信号图标行(可换行),自动留分区间距。 */
    private static int renderSection(GuiGraphics g, Font font, int x, int y, int maxW,
                                     String labelKey, List<BodySignal> signals) {
        if (y > 0) {
            y += 4; // 分区间距
        }
        String label = Component.translatable(labelKey).getString();
        g.drawString(font, label, x, y, ArsenalScreenStyle.ACCENT, false);
        int cy = y + LABEL_GAP + 10;

        int cx = x;
        int rowEndX = x + maxW;
        for (BodySignal s : signals) {
            String name = Component.translatable(s.translationKey()).getString();
            String clipped = trim(font, name, 40);
            int itemW = font.width(SignalIcons.glyph(s)) + 2 + font.width(clipped) + 8;
            // 每个信号独立检查:超宽就换行,换行后从行首开始,保证不溢出。
            if (cx + itemW > rowEndX) {
                cx = x;
                cy += LINE_H;
            }
            int color = SignalIcons.signalColor(s);
            g.drawString(font, SignalIcons.glyph(s), cx, cy, color, false);
            cx += font.width(SignalIcons.glyph(s)) + 2;
            g.drawString(font, clipped, cx, cy, color, false);
            cx += font.width(clipped) + 8;
        }
        return cy + LINE_H;
    }

    private static String trim(Font font, String text, int maxW) {
        return com.arsenalgraft.client.gui.ClientTextUtil.trimToWidth(font, text, Math.max(8, maxW));
    }
}
