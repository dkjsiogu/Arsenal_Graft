package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * 玩家躯体图:像素人形剪影 + 各部位的槽位点。
 *
 * <p>取代原来的纯列表。列表把"我身上装了什么"变成一串需要逐行读的文字,而改造本质是
 * <b>装在身体某个部位</b>的——空间信息用空间表达,一眼就能看出"哪儿满了、哪儿还空着"。</p>
 *
 * <p>{@code INTERNAL} 有 10 个容量,人形剪影上放不下十个点,所以它单独占剪影下方的
 * 一条带状区。硬塞进人形只会让躯干变成一团挤在一起的点,反而不如分开清楚。</p>
 */
public final class BodySilhouette {

    /** 槽位点的边长。 */
    private static final int DOT = 5;
    /** 槽位点之间的间距。 */
    private static final int DOT_GAP = 2;

    /** 人形各部位的锚点(相对于绘制区左上角的比例),以及槽位点的排布方向。 */
    private record Anchor(float fx, float fy, boolean horizontal) {
    }

    private static final Map<SlotType, Anchor> ANCHORS = new EnumMap<>(SlotType.class);

    static {
        // 各部位横向错开:全堆在中轴线上时六组点连成一竖列,分不清哪组是哪个部位。
        // 错开后每组点落在它对应的身体位置旁边,空间关系自己会说话。
        ANCHORS.put(SlotType.HEAD, new Anchor(0.50F, 0.02F, true));
        ANCHORS.put(SlotType.BACK, new Anchor(0.20F, 0.20F, true));
        ANCHORS.put(SlotType.CHEST, new Anchor(0.50F, 0.26F, true));
        ANCHORS.put(SlotType.HAND, new Anchor(0.80F, 0.36F, true));
        ANCHORS.put(SlotType.LEGS, new Anchor(0.50F, 0.62F, true));
        ANCHORS.put(SlotType.FEET, new Anchor(0.50F, 0.84F, true));
    }

    private BodySilhouette() {
    }

    /**
     * 画躯体图。
     *
     * @param selectedSlot 当前库里选中的改造所属槽位;高亮对应部位,让"这件装在哪"一目了然
     * @return 各槽位点的命中矩形,供点击选中部位
     */
    public static Map<SlotType, int[]> render(GuiGraphics g, int x, int y, int w, int h,
                                              PlayerModificationData data,
                                              @Nullable SlotType selectedSlot) {
        Map<SlotType, int[]> hitboxes = new EnumMap<>(SlotType.class);
        drawFigure(g, x, y, w, h);

        for (Map.Entry<SlotType, Anchor> e : ANCHORS.entrySet()) {
            SlotType slot = e.getKey();
            Anchor a = e.getValue();
            int used = data.slotUsage(slot);
            int cap = data.effectiveSlotCapacity(slot);
            int cx = x + (int) (w * a.fx());
            int cy = y + (int) (h * a.fy());
            hitboxes.put(slot, drawSlotDots(g, cx, cy, used, cap, slot == selectedSlot));
        }

        // INTERNAL 单独一条:容量 10,挤进人形只会糊成一团。
        int stripY = y + h - DOT - 2;
        int used = data.slotUsage(SlotType.INTERNAL);
        int cap = data.effectiveSlotCapacity(SlotType.INTERNAL);
        hitboxes.put(SlotType.INTERNAL,
                drawSlotDots(g, x + w / 2, stripY, used, cap, SlotType.INTERNAL == selectedSlot));
        g.drawString(Minecraft.getInstance().font,
                Component.translatable("gui.arsenalgraft.slot_internal"),
                x + 2, stripY - 10, ArsenalScreenStyle.TEXT_DIM, false);
        return hitboxes;
    }

    /**
     * 极简像素人形。
     *
     * <p>用<b>深色</b>填充而不是浅灰:槽位点是青色高亮,底子比点还亮的话点就被压住了
     * ——第一版正是这个毛病,人形成了一块浅灰方块,点画在上面反而更暗、读不出来。
     * 剪影是背景,点是前景,亮度关系必须反过来。</p>
     */
    private static void drawFigure(GuiGraphics g, int x, int y, int w, int h) {
        int cx = x + w / 2;
        int line = ArsenalScreenStyle.SURFACE;
        int headR = Math.max(4, w / 10);
        // 头
        g.fill(cx - headR, y + (int) (h * 0.02F), cx + headR, y + (int) (h * 0.02F) + headR * 2, line);
        // 躯干
        int torsoW = Math.max(8, w / 5);
        g.fill(cx - torsoW, y + (int) (h * 0.18F), cx + torsoW, y + (int) (h * 0.58F), line);
        // 双臂
        int armY = y + (int) (h * 0.22F);
        g.fill(cx - torsoW - 6, armY, cx - torsoW, armY + (int) (h * 0.28F), line);
        g.fill(cx + torsoW, armY, cx + torsoW + 6, armY + (int) (h * 0.28F), line);
        // 双腿
        int legY = y + (int) (h * 0.58F);
        g.fill(cx - torsoW + 1, legY, cx - 2, y + (int) (h * 0.86F), line);
        g.fill(cx + 2, legY, cx + torsoW - 1, y + (int) (h * 0.86F), line);
    }

    /**
     * 画一个部位的槽位点:已占用实心、空位空心。
     *
     * @return 该组点的整体命中矩形 {x, y, w, h}
     */
    private static int[] drawSlotDots(GuiGraphics g, int cx, int cy, int used, int cap, boolean highlight) {
        int shown = Math.max(cap, used);
        int totalW = shown * DOT + Math.max(0, shown - 1) * DOT_GAP;
        int sx = cx - totalW / 2;
        for (int i = 0; i < shown; i++) {
            int dx = sx + i * (DOT + DOT_GAP);
            int color = i < used ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE_SOFT;
            if (i < used) {
                g.fill(dx, cy, dx + DOT, cy + DOT, color);
            } else {
                // 空位画成框而不是实心:一眼区分"占了"与"还能装"。
                g.fill(dx, cy, dx + DOT, cy + 1, color);
                g.fill(dx, cy + DOT - 1, dx + DOT, cy + DOT, color);
                g.fill(dx, cy, dx + 1, cy + DOT, color);
                g.fill(dx + DOT - 1, cy, dx + DOT, cy + DOT, color);
            }
        }
        if (highlight) {
            g.fill(sx - 2, cy - 2, sx + totalW + 2, cy - 1, ArsenalScreenStyle.OK);
            g.fill(sx - 2, cy + DOT + 1, sx + totalW + 2, cy + DOT + 2, ArsenalScreenStyle.OK);
        }
        return new int[]{sx, cy, totalW, DOT};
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
