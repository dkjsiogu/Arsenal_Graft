package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.api.TemplateSummary;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** 改造三段卡:条件→结果→代价,让玩家不读信号名也看懂契约。 */
public final class SignalChainCard {
    private static final int ICON_SIZE = 22;

    private SignalChainCard() {
    }

    public static int render(GuiGraphics g, Font font, TemplateSummary summary,
                             int x, int y, int width) {
        ModificationBodyProfile profile = summary.bodyProfile();
        ModificationIcons.draw(g, summary.id(), x, y + 1, ICON_SIZE);
        String name = summary.name();
        g.drawString(font, trim(font, name, width - ICON_SIZE - 8), x + ICON_SIZE + 4, y + 3,
                ArsenalScreenStyle.TEXT, false);
        int cy = y + 18;

        List<BodySignal> listens = profile.listens();
        if (!listens.isEmpty()) {
            cy = renderLine(g, font, x + ICON_SIZE + 4, cy, width - ICON_SIZE - 8,
                    "gui.arsenalgraft.chain_condition", listens);
        }
        List<BodySignal> outputs = profile.outputs();
        if (!outputs.isEmpty()) {
            cy = renderLine(g, font, x + ICON_SIZE + 4, cy, width - ICON_SIZE - 8,
                    "gui.arsenalgraft.chain_result", outputs);
        }
        List<BodySignal> costs = new ArrayList<>();
        for (BodySignal s : outputs) {
            if (com.arsenalgraft.client.gui.SignalIcons.role(s) == SignalIcons.ChainRole.COST) {
                costs.add(s);
            }
        }
        if (!costs.isEmpty()) {
            cy = renderLine(g, font, x + ICON_SIZE + 4, cy, width - ICON_SIZE - 8,
                    "gui.arsenalgraft.chain_cost", costs);
        }
        return cy + 6;
    }

    private static int renderLine(GuiGraphics g, Font font, int x, int y, int maxW,
                                  String labelKey, List<BodySignal> signals) {
        String label = Component.translatable(labelKey).getString() + " ";
        g.drawString(font, label, x, y, ArsenalScreenStyle.TEXT_DIM, false);
        int cx = x + font.width(label);
        int rowEndX = x + maxW;
        for (BodySignal s : signals) {
            String name = Component.translatable(s.translationKey()).getString();
            String clipped = trim(font, name, 40);
            int itemW = font.width(SignalIcons.glyph(s)) + 2 + font.width(clipped) + 6;
            // 每个信号独立检查:超宽就换行,换行后从框左边开始,保证不溢出。
            if (cx + itemW > rowEndX) {
                cx = x + 4;
                y += 10;
            }
            int color = SignalIcons.signalColor(s);
            g.drawString(font, SignalIcons.glyph(s), cx, y, color, false);
            cx += font.width(SignalIcons.glyph(s)) + 2;
            g.drawString(font, clipped, cx, y, color, false);
            cx += font.width(clipped) + 6;
        }
        return y + 10;
    }

    private static String trim(Font font, String text, int maxW) {
        return com.arsenalgraft.client.gui.ClientTextUtil.trimToWidth(font, text, Math.max(8, maxW));
    }
}
