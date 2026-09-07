package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.GuiGraphics;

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
    public static final int BG_PANEL    = 0xFF0E1316;
    /** 内容区底色（略浅，不透明）。 */
    public static final int BG_CONTENT  = 0xFF121A1F;
    /** 卡片 / 详情面底色（不透明，比内容区再亮一层）。 */
    public static final int SURFACE     = 0xFF1A242B;
    /** 列表行默认底色（不透明，比内容区略深）。 */
    public static final int ROW_BG      = 0xFF10181D;

    // ── 强调色（单一淡青，临床感）──────────────────────────────────────────────
    public static final int ACCENT      = 0xFF7FB3BE;
    public static final int ACCENT_DIM  = 0xFF4A6B72;

    // ── 文字 ────────────────────────────────────────────────────────────────
    /** 主文字：骨白 */
    public static final int TEXT        = 0xFFE6E1D8;
    /** 次要文字 */
    public static final int TEXT_DIM    = 0xFF9AA0A0;
    /** 极淡文字 / 占位提示 */
    public static final int TEXT_FAINT  = 0xFF5E676C;

    // ── 状态色（柔和，避免高饱和）────────────────────────────────────────────────
    /** 启用 / 可用：柔和鼠尾草绿 */
    public static final int OK          = 0xFF8FB98C;
    /** 停用 / 不可用：哑灰 */
    public static final int INACTIVE    = 0xFF6A6F72;
    /** 警示 / 危险：哑陶土红 */
    public static final int DANGER      = 0xFFBE8A7F;

    // ── 线条 ────────────────────────────────────────────────────────────────
    /** 默认 1px 边框 */
    public static final int LINE        = 0xFF2A363C;
    /** 较亮分隔线 / 内描边 */
    public static final int LINE_SOFT   = 0xFF3A474E;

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
    public static final int TAB_H       = 16;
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

    /** 标准主面板：扁平底 + 1px 外边框 + 顶部一道淡青细线（唯一的“主题色”点缀）。 */
    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, BG_PANEL);
        border1px(g, x, y, w, h, LINE);
        // 顶部 1px 淡青强调线
        g.fill(x + 1, y + 1, x + w - 1, y + 2, ACCENT_DIM);
    }

    /** 魔法侧主面板：暗紫底、金青双线和克制符文边角。 */
    public static void drawMagicPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, MAGIC_BG);
        border1px(g, x, y, w, h, MAGIC_LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, MAGIC_ACCENT);
        g.fill(x + 1, y + 3, x + w - 1, y + 4, 0x884BDBD2);
        drawCornerGlyphs(g, x, y, w, h, MAGIC_GOLD);
    }

    /** 内容子区域底色 + 细边框（用于列表框、详情框等）。 */
    public static void drawInset(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, BG_CONTENT);
        border1px(g, x, y, w, h, LINE);
    }

    public static void drawMagicInset(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, MAGIC_CONTENT);
        border1px(g, x, y, w, h, MAGIC_LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x663D2E59);
    }

    /** 卡片：表面色 + 边框；选中时边框转淡青并加左侧 2px 竖条。 */
    public static void drawCard(GuiGraphics g, int x, int y, int w, int h, boolean selected) {
        g.fill(x, y, x + w, y + h, SURFACE);
        border1px(g, x, y, w, h, selected ? ACCENT : LINE);
        if (selected) {
            g.fill(x, y, x + 2, y + h, ACCENT);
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

    /** 自绘按钮底图（文字由调用方绘制）。 */
    public static void drawButton(GuiGraphics g, int x, int y, int w, int h,
                                  boolean hovered, boolean active, int accent) {
        int bg = !active ? 0x80101619
                : hovered ? 0xFF1C2A30
                          : 0xFF161F24;
        g.fill(x, y, x + w, y + h, bg);
        border1px(g, x, y, w, h, !active ? LINE : hovered ? accent : LINE_SOFT);
        // 启用时左侧 2px 功能色竖条
        if (active) {
            g.fill(x, y, x + 2, y + h, accent);
        }
    }

    // ── 标签栏 ──────────────────────────────────────────────────────────────

    /** 绘制单个标签格底图（文字由调用方绘制）。选中时底色提亮 + 底部淡青指示条。 */
    public static void drawTab(GuiGraphics g, int x, int y, int w, int h,
                               boolean selected, boolean hovered) {
        int bg = selected ? BG_PANEL
                : hovered ? 0xFF141D22
                          : 0xFF0F1519;
        g.fill(x, y, x + w, y + h, bg);
        if (selected) {
            // 底部 2px 淡青指示条
            g.fill(x, y + h - 2, x + w, y + h, ACCENT);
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
