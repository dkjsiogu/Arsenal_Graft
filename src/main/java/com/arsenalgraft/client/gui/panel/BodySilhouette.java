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
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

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
    private static final int DOT_GAP = 3;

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
     * 躯体图上画得出槽位点的部位。
     *
     * <p>{@code UNIVERSAL} 不在其中:它不对应身体的任何具体位置,画到哪儿都是错的。
     * 点击筛选自然也筛不到它——通用槽的改造要靠搜索或路线页签找。</p>
     */
    public static Set<SlotType> renderedSlots() {
        EnumSet<SlotType> slots = EnumSet.copyOf(ANCHORS.keySet());
        slots.add(SlotType.INTERNAL);
        return slots;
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

        for (SlotType slot : ANCHORS.keySet()) {
            int[] at = anchor(slot, x, y, w, h);
            int used = data.slotUsage(slot);
            int cap = data.effectiveSlotCapacity(slot);
            drawSlotDots(g, at[0], at[1], used, cap, slot == selectedSlot);
            hitboxes.put(slot, dotsBox(at[0], at[1], used, cap));
        }

        // INTERNAL 单独一条:容量 10,挤进人形只会糊成一团。
        int[] at = anchor(SlotType.INTERNAL, x, y, w, h);
        int used = data.slotUsage(SlotType.INTERNAL);
        int cap = data.effectiveSlotCapacity(SlotType.INTERNAL);
        drawSlotDots(g, at[0], at[1], used, cap, SlotType.INTERNAL == selectedSlot);
        hitboxes.put(SlotType.INTERNAL, dotsBox(at[0], at[1], used, cap));
        g.drawString(Minecraft.getInstance().font,
                Component.translatable("gui.arsenalgraft.slot_internal"),
                x + 2, at[1] - 10, ArsenalScreenStyle.TEXT_DIM, false);
        return hitboxes;
    }

    /**
     * 某部位槽位点组的中心锚点 {cx, cy}。
     *
     * <p>纯几何,和渲染<b>共用同一份算式</b>:点击筛选那条联动没法靠截图验证
     * (静态图看不出点了会怎样),只能靠测试把"渲染出来的框"和"点得到的框"钉成同一个。
     * 如果测试自己再算一遍坐标,那验证的只是"我算得和我算得一样"。</p>
     */
    public static int[] anchor(SlotType slot, int x, int y, int w, int h) {
        if (slot == SlotType.INTERNAL) {
            return new int[]{x + w / 2, y + h - DOT - 2};
        }
        Anchor a = ANCHORS.get(slot);
        if (a == null) {
            return new int[]{x + w / 2, y + h / 2};
        }
        return new int[]{x + (int) (w * a.fx()), y + (int) (h * a.fy())};
    }

    /** 一组槽位点的命中框 {x, y, w, h}。 */
    public static int[] dotsBox(int cx, int cy, int used, int cap) {
        int shown = Math.max(cap, used);
        int totalW = shown * DOT + Math.max(0, shown - 1) * DOT_GAP;
        return new int[]{cx - totalW / 2, cy, totalW, DOT};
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
        // 人形用内容面底色 + 1px 淡青描边,比槽位点稍暗,保证"剪影是背景、点是前景"。
        int line = 0xFF233340;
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
     */
    private static void drawSlotDots(GuiGraphics g, int cx, int cy, int used, int cap, boolean highlight) {
        int shown = Math.max(cap, used);
        int[] box = dotsBox(cx, cy, used, cap);
        int sx = box[0];
        int totalW = box[2];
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
