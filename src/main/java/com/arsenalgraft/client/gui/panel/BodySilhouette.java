package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 玩家躯体图:像素人形 + 贴着部件摆的槽位点。
 *
 * <p>取代原来的纯列表。列表把"我身上装了什么"变成一串需要逐行读的文字,而改造本质是
 * <b>装在身体某个部位</b>的——空间信息用空间表达,一眼就能看出"哪儿满了、哪儿还空着"。</p>
 *
 * <p>第二版。第一版拼出来的是块砖,不是人:头是压在躯干上的方块、躯干接近正方形、
 * 两条腿其实是一整块和躯干同宽的板子只开了 4px 缝;六组槽位点按"面板比例"摆放,
 * 和身体没有关系——"背"和"手"两组漂在身体外的空白里,六组长得一模一样又没有名字。
 * 这一版逐条改掉:</p>
 * <ul>
 *   <li><b>比例与人形</b>:{@link #FIGURE} 是一张 16×32 的身体像素图(头 8×8、双臂 4×12、
 *       躯干 8×12、双腿 4×12),逐格上色并沿轮廓与部件接缝描 1px 墨线,上亮下暗两档明暗。
 *       身体像素边长 {@link #CELL} —— 改这一个数就整体放大缩小。</li>
 *   <li><b>点阵贴部位</b>:每组点阵落在它代表的部件上或紧贴部件旁边(胸口的点就画在胸口),
 *       侧栏那几组各带一条 1px 引线连回部件,不再各自漂着。</li>
 *   <li><b>读数</b>:每组带部位名与 {@code 已装/容量},选中部位时整块身体描绿框。</li>
 * </ul>
 *
 * <p>几何只有一份:{@link #layout} 同时供渲染、命中框与测试使用,画在哪儿就点得在哪儿。
 * 离线预览脚本 {@code tools/preview-body-silhouette.cjs} 也从本文件的这两张表里读数。</p>
 */
public final class BodySilhouette {

    /** 槽位点的边长。 */
    private static final int DOT = 5;
    /** 槽位点之间的间距。 */
    private static final int DOT_GAP = 3;
    /** 一行文字的高度。 */
    private static final int LINE_H = 9;
    /** 部位名与计数固定分两行(栏宽放不下一行)。 */
    private static final int LABEL_LINES = 2;
    /** 说明文字至少要占的宽度:再短的标签也要留出可点的边距。 */
    private static final int BLOCK_MIN_W = 27;
    /** 点阵与它下面那行说明之间的空隙。 */
    private static final int LABEL_GAP = 2;
    /** 一个身体像素的边长。 */
    private static final int CELL = 3;
    /** 身体像素图的宽高(格)。 */
    private static final int FIG_COLS = 16;
    private static final int FIG_ROWS = 32;

    /** 人形像素图:'.' 空、'l' 受光面、'b' 本体、'd' 背光面。 */
    private static final String[] FIGURE = {
            "....llllllll....",
            "....lbbbbbbd....",
            "....lbbbbbbd....",
            "....lbbbbbbd....",
            "....lbbbbbbd....",
            "....lbbbbbbd....",
            "....lbbbbbbd....",
            "....dddddddd....",
            "......dddd......",
            "llllllllllllllll",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "lbbdlbbbbbbdlbbd",
            "dddddddddddddddd",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "....lbddlbdd....",
            "...lbbbdlbbbd...",
            "...dddddddddd...",
    };

    /**
     * 人形三档明暗 + 墨线。
     *
     * <p>只描一圈同色的线,人形会读成"空心的框"——线比内部亮,眼睛先看见框、看不见身体。
     * 所以描边分两侧:上/左是受光棱({@link #TONE_LIGHT}),下/右与部件接缝是墨线
     * ({@link #INK}),内部仍是三档明暗。整体比槽位点暗,保证"剪影是背景、点是前景"。</p>
     */
    private static final int INK = 0xFF141D23;
    private static final int TONE_DARK = 0xFF243440;
    private static final int TONE_BASE = 0xFF2E4150;
    private static final int TONE_LIGHT = 0xFF3E5666;
    /** 胸口的点阵垫一层墨色底:空心点压在身体上也读得出来,读成"开口"而不是一块黑板。 */
    private static final int PLATE = INK;
    /** 引线:从部件牵到侧栏那组点。 */
    private static final int LEAD = ArsenalScreenStyle.LINE;

    /** 身体分区(格坐标,左闭右开)。用来描部件接缝,也用来在选中时描整块。 */
    private enum Part {
        HEAD(4, 0, 12, 8),
        NECK(6, 8, 10, 9),
        TORSO(4, 9, 12, 21),
        ARM_L(0, 9, 4, 21),
        ARM_R(12, 9, 16, 21),
        LEG_L(3, 21, 8, 32),
        LEG_R(8, 21, 13, 32),
        FEET_L(3, 30, 8, 32),
        FEET_R(8, 30, 13, 32);

        private final int col0;
        private final int row0;
        private final int col1;
        private final int row1;

        Part(int col0, int row0, int col1, int row1) {
            this.col0 = col0;
            this.row0 = row0;
            this.col1 = col1;
            this.row1 = row1;
        }
    }

    /** 点阵块挂在躯体列的哪一侧:{@code BOTTOM_LEFT} 只有内置那一条。 */
    private enum Side { LEFT, RIGHT, ON_BODY, BOTTOM_LEFT }

    /** 一组槽位点的落位:relY 相对躯体列顶边;perRow/maxRows 决定点阵块大小。 */
    private record Placement(int relY, int perRow, int maxRows, Side side) {
    }

    private static final Map<SlotType, Placement> PLACEMENTS = new EnumMap<>(SlotType.class);

    static {
        // 每组都贴着它代表的部件:头在上、背与手在左、腿与足在右,胸直接画在胸口上。
        // 侧栏左右各一列,纵排顺序照着身体从上到下走,视线不用来回跳。
        PLACEMENTS.put(SlotType.HEAD, new Placement(8, 3, 1, Side.RIGHT));
        PLACEMENTS.put(SlotType.BACK, new Placement(34, 3, 1, Side.LEFT));
        PLACEMENTS.put(SlotType.CHEST, new Placement(42, 3, 2, Side.ON_BODY));
        PLACEMENTS.put(SlotType.HAND, new Placement(70, 3, 2, Side.LEFT));
        PLACEMENTS.put(SlotType.LEGS, new Placement(66, 3, 1, Side.RIGHT));
        PLACEMENTS.put(SlotType.FEET, new Placement(94, 3, 2, Side.RIGHT));
        PLACEMENTS.put(SlotType.INTERNAL, new Placement(120, 10, 2, Side.BOTTOM_LEFT));
    }

    /** 选中部位时描绿框的身体分区。 */
    private static final Map<SlotType, List<Part>> HIGHLIGHT = new EnumMap<>(SlotType.class);

    static {
        HIGHLIGHT.put(SlotType.HEAD, List.of(Part.HEAD));
        HIGHLIGHT.put(SlotType.CHEST, List.of(Part.TORSO));
        HIGHLIGHT.put(SlotType.BACK, List.of(Part.TORSO));
        HIGHLIGHT.put(SlotType.HAND, List.of(Part.ARM_L, Part.ARM_R));
        HIGHLIGHT.put(SlotType.LEGS, List.of(Part.LEG_L, Part.LEG_R));
        HIGHLIGHT.put(SlotType.FEET, List.of(Part.FEET_L, Part.FEET_R));
    }

    private BodySilhouette() {
    }

    /**
     * 躯体图上画得出槽位点的部位。
     *
     * <p>{@code UNIVERSAL} 不在其中:它不对应身体的任何具体位置,画到哪儿都是错的。
     * 点击筛选自然也筛不到它——通用槽的改造要靠搜索或路线页签找。</p>
     */
    public static Set<SlotType> renderedSlots() {
        return EnumSet.copyOf(PLACEMENTS.keySet());
    }

    /**
     * 一组槽位点的落位:点阵外框、每行点数、显示几个点、说明文字的位置与行数、内容外框。
     *
     * <p>渲染、命中与测试共用这一份算式。测试不自己再算一遍坐标——那样只能验证
     * "我算得和我算得一样"。</p>
     *
     * <p>两个框各有各的用途:{@code dots} 是画出来的点阵,也是点得到的靶子(标签只说明,
     * 不参与命中,否则点到点阵与标签之间的空白也算选中);{@code content} 是点阵 ∪ 标签
     * 的真实占位,用来钉住"六个部位 + 内置条两两不重叠"。</p>
     */
    public record Layout(int[] dots, int perRow, int shown, int labelY, int labelLines,
                         int labelCenterX, int[] content) {
    }

    /**
     * 某槽位在躯体图上的落位。
     *
     * @param used       已装数量
     * @param cap        有效容量(可被"多肢体"改造抬高;一行放不下的部位点阵只画一行,
     *                   超出部分由标签上的数字承担,不会撑破版面)
     * @param labelWidth 部位名与计数里最宽的一行(渲染时按真实字体量;中文 18、英文 30)
     */
    public static Layout layout(SlotType slot, int x, int y, int w, int h, int used, int cap,
                                int labelWidth) {
        Placement place = PLACEMENTS.get(slot);
        if (place == null) {
            int[] box = {x + w / 2, y + h / 2, DOT, DOT};
            return new Layout(box, 1, 1, y + h / 2, 1, x + w / 2, box);
        }
        int shown = Math.min(Math.max(cap, used), place.perRow() * place.maxRows());
        int rows = Math.min(place.maxRows(), Math.max(1, (shown + place.perRow() - 1) / place.perRow()));
        int cols = Math.min(shown, place.perRow());
        int blockW = cols * DOT + Math.max(0, cols - 1) * DOT_GAP;
        int blockH = rows * DOT + Math.max(0, rows - 1) * DOT_GAP;

        int gutter = Math.max(0, (w - FIG_COLS * CELL) / 2);
        int cx = x + w / 2;
        int leftX = x + Math.max(0, (gutter - blockW) / 2);
        int rightX = x + w - gutter + Math.max(0, (gutter - blockW) / 2);
        int dotsX = switch (place.side()) {
            case LEFT -> leftX;
            case RIGHT -> rightX;
            case ON_BODY -> cx - blockW / 2;
            case BOTTOM_LEFT -> x + 2;
        };
        int dotsY = y + place.relY();
        dotsX = Math.max(x, Math.min(dotsX, x + w - blockW));
        dotsY = Math.min(dotsY, y + h - blockH);

        // 部位名与已装/容量分两行:栏宽只有 38px,中英混排塞成一行必然顶到人形。
        int textW = Math.max(labelWidth, BLOCK_MIN_W);
        int textY = dotsY + blockH + LABEL_GAP;
        if (place.side() == Side.ON_BODY) {
            textY = dotsY + (blockH - LABEL_LINES * LINE_H) / 2;
        }
        int textX = switch (place.side()) {
            case ON_BODY -> x + w - gutter + gutter / 2;
            case BOTTOM_LEFT -> x + 2 + blockW / 2;
            default -> dotsX + blockW / 2;
        };

        int[] dots = {dotsX, dotsY, blockW, blockH};
        // 点少时点阵块会窄,标签却还是那么宽——整块锁进躯体列,不许往框外探。
        int labelLeft = Math.max(x, Math.min(textX - textW / 2, x + w - textW));
        int top = Math.min(dotsY, textY);
        int bottom = Math.max(dotsY + blockH, textY + LABEL_LINES * LINE_H);
        int left = Math.min(dotsX, labelLeft);
        int right = Math.max(dotsX + blockW, labelLeft + textW);
        return new Layout(dots, place.perRow(), shown, textY, LABEL_LINES, labelLeft + textW / 2,
                new int[]{left, top, right - left, bottom - top});
    }

    /**
     * 画躯体图。
     *
     * @param selectedSlot 当前库里选中的改造所属槽位;高亮对应部位,让"这件装在哪"一目了然
     * @return 各部位点阵的命中矩形(就是画出来的那些点的外框),供点击选中部位
     */
    public static Map<SlotType, int[]> render(GuiGraphics g, int x, int y, int w, int h,
                                              PlayerModificationData data,
                                              @Nullable SlotType selectedSlot) {
        Map<SlotType, int[]> hitboxes = new EnumMap<>(SlotType.class);
        Font font = Minecraft.getInstance().font;
        int fx = x + (w - FIG_COLS * CELL) / 2;
        int fy = y + 4;
        drawFigure(g, fx, fy, selectedSlot);

        for (SlotType slot : PLACEMENTS.keySet()) {
            int used = data.slotUsage(slot);
            int cap = data.effectiveSlotCapacity(slot);
            Component name = Component.translatable(slot.getTranslationKey());
            Component count = Component.literal(used + "/" + cap);
            Layout at = layout(slot, x, y, w, h, used, cap,
                    Math.max(font.width(name), font.width(count)));
            boolean highlight = slot == selectedSlot;
            drawLead(g, PLACEMENTS.get(slot), at, fx);
            drawDots(g, at, used, highlight, PLACEMENTS.get(slot).side() == Side.ON_BODY);
            drawLabel(g, font, at, name, count, used, highlight);
            hitboxes.put(slot, at.dots());
        }
        return hitboxes;
    }

    /**
     * 一个部位的点阵块牵回它所在部件的引线。
     *
     * <p>六组点长得一样,光靠位置还是可能看错,一条 1px 线把"这排点是这儿"钉死:
     * 侧栏那几组从部件牵到点阵,画在胸口的点阵则把说明文字牵回胸口。</p>
     */
    private static void drawLead(GuiGraphics g, Placement place, Layout at, int fx) {
        if (place == null) {
            return;
        }
        int midY = at.dots()[1] + at.dots()[3] / 2;
        int figureLeft = fx;
        int figureRight = fx + FIG_COLS * CELL;
        if (place.side() == Side.LEFT && at.dots()[0] + at.dots()[2] < figureLeft) {
            g.fill(at.dots()[0] + at.dots()[2] + 1, midY, figureLeft - 2, midY + 1, LEAD);
        } else if (place.side() == Side.RIGHT && at.dots()[0] > figureRight) {
            g.fill(figureRight + 2, midY, at.dots()[0] - 1, midY + 1, LEAD);
        } else if (place.side() == Side.ON_BODY) {
            int textLeft = at.labelCenterX() - LINE_H * 2;
            g.fill(figureRight - 1, midY, Math.max(figureRight + 2, textLeft), midY + 1, LEAD);
        }
    }

    /**
     * 极简像素人形。
     *
     * <p>用<b>深色</b>填充而不是浅灰:槽位点是青色高亮,底子比点还亮的话点就被压住了
     * ——第一版正是这个毛病,人形成了一块浅灰方块,点画在上面反而更暗、读不出来。
     * 剪影是背景,点是前景,亮度关系必须反过来。</p>
     */
    private static void drawFigure(GuiGraphics g, int fx, int fy, @Nullable SlotType selectedSlot) {
        for (int row = 0; row < FIG_ROWS; row++) {
            String line = FIGURE[row];
            for (int col = 0; col < FIG_COLS; col++) {
                int tone = tone(line.charAt(col));
                if (tone == 0) {
                    continue;
                }
                int px = fx + col * CELL;
                int py = fy + row * CELL;
                g.fill(px, py, px + CELL, py + CELL, tone);
                Part here = partAt(col, row);
                if (partAt(col, row - 1) != here) {
                    g.fill(px, py, px + CELL, py + 1, TONE_LIGHT);
                }
                if (partAt(col, row + 1) != here) {
                    g.fill(px, py + CELL - 1, px + CELL, py + CELL, INK);
                }
                if (partAt(col - 1, row) != here) {
                    g.fill(px, py, px + 1, py + CELL, TONE_LIGHT);
                }
                if (partAt(col + 1, row) != here) {
                    g.fill(px + CELL - 1, py, px + CELL, py + CELL, INK);
                }
            }
        }
        List<Part> parts = selectedSlot == null ? null : HIGHLIGHT.get(selectedSlot);
        if (parts == null) {
            return;
        }
        for (Part part : parts) {
            int px = fx + part.col0 * CELL;
            int py = fy + part.row0 * CELL;
            int pw = (part.col1 - part.col0) * CELL;
            int ph = (part.row1 - part.row0) * CELL;
            ring(g, px, py, pw, ph, ArsenalScreenStyle.OK);
        }
    }

    private static int tone(char c) {
        return switch (c) {
            case 'l' -> TONE_LIGHT;
            case 'b' -> TONE_BASE;
            case 'd' -> TONE_DARK;
            default -> 0;
        };
    }

    private static Part partAt(int col, int row) {
        if (col < 0 || col >= FIG_COLS || row < 0 || row >= FIG_ROWS) {
            return null;
        }
        for (Part part : Part.values()) {
            if (col >= part.col0 && col < part.col1 && row >= part.row0 && row < part.row1) {
                return part;
            }
        }
        return null;
    }

    /**
     * 画一个部位的槽位点:已占用实心、空位空心。
     *
     * <p>{@code onBody} 的那组(胸口)每个点自带 1px 墨色底:整块垫一层底色会变成胸口的
     * 一块黑板,一个点一个开口才读成"装在这儿"。</p>
     */
    private static void drawDots(GuiGraphics g, Layout at, int used, boolean highlight, boolean onBody) {
        int[] dots = at.dots();
        for (int i = 0; i < at.shown(); i++) {
            int dx = dots[0] + (i % at.perRow()) * (DOT + DOT_GAP);
            int dy = dots[1] + (i / at.perRow()) * (DOT + DOT_GAP);
            if (onBody) {
                g.fill(dx - 1, dy - 1, dx + DOT + 1, dy + DOT + 1, PLATE);
            }
            int color = i < used ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE_SOFT;
            if (i < used) {
                g.fill(dx, dy, dx + DOT, dy + DOT, color);
            } else {
                // 空位画成框而不是实心:一眼区分"占了"与"还能装"。
                g.fill(dx, dy, dx + DOT, dy + 1, color);
                g.fill(dx, dy + DOT - 1, dx + DOT, dy + DOT, color);
                g.fill(dx, dy, dx + 1, dy + DOT, color);
                g.fill(dx + DOT - 1, dy, dx + DOT, dy + DOT, color);
            }
        }
        if (highlight) {
            ring(g, dots[0] - 2, dots[1] - 2, dots[2] + 4, dots[3] + 4, ArsenalScreenStyle.OK);
        }
    }

    /** 部位名 + 已装/容量,两行居中。 */
    private static void drawLabel(GuiGraphics g, Font font, Layout at, Component name,
                                  Component count, int used, boolean highlight) {
        int nameColor = highlight ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM;
        int countColor = highlight ? ArsenalScreenStyle.OK
                : used > 0 ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_FAINT;
        if (at.labelLines() <= 1) {
            int textW = font.width(name) + 4 + font.width(count);
            int tx = at.labelCenterX() - textW / 2;
            g.drawString(font, name, tx, at.labelY(), nameColor, false);
            g.drawString(font, count, tx + font.width(name) + 4, at.labelY(), countColor, false);
            return;
        }
        g.drawCenteredString(font, name, at.labelCenterX(), at.labelY(), nameColor);
        g.drawCenteredString(font, count, at.labelCenterX(), at.labelY() + LINE_H, countColor);
    }

    private static void ring(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** 某槽位在躯体图上是否被点中。 */
    public static boolean hit(int[] box, double mx, double my) {
        return box != null && mx >= box[0] - 2 && mx <= box[0] + box[2] + 2
                && my >= box[1] - 2 && my <= box[1] + box[3] + 2;
    }

    /** 已装改造所属槽位(用于把库里的选中项映射回身体部位)。 */
    @Nullable
    public static SlotType slotOf(@Nullable InstalledModification mod) {
        return mod == null || mod.getTemplate() == null ? null : mod.getTemplate().getSlotType();
    }
}
