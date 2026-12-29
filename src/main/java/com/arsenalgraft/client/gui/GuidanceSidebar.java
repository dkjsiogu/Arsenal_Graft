package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.guidance.GuidedObjectives;
import com.arsenalgraft.client.guidance.GuidedObjectives.SidebarCard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 终端右外侧的引导侧栏：当前步是一张带序号的卡片，采集指引是可折叠的一节，后面两步只留标题。
 *
 * <p>引导原本走原版 Toast，终端开着时会压在面板文字上；侧栏与终端同层绘制、各占各的矩形，
 * 结构上不会重叠。终端关着时才走 toast。</p>
 *
 * <p>正文与采集指引都能点标题折叠；一屏放不下时只保留玩家最后点开的那一节，另一节收成一行标题，
 * 所以内容永远不会被截掉半句。</p>
 */
public final class GuidanceSidebar {

    public static final int WIDTH = 126;
    public static final int GAP = 6;
    public static final int NO_ROOM = Integer.MIN_VALUE;

    private static final int LINE_H = 10;
    private static final int PADDING = 5;
    private static final int SECTION_GAP = 4;
    private static final int CARD_PAD = 4;
    private static final int HINT_INDENT = 14;

    public enum Section { BODY, HINTS }

    private static boolean bodyOpen = true;
    private static boolean hintsOpen = true;
    private static Section preferred = Section.HINTS;
    private static int hitX = NO_ROOM, bodyHitY = -1, hintsHitY = -1;
    private static Layout shown = new Layout(true, true, 0, true);

    private GuidanceSidebar() {
    }

    /**
     * 终端左边缘:默认居中;居中时侧栏两边都塞不下、但屏幕总宽够终端+侧栏时,
     * 把终端往左挪到刚好给侧栏留出位置(右边留一点呼吸),而不是整块不画。
     */
    public static int terminalLeft(int screenWidth, int terminalWidth) {
        int centered = (screenWidth - terminalWidth) / 2;
        if (x(centered, centered + terminalWidth, screenWidth) != NO_ROOM) {
            return centered;
        }
        int spare = screenWidth - terminalWidth - GAP - WIDTH;
        if (spare < 0) {
            return centered;
        }
        return spare - Math.min(GAP, spare / 2);
    }

    /** 优先放主窗口右外侧；右边塞不下就放左外侧；两边都塞不下就整块不画，宁缺不叠。 */
    public static int x(int terminalLeft, int terminalRightEdge, int screenWidth) {
        int right = terminalRightEdge + GAP;
        if (right + WIDTH <= screenWidth) {
            return right;
        }
        int left = terminalLeft - GAP - WIDTH;
        return left >= 0 ? left : NO_ROOM;
    }

    /** 一次排版的结果：哪几节展开、总高度、是否放得下。 */
    public record Layout(boolean body, boolean hints, int height, boolean fits) {
    }

    /** 渲染与实机验证共用同一份排版：先按玩家的开合来，放不下再收起没被偏好的那一节。 */
    public static Layout layout(SidebarCard card, Font font, int maxHeight) {
        boolean body = bodyOpen && !card.body().getString().isEmpty();
        boolean hints = hintsOpen && !card.hints().isEmpty();
        int height = height(card, font, body, hints);
        if (height > maxHeight && body && hints) {
            if (preferred == Section.HINTS) body = false; else hints = false;
            height = height(card, font, body, hints);
        }
        if (height > maxHeight && (body || hints)) {
            body = hints = false;
            height = height(card, font, false, false);
        }
        return new Layout(body, hints, height, height <= maxHeight);
    }

    public static Layout layout(Font font, int maxHeight) {
        return layout(GuidedObjectives.sidebarCard(), font, maxHeight);
    }

    /** 按玩家眼前看到的状态切换：收着的点开并记为偏好（放不下时另一节让位），开着的收起。 */
    public static void toggle(Section section, Layout current) {
        boolean visible = section == Section.BODY ? current.body() : current.hints();
        if (section == Section.BODY) bodyOpen = !visible; else hintsOpen = !visible;
        if (!visible) preferred = section;
    }

    /** 点中正文或采集指引的标题行就折叠／展开，返回是否消费了这次点击。 */
    public static boolean mouseClicked(double mouseX, double mouseY) {
        if (hitX == NO_ROOM || mouseX < hitX || mouseX >= hitX + WIDTH) return false;
        if (bodyHitY >= 0 && mouseY >= bodyHitY && mouseY < bodyHitY + LINE_H) {
            toggle(Section.BODY, shown);
            return true;
        }
        if (hintsHitY >= 0 && mouseY >= hintsHitY && mouseY < hintsHitY + LINE_H) {
            toggle(Section.HINTS, shown);
            return true;
        }
        return false;
    }

    public static void render(GuiGraphics g, int terminalLeft, int rightEdge, int top,
                              int maxHeight, int screenWidth) {
        hitX = NO_ROOM;
        bodyHitY = hintsHitY = -1;
        int px = x(terminalLeft, rightEdge, screenWidth);
        if (px == NO_ROOM) return;
        Font font = Minecraft.getInstance().font;
        SidebarCard card = GuidedObjectives.sidebarCard();
        Layout layout = layout(card, font, maxHeight);
        shown = layout;
        hitX = px;
        int inner = WIDTH - PADDING * 2;
        int x = px + PADDING;

        boolean s2 = com.arsenalgraft.client.guidance.GuidedObjectives.journey()
                .available(com.arsenalgraft.progression.OpeningJourney.Offer.S2);
        int tier = ArsenalScreenStyle.chapterAccent(s2);
        Component outpost = GuidedObjectives.fieldOutpostBearing();
        boolean showOutpost = !outpost.getString().isEmpty() && layout.height() + LINE_H + 5 <= maxHeight;
        int panelH = Math.min(maxHeight, layout.height() + (showOutpost ? LINE_H + 5 : 0));
        ArsenalScreenStyle.drawPanel(g, px, top, WIDTH, panelH, tier);
        g.fill(px + 2, top + 2, px + WIDTH - 2, top + 4, tier);
        int y = top + PADDING + 1;
        Component heading = Component.translatable("gui.arsenalgraft.guidance");
        g.drawString(font, heading, x, y, tier, true);
        int badgeX = x + font.width(heading) + 4;
        String code = s2 ? "S2" : "S1";
        int badgeW = Math.max(24, font.width(code) + 14);
        int progressW = card.finished() ? 0
                : font.width(Component.translatable("gui.arsenalgraft.guidance.progress", card.step(), card.total()));
        if (badgeX + badgeW + 3 < px + WIDTH - PADDING - progressW) {
            ArsenalScreenStyle.drawChapterBadge(g, font, badgeX, top + 4, code, tier,
                    s2 ? ArsenalScreenStyle.TIER_RESONANT_BG : ArsenalScreenStyle.TIER_BASIC_BG);
        }
        if (!card.finished()) {
            Component progress = Component.translatable("gui.arsenalgraft.guidance.progress", card.step(), card.total());
            g.drawString(font, progress, px + WIDTH - PADDING - font.width(progress), y, ArsenalScreenStyle.ACCENT_DIM, false);
        }
        y += LINE_H + SECTION_GAP;

        int cardH = cardHeight(card, font, layout.body());
        ArsenalScreenStyle.drawCard(g, px + PADDING - 2, y, inner + 4, cardH, true);
        int cy = y + CARD_PAD;
        boolean hasBody = !card.body().getString().isEmpty();
        List<FormattedCharSequence> title = font.split(card.title(), inner - 10);
        if (hasBody) {
            bodyHitY = cy;
            String mark = layout.body() ? "-" : "+";
            g.drawString(font, mark, px + WIDTH - PADDING - font.width(mark) - 1, cy, ArsenalScreenStyle.TEXT_DIM, false);
        }
        for (FormattedCharSequence line : title) {
            g.drawString(font, line, x + 2, cy, ArsenalScreenStyle.TEXT, false);
            cy += LINE_H;
        }
        if (layout.body()) {
            cy += 2;
            for (FormattedCharSequence line : font.split(card.body(), inner - 4)) {
                g.drawString(font, line, x + 2, cy, ArsenalScreenStyle.TEXT_DIM, false);
                cy += LINE_H;
            }
        }
        y += cardH;

        if (!card.hints().isEmpty()) {
            y += SECTION_GAP;
            hintsHitY = y;
            String mark = layout.hints() ? "-" : "+";
            g.drawString(font, Component.translatable("gui.arsenalgraft.gathering_hints"), x, y, ArsenalScreenStyle.ACCENT_DIM, false);
            g.drawString(font, mark, px + WIDTH - PADDING - font.width(mark) - 1, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += LINE_H;
            if (layout.hints()) {
                for (Component hint : card.hints()) y = drawHint(g, font, hint, x, y, inner);
            }
        }

        if (!card.upcoming().isEmpty()) {
            y += SECTION_GAP - 2;
            ArsenalScreenStyle.hLine(g, x, y, inner, ArsenalScreenStyle.LINE);
            y += 3;
            int step = card.step() + 1;
            for (Component next : card.upcoming()) {
                String label = step++ + "  ";
                g.drawString(font, label, x, y, ArsenalScreenStyle.TEXT_FAINT, false);
                String text = font.plainSubstrByWidth(next.getString(), inner - font.width(label));
                g.drawString(font, text, x + font.width(label), y, ArsenalScreenStyle.TEXT_DIM, false);
                y += LINE_H;
            }
        }
        if (showOutpost) {
            y += 2;
            ArsenalScreenStyle.hLine(g, x, y, inner, ArsenalScreenStyle.TIER_BASIC_DIM);
            y += 3;
            g.fill(x, y + 2, x + 3, y + 6, ArsenalScreenStyle.TIER_BASIC);
            String label = font.plainSubstrByWidth(outpost.getString(), inner - 6);
            g.drawString(font, label, x + 5, y, ArsenalScreenStyle.TIER_BASIC, false);
        }
    }

    private static int drawHint(GuiGraphics g, Font font, Component hint, int x, int y, int inner) {
        String[] parts = splitHint(hint.getString());
        boolean ownLine = font.width(parts[0]) > HINT_INDENT - 3;
        g.fill(x, y + 3, x + 3, y + 6, ArsenalScreenStyle.chapterAccent(
                com.arsenalgraft.client.guidance.GuidedObjectives.journey()
                        .available(com.arsenalgraft.progression.OpeningJourney.Offer.S2)));
        g.drawString(font, parts[0], x + 5, y, ArsenalScreenStyle.TEXT_DIM, false);
        if (ownLine) y += LINE_H;
        for (FormattedCharSequence line : font.split(Component.literal(parts[1]), inner - HINT_INDENT)) {
            g.drawString(font, line, x + HINT_INDENT, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += LINE_H;
        }
        return y;
    }

    /** 「铜:地下 Y0~112 …」拆成材料名与出处；没有冒号就整句当出处。 */
    static String[] splitHint(String hint) {
        int colon = hint.indexOf(':');
        int wide = hint.indexOf('：');
        int at = colon < 0 ? wide : wide < 0 ? colon : Math.min(colon, wide);
        return at < 0 ? new String[]{"", hint} : new String[]{hint.substring(0, at).trim(), hint.substring(at + 1).trim()};
    }

    private static int cardHeight(SidebarCard card, Font font, boolean body) {
        int inner = WIDTH - PADDING * 2;
        int h = CARD_PAD * 2 + font.split(card.title(), inner - 10).size() * LINE_H;
        if (body) h += 2 + font.split(card.body(), inner - 4).size() * LINE_H;
        return h;
    }

    private static int height(SidebarCard card, Font font, boolean body, boolean hints) {
        int inner = WIDTH - PADDING * 2;
        int h = PADDING + LINE_H + SECTION_GAP + cardHeight(card, font, body);
        if (!card.hints().isEmpty()) {
            h += SECTION_GAP + LINE_H;
            if (hints) {
                for (Component hint : card.hints()) {
                    String[] parts = splitHint(hint.getString());
                    if (font.width(parts[0]) > HINT_INDENT - 3) h += LINE_H;
                    h += font.split(Component.literal(parts[1]), inner - HINT_INDENT).size() * LINE_H;
                }
            }
        }
        if (!card.upcoming().isEmpty()) h += SECTION_GAP + 1 + card.upcoming().size() * LINE_H;
        return h + PADDING;
    }
}
