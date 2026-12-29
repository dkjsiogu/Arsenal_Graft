package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.hud.HudSkin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import com.arsenalgraft.api.GraftTier;

/**
 * ArsenalScreenStyle - 改造终端统一样式（临床手术风）
 *
 * 设计取向：克制、平庸、无赛博霓虹。
 * - 深石板底 + 骨白文字 + 单一淡青强调色
 * - 全部 1px 细线，扁平填充，无底纹、无四角光点、无发光尾巴
 * - 纯代码绘制，零美术依赖
 *
 * 仅提供通用绘制原语；人体轮廓等界面专属绘制放在对应面板里。
 */
public final class ArsenalScreenStyle {

    private ArsenalScreenStyle() {}

    // ── 背景 / 面 ────────────────────────────────────────────────────────────
    /**
     * 主面板底色（深石板，近黑带冷调）。
     *
     * <p>必须<b>完全不透明</b>。原先是 0xF0(94%)，剩下那 6% 足够让身后的聊天栏和准星
     * 透出来——实机截图里"安装改造失败…"五行红字就这么印在工坊面板上，
     * 正是玩家反馈的"很多文字的重叠"。面板是要挡住身后东西的，不是要跟它们混色的。</p>
     */
    public static final int BG_PANEL    = 0xFF0D1318;
    public static final int BG_CONTENT  = 0xFF0A1015;
    public static final int SURFACE     = 0xFF17222A;
    public static final int ROW_BG      = 0xFF0F171D;

    public static final int ACCENT      = 0xFF6CD0DE;
    public static final int ACCENT_DIM  = 0xFF3F7782;
    public static final int COPPER      = 0xFFD4924E;
    public static final int COPPER_DIM  = 0xFF7D542E;

    public static final int TIER_BASIC = 0xFFD98A42;
    public static final int TIER_BASIC_DIM = 0xFF7D542E;
    public static final int TIER_BASIC_BG = 0xFF1F1915;
    public static final int TIER_RESONANT = 0xFF5CE6F5;
    public static final int TIER_RESONANT_DIM = 0xFF2D798A;
    public static final int TIER_RESONANT_BG = 0xFF122129;
    public static final int TIER_AXIOM = 0xFFC29BFF;
    public static final int TIER_AXIOM_GOLD = 0xFFE6C25A;
    public static final int TIER_AXIOM_DIM = 0xFF5E478C;
    public static final int TIER_AXIOM_BG = 0xFF1C1628;

    public static final int TEXT        = 0xFFEDE8DF;
    public static final int TEXT_DIM    = 0xFFA2B0B5;
    public static final int TEXT_FAINT  = 0xFF63727A;

    public static final int OK          = 0xFF7ECF95;
    public static final int INACTIVE    = 0xFF68747A;
    public static final int DANGER      = 0xFFD97C73;

    public static final int LINE        = 0xFF24343D;
    public static final int LINE_SOFT   = 0xFF374C57;

    // ── 魔法侧色板 ──────────────────────────────────────────────────────────
    public static final int MAGIC_BG        = 0xF00B0814;
    public static final int MAGIC_CONTENT   = 0xE0110D1D;
    public static final int MAGIC_SURFACE   = 0xE01B1430;
    public static final int MAGIC_ACCENT    = 0xFFB8A2FF;
    public static final int MAGIC_RUNE      = 0xFF6ED7D0;
    public static final int MAGIC_GOLD      = 0xFFE1C46A;
    public static final int MAGIC_LINE      = 0xFF51406A;
    public static final int MAGIC_LINE_SOFT = 0xFF6F5A8A;
    public static final int MAGIC_TEXT      = 0xFFF0E8FF;
    public static final int MAGIC_DIM       = 0xFFB3A6CC;

    // ── 布局常量 ────────────────────────────────────────────────────────────
    public static final int PADDING     = 8;
    public static final int ROW_H       = 14;
    public static final int TAB_H       = 18;
    public static final int BUTTON_H    = 16;

    // ── 基础线条 ────────────────────────────────────────────────────────────

    /** 绘制 1px 边框（不填充内部）。 */
    public static void border1px(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x,         y,         x + w,     y + 1,     color); // 上
        g.fill(x,         y + h - 1, x + w,     y + h,     color); // 下
        g.fill(x,         y,         x + 1,     y + h,     color); // 左
        g.fill(x + w - 1, y,         x + w,     y + h,     color); // 右
    }

    public static void hLine(GuiGraphics g, int x, int y, int w, int color) {
        g.fill(x, y, x + w, y + 1, color);
    }

    public static void vLine(GuiGraphics g, int x, int y, int h, int color) {
        g.fill(x, y, x + 1, y + h, color);
    }

    public static void drawSeparator(GuiGraphics g, int x, int y, int w) {
        hLine(g, x, y, w, LINE);
    }

    // ── 面板 ────────────────────────────────────────────────────────────────

    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h) {
        drawPanel(g, x, y, w, h, COPPER);
    }

    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h, int accentColor) {
        if (w >= 120 && h >= 80) {
            g.fill(x + 4, y + 5, x + w + 4, y + h + 5, 0x66000000);
        }
        HudSkin.panel(g, x, y, w, h);
        if (w >= 120 && h >= 80) {
            g.fill(x + 8, y + 3, x + w - 8, y + 4, accentColor);
        }
    }

    public static int tierAccent(GraftTier tier) {
        return switch (tier) {
            case BASIC -> TIER_BASIC;
            case RESONANT -> TIER_RESONANT;
            case AXIOM -> TIER_AXIOM;
        };
    }

    public static int tierDim(GraftTier tier) {
        return switch (tier) {
            case BASIC -> TIER_BASIC_DIM;
            case RESONANT -> TIER_RESONANT_DIM;
            case AXIOM -> TIER_AXIOM_DIM;
        };
    }

    public static int tierBg(GraftTier tier) {
        return switch (tier) {
            case BASIC -> TIER_BASIC_BG;
            case RESONANT -> TIER_RESONANT_BG;
            case AXIOM -> TIER_AXIOM_BG;
        };
    }

    public static int chapterAccent(boolean s2) { return s2 ? TIER_RESONANT : TIER_BASIC; }

    public static void drawChapterBadge(GuiGraphics g, Font font, int x, int y,
                                        String code, int accent, int bg) {
        int w = Math.max(28, font.width(code) + 16);
        g.fill(x, y, x + w, y + 13, bg);
        border1px(g, x, y, w, 13, accent);
        int cx = x + 6, cy = y + 6;
        g.fill(cx - 2, cy, cx + 3, cy + 1, accent);
        g.fill(cx - 1, cy - 2, cx + 2, cy + 3, accent);
        g.fill(cx, cy - 3, cx + 1, cy + 4, accent);
        g.drawString(font, code, x + 12, y + 3, accent, true);
    }

    /** 魔法侧主面板：暗紫底、金青双线和克制符文边角。 */
    public static void drawMagicPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, MAGIC_BG);
        border1px(g, x, y, w, h, MAGIC_LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, MAGIC_ACCENT);
        g.fill(x + 1, y + 3, x + w - 1, y + 4, 0x884BDBD2);
        drawCornerGlyphs(g, x, y, w, h, MAGIC_GOLD);
    }

    /** 内容子区域：内凹框贴图；缺贴图时回落到深底 + 细边框。 */
    public static void drawInset(GuiGraphics g, int x, int y, int w, int h) {
        HudSkin.inset(g, x, y, w, h);
    }

    public static void drawMagicInset(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, MAGIC_CONTENT);
        border1px(g, x, y, w, h, MAGIC_LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x663D2E59);
    }

    public static void drawCard(GuiGraphics g, int x, int y, int w, int h, boolean selected) {
        g.fill(x, y, x + w, y + h, selected ? 0xFF15252E : SURFACE);
        border1px(g, x, y, w, h, selected ? ACCENT_DIM : LINE);
        if (selected) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x446CD0DE);
            g.fill(x, y, x + 2, y + h, ACCENT);
        }
    }

    public static void drawPill(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hovered, int accent) {
        int bg = active ? 0xFF16323B : hovered ? 0xFF18252D : 0xFF0E161C;
        int border = active ? accent : hovered ? LINE_SOFT : LINE;
        g.fill(x, y, x + w, y + h, bg);
        border1px(g, x, y, w, h, border);
        if (active) {
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, accent);
        }
    }

    /** 空态提示：居中淡青符号 + 骨白标题 + 灰色说明，比单行灰字更有引导力。 */
    public static void drawEmptyState(GuiGraphics g, net.minecraft.client.gui.Font font,
                                      int x, int y, int w, int h,
                                      String title, String hint) {
        int lineBudget = Math.max(0, (h - 22) / 10);
        var titleLines = font.split(net.minecraft.network.chat.Component.literal(title), Math.max(1, w - 12));
        var hintLines = font.split(net.minecraft.network.chat.Component.literal(hint == null ? "" : hint), Math.max(1, w - 12));
        int titles = Math.min(titleLines.size(), lineBudget);
        int hints = Math.min(hintLines.size(), lineBudget - titles);
        int cy = y + Math.max(4, (h - 14 - (titles + hints) * 10) / 2);
        g.drawCenteredString(font, net.minecraft.network.chat.Component.literal("◇"), x + w / 2, cy, ACCENT);
        cy += 14;
        for (int i = 0; i < titles; i++, cy += 10) {
            var line = titleLines.get(i);
            g.drawString(font, line, x + (w - font.width(line)) / 2, cy, TEXT, false);
        }
        for (int i = 0; i < hints; i++, cy += 10) {
            var line = hintLines.get(i);
            g.drawString(font, line, x + (w - font.width(line)) / 2, cy, TEXT_FAINT, false);
        }
    }

    /** 固定可见区旁的滚动位置指示，不参与内容坐标变换。 */
    public static void drawScrollbar(GuiGraphics g, int x, int y, int height, int scroll, int contentHeight) {
        if (height <= 0 || contentHeight <= height) return;
        g.fill(x, y, x + 2, y + height, LINE);
        int thumbH = Math.max(10, height * height / contentHeight);
        int thumbY = y + (height - thumbH) * scroll / Math.max(1, contentHeight - height);
        g.fill(x, thumbY, x + 2, thumbY + thumbH, ACCENT_DIM);
    }

    // ── 标题与分区 ──────────────────────────────────────────────────────────

    /** 子界面标题条,与终端主窗同一排版:图标、粗体标题、通栏细线。 */
    public static void drawTitleBar(GuiGraphics g, net.minecraft.client.gui.Font font,
                                    int left, int top, int w, net.minecraft.network.chat.Component title) {
        HudSkin.icon(g, HudSkin.ICON_GRAFT, left + 12, top + 5, 16);
        g.drawString(font, title.copy().withStyle(net.minecraft.ChatFormatting.BOLD), left + 32, top + 9, TEXT, true);
        hLine(g, left + 12, top + 22, w - 24, LINE);
    }

    /** 分区小标题,右侧补一条细线把区块撑满整行。 */
    public static void drawSection(GuiGraphics g, net.minecraft.client.gui.Font font,
                                   int x, int y, int w, net.minecraft.network.chat.Component title) {
        g.drawString(font, title, x, y, ACCENT, false);
        int from = x + font.width(title) + 6;
        if (from < x + w) hLine(g, from, y + 4, x + w - from, LINE);
    }

    // ── 列表行 ──────────────────────────────────────────────────────────────

    /** 列表行：状态竖条 + 选中/悬停底色。 */
    public static void drawListRow(GuiGraphics g, int x, int y, int w, int h,
                                   boolean selected, boolean hovered, int statusColor) {
        int bg = selected ? 0x66143038
                : hovered ? 0x40142028
                          : ROW_BG;
        g.fill(x, y, x + w, y + h, bg);
        // 左侧 2px 状态竖条
        g.fill(x, y, x + 2, y + h, statusColor);
        if (selected) {
            border1px(g, x, y, w, h, ACCENT_DIM);
        }
    }

    public static void drawMagicListRow(GuiGraphics g, int x, int y, int w, int h,
                                        boolean selected, boolean hovered, int statusColor) {
        int bg = selected ? 0x80302258
                : hovered ? 0x50251B42
                          : 0x38150F25;
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + 2, y + h, statusColor);
        if (selected) {
            border1px(g, x, y, w, h, MAGIC_ACCENT);
            hLine(g, x + 4, y + h - 2, Math.max(0, w - 8), MAGIC_RUNE);
        }
    }

    // ── 进度 / 容量条（扁平，无发光）────────────────────────────────────────────

    public static void drawProgressBar(GuiGraphics g, int x, int y, int w, int h,
                                       float progress, int color) {
        g.fill(x, y, x + w, y + h, BG_CONTENT);
        border1px(g, x, y, w, h, LINE);
        int fill = (int) Math.max(0, Math.min(w - 2, (w - 2) * progress));
        if (fill > 0) {
            g.fill(x + 1, y + 1, x + 1 + fill, y + h - 1, color);
        }
    }

    // ── 按钮 ────────────────────────────────────────────────────────────────

    public static void drawButton(GuiGraphics g, int x, int y, int w, int h,
                                  boolean hovered, boolean active, int accent) {
        drawButton(g, x, y, w, h, hovered, active, false, accent);
    }

    public static void drawButton(GuiGraphics g, int x, int y, int w, int h,
                                  boolean hovered, boolean active, boolean primary, int accent) {
        HudSkin.button(g, x, y, w, h, hovered, active, primary, 1.0F);
        if (active && !primary && accent != ACCENT) {
            g.fill(x + 2, y + 3, x + 4, y + h - 3, accent);
        }
    }

    public static void drawTab(GuiGraphics g, int x, int y, int w, int h,
                               boolean selected, boolean hovered) {
        if (selected) {
            g.fillGradient(x + 1, y + 1, x + w - 1, y + h, 0xFF1C2C36, 0xFF131E25);
            g.fill(x + 1, y, x + w - 1, y + 1, LINE_SOFT);
            g.fill(x + 1, y + 1, x + 2, y + h, LINE);
            g.fill(x + w - 2, y + 1, x + w - 1, y + h, LINE);
            g.fill(x + 6, y + h - 2, x + w - 6, y + h, COPPER);
        } else if (hovered) {
            g.fill(x + 1, y + 2, x + w - 1, y + h, 0xFF131D24);
            hLine(g, x, y + h - 1, w, LINE_SOFT);
        } else {
            hLine(g, x, y + h - 1, w, LINE);
        }
    }

    public static void drawMagicTab(GuiGraphics g, int x, int y, int w, int h,
                                    boolean selected, boolean hovered) {
        int bg = selected ? 0xFF160F26
                : hovered ? 0xFF151121
                          : 0xFF0D0A16;
        g.fill(x, y, x + w, y + h, bg);
        if (selected) {
            g.fill(x, y + h - 3, x + w, y + h - 1, MAGIC_ACCENT);
            hLine(g, x + 8, y + h - 1, Math.max(0, w - 16), MAGIC_RUNE);
        } else {
            hLine(g, x, y + h - 1, w, MAGIC_LINE);
        }
    }

    private static void drawCornerGlyphs(GuiGraphics g, int x, int y, int w, int h, int color) {
        int a = 7;
        hLine(g, x + 4, y + 5, a, color);
        vLine(g, x + 5, y + 4, a, color);
        hLine(g, x + w - 4 - a, y + 5, a, color);
        vLine(g, x + w - 6, y + 4, a, color);
        hLine(g, x + 4, y + h - 6, a, color);
        vLine(g, x + 5, y + h - 4 - a, a, color);
        hLine(g, x + w - 4 - a, y + h - 6, a, color);
        vLine(g, x + w - 6, y + h - 4 - a, a, color);
    }

    /** 0..1 比例转百分比整数(UI 共享)。 */
    public static int percent(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 100.0F);
    }
}
