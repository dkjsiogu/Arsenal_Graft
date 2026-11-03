package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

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
    private static final int CELL = 4;
    /** 身体像素图的宽高(格)。 */
    private static final int FIG_COLS = 20;
    private static final int FIG_ROWS = 40;
    /** 80x160 的像素解剖剪影（tools/generate-body-figure.py）。 */
    private static final ResourceLocation BODY_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "arsenalgraft", "textures/gui/terminal/body_front.png");

    /**
     * 人形三档明暗 + 墨线。
     *
     * <p>只描一圈同色的线,人形会读成"空心的框"——线比内部亮,眼睛先看见框、看不见身体。
     * 所以描边分两侧:上/左是受光棱({@link #TONE_LIGHT}),下/右与部件接缝是墨线
     * ({@link #INK}),内部仍是三档明暗。整体比槽位点暗,保证"剪影是背景、点是前景"。</p>
     */
    private static final int INK = 0xFF141D23;
    /** 胸口的点阵垫一层墨色底:空心点压在身体上也读得出来,读成"开口"而不是一块黑板。 */
    private static final int PLATE = INK;
    /** 引线:从部件牵到侧栏那组点。 */
    private static final int LEAD = ArsenalScreenStyle.LINE;

    /** 身体分区(格坐标,左闭右开)。用来描部件接缝,也用来在选中时描整块。 */
    private enum Part {
        HEAD(6, 0, 14, 8),
        NECK(8, 7, 12, 10),
        TORSO(4, 9, 16, 23),
        ARM_L(1, 9, 5, 27),
        ARM_R(15, 9, 19, 27),
        LEG_L(5, 23, 10, 39),
        LEG_R(10, 23, 15, 39),
        FEET_L(4, 36, 10, 40),
        FEET_R(10, 36, 16, 40);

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
    private record Placement(int relY, int perRow, int maxRows, Side side, boolean singleLine) {
    }

    private static final Map<SlotType, Placement> PLACEMENTS = new EnumMap<>(SlotType.class);

    static {
        // 每组都贴着它代表的部件:头在上、背与手在左、腿与足在右,胸直接画在胸口上。
        // 侧栏左右各一列,纵排顺序照着身体从上到下走,视线不用来回跳。
        PLACEMENTS.put(SlotType.HEAD, new Placement(10, 3, 1, Side.RIGHT, false));
        PLACEMENTS.put(SlotType.BACK, new Placement(44, 3, 1, Side.LEFT, false));
        PLACEMENTS.put(SlotType.CHEST, new Placement(58, 3, 2, Side.ON_BODY, false));
        PLACEMENTS.put(SlotType.HAND, new Placement(78, 3, 2, Side.LEFT, false));
        PLACEMENTS.put(SlotType.LEGS, new Placement(114, 3, 1, Side.RIGHT, false));
        PLACEMENTS.put(SlotType.FEET, new Placement(130, 3, 2, Side.RIGHT, true));
        PLACEMENTS.put(SlotType.INTERNAL, new Placement(118, 5, 2, Side.BOTTOM_LEFT, false));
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
     * 概览页用的缩小剪影：同一张解剖贴图缩到 w×h，按部位叠一层状态色（激活偏绿、仅停用偏灰），
     * 选中改造所在部位描淡青框，胸口中心一格表示通用核心。
     *
     * @param state 0=该部位没有改造，1=只有停用的，2=有激活的
     */
    public static void renderMini(GuiGraphics g, int x, int y, int w, int h,
                                  java.util.function.ToIntFunction<SlotType> state, @Nullable SlotType selected) {
        int tw = FIG_COLS * CELL, th = FIG_ROWS * CELL;
        g.blit(BODY_TEXTURE, x, y, w, h, 0.0F, 0.0F, tw, th, tw, th);
        Map<Part, Integer> tint = new EnumMap<>(Part.class);
        Set<Part> outline = EnumSet.noneOf(Part.class);
        Map<SlotType, List<Part>> parts = new EnumMap<>(HIGHLIGHT);
        parts.put(SlotType.INTERNAL, List.of(Part.TORSO));
        parts.forEach((slot, list) -> {
            int s = state.applyAsInt(slot);
            for (Part part : list) {
                tint.merge(part, s, Math::max);
                if (slot == selected) outline.add(part);
            }
        });
        for (Part part : Part.values()) {
            int px = x + part.col0 * w / FIG_COLS, py = y + part.row0 * h / FIG_ROWS;
            int px1 = x + part.col1 * w / FIG_COLS, py1 = y + part.row1 * h / FIG_ROWS;
            int s = tint.getOrDefault(part, 0);
            if (s > 0) g.fill(px, py, px1, py1, s == 2 ? 0x5546A06A : 0x40808A8E);
            if (outline.contains(part)) ArsenalScreenStyle.border1px(g, px, py, px1 - px, py1 - py, ArsenalScreenStyle.ACCENT);
        }
        int core = state.applyAsInt(SlotType.UNIVERSAL);
        int cx = x + w / 2, cy = y + 14 * h / FIG_ROWS;
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, core == 2 ? ArsenalScreenStyle.OK : core == 1 ? ArsenalScreenStyle.INACTIVE : ArsenalScreenStyle.LINE_SOFT);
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
        int labelLines = place.singleLine() ? 1 : LABEL_LINES;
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
        int textW = Math.max(place.singleLine() ? labelWidth * 2 + 4 : labelWidth, BLOCK_MIN_W);
        int textY = dotsY + blockH + LABEL_GAP;
        if (place.side() == Side.ON_BODY) {
            textY = dotsY + (blockH - labelLines * LINE_H) / 2;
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
        int bottom = Math.max(dotsY + blockH, textY + labelLines * LINE_H);
        int left = Math.min(dotsX, labelLeft);
        int right = Math.max(dotsX + blockW, labelLeft + textW);
        return new Layout(dots, place.perRow(), shown, textY, labelLines, labelLeft + textW / 2,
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
     * 像素解剖剪影：透明底 80x160 贴图 + 极淡的解剖网格 + 选中部位铜框。
     *
     * <p>不是“灰色方块人”：左侧机械臂（钢段/铜关节）、右侧生体臂（血肉/缝线）、
     * 胸口造化核心、脊柱铜线、骨盆装甲板。网格只做 1px/16px 的参考线，
     * 保证它读起来像一张手术台扫描图，而不是一张立绘。</p>
     */
    private static void drawFigure(GuiGraphics g, int fx, int fy, @Nullable SlotType selectedSlot) {
        int w = FIG_COLS * CELL;
        int h = FIG_ROWS * CELL;
        // 解剖网格：中线略暖，其余极淡。
        for (int gx = 0; gx <= w; gx += CELL * 4) {
            int color = gx == w / 2 ? 0x22B07A46 : 0x14AAB6BE;
            g.fill(fx + gx, fy, fx + gx + 1, fy + h, color);
        }
        for (int gy = 0; gy <= h; gy += CELL * 4) {
            g.fill(fx, fy + gy, fx + w, fy + gy + 1, 0x14AAB6BE);
        }
        // 四角刻线
        int tick = 6;
        for (int[] c : new int[][]{{fx, fy, 1, 1}, {fx + w - 1, fy, -1, 1},
                {fx, fy + h - 1, 1, -1}, {fx + w - 1, fy + h - 1, -1, -1}}) {
            g.fill(c[0], c[1], c[0] + c[2] * tick, c[1] + c[3], 0xFFB07A46);
            g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3] * tick, 0xFFB07A46);
        }
        g.blit(BODY_TEXTURE, fx, fy, w, h, 0.0F, 0.0F, w, h, w, h);
        List<Part> parts = selectedSlot == null ? null : HIGHLIGHT.get(selectedSlot);
        if (parts == null) {
            return;
        }
        for (Part part : parts) {
            int px = fx + part.col0 * CELL;
            int py = fy + part.row0 * CELL;
            int pw = (part.col1 - part.col0) * CELL;
            int ph = (part.row1 - part.row0) * CELL;
            ring(g, px, py, pw, ph, 0xFFD8A05A);
        }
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
