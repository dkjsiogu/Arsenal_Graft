package com.arsenalgraft.client.hud;

import net.minecraft.util.Mth;

/**
 * HUD 的单一布局真源。
 *
 * <p>设计目标（玩家反馈“左边状态栏挡视野”）：把常驻信息全部压到画面**下缘两个角**，
 * 中间和上半屏留给世界与准星。四条约定：</p>
 * <ol>
 *   <li>生命/护甲条占住原版红心的那一行，与快捷栏同宽同轴；</li>
 *   <li>左侧改造面板贴左下，宽度随可用空间收缩，永不为了“塞得下”往上跳到屏幕中间；</li>
 *   <li>右侧状态（武器/基因/镇守）从下往上叠，底边固定在生命条上方 10px，互不重叠；</li>
 *   <li>所有面板都有 8px 安全边，窄屏优先缩宽度，不缩间距。</li>
 * </ol>
 */
public final class HudLayout {

    /** 屏幕四边的统一安全边。 */
    public static final int MARGIN = 8;
    /** 右侧状态块之间的缝隙。 */
    public static final int GAP = 4;
    /** 右侧状态块的统一宽度（窄屏不缩，靠垂直分层避开生命条）。 */
    public static final int RIGHT_W = 148;
    /** 右侧状态块最低一块的底边：让开动作栏文本（原版动作栏在 H-72…H-54）。 */
    public static final int RAIL_BOTTOM = 76;
    /** 单块武器/基因面板的高度。 */
    public static final int RAIL_PANEL_H = 44;
    /** 镇守面板高度。 */
    public static final int RIFT_PANEL_H = 68;

    /** 一整块“体征板”：生命 / 饥饿 / 护甲三段，比快捷栏略宽。 */
    public static final int VITALS_W = 198;
    public static final int HEALTH_W = 84;
    public static final int HUNGER_W = 84;
    public static final int ARMOR_W = 18;
    /** 板高含 4px 边框；内部两条 12px 仪表。 */
    public static final int VITALS_H = 22;
    /** 板上沿距屏幕底部的距离：底边 H-30，和经验条 H-29 留 1px。 */
    public static final int VITALS_TOP = 53;
    /** 生命层需要让出的高度（给红心层之后的护甲/效果层定位用）。 */
    public static final int VITALS_ROW_HEIGHT = 14;

    /** 左侧改造面板的高度与默认/最小宽度。 */
    public static final int LEFT_H = 34;
    public static final int LEFT_W = 144;
    public static final int LEFT_MIN_W = 120;

    private HudLayout() {
    }

    public static int vitalsX(int screenW) {
        return screenW / 2 - VITALS_W / 2;
    }

    public static int healthX(int screenW) {
        return vitalsX(screenW) + 5;
    }

    public static int vitalsY(int screenH) {
        return screenH - VITALS_TOP;
    }

    public static int hungerX(int screenW) {
        return healthX(screenW) + HEALTH_W + 1;
    }

    public static int armorX(int screenW) {
        return hungerX(screenW) + HUNGER_W + 1;
    }

    /** 左侧面板宽度：不越过快捷栏左缘，也不小于最小可读宽度。 */
    public static int leftWidth(int screenW) {
        int available = screenW / 2 - 91 - MARGIN * 2 - 2;
        return Mth.clamp(available, LEFT_MIN_W, LEFT_W);
    }

    public static boolean leftVisible(int screenW) {
        return screenW / 2 - 91 - MARGIN * 2 - 2 >= LEFT_MIN_W;
    }

    public static int leftX() {
        return MARGIN;
    }

    public static int leftY(int screenH) {
        return screenH - LEFT_H - MARGIN;
    }

    public static int rightX(int screenW) {
        return screenW - RIGHT_W - MARGIN;
    }

    public static int railBottom(int screenH) {
        return screenH - RAIL_BOTTOM;
    }

    /** 从下往上第 index 块武器/基因面板的 y（index=0 是最低一块）。 */
    public static int railSlotY(int screenH, int index, int height) {
        return railBottom(screenH) - (index + 1) * height - index * GAP;
    }

    /** 武器面板整体占用高度（含缝隙）。 */
    public static int rangedStackHeight(int count) {
        return count <= 0 ? 0 : count * RAIL_PANEL_H + (count - 1) * GAP;
    }

    /** 基因面板在武器栈上方。 */
    public static int geneticY(int screenH, int weaponCount) {
        int below = rangedStackHeight(weaponCount);
        int offset = below > 0 ? below + GAP : 0;
        return railBottom(screenH) - offset - RAIL_PANEL_H;
    }

    /** 镇守面板在基因/武器栈上方。 */
    public static int riftY(int screenH, int weaponCount, boolean geneticPresent) {
        int below = rangedStackHeight(weaponCount);
        int offset = below > 0 ? below + GAP : 0;
        if (geneticPresent) {
            offset += RAIL_PANEL_H + GAP;
        }
        return railBottom(screenH) - offset - RIFT_PANEL_H;
    }

    /** 左侧面板是否与生命条/快捷栏冲突（供布局验收直接断言）。 */
    public static boolean overlapsVitals(int screenW, int screenH) {
        if (!leftVisible(screenW)) {
            return false;
        }
        int lx = leftX();
        int ly = leftY(screenH);
        int lw = leftWidth(screenW);
        int vx = vitalsX(screenW);
        int vy = vitalsY(screenH);
        return lx < vx + VITALS_W && lx + lw > vx
                && ly < vy + VITALS_H && ly + LEFT_H > vy;
    }
}
