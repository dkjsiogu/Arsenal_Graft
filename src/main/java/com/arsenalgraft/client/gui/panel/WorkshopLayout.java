package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;

/**
 * 工坊面板的分区几何。
 *
 * <p>抽出来是因为第一版把它算错了:{@code render} 按"详情高 46"切出库区,而
 * {@code renderDetail} 内部又自己算了一遍 {@code h - BUTTON_H - 4}(=146)。两个数字
 * 谁也不知道谁,结果详情底板从 y+120 一直画到 y+266——比终端窗口底还低 74px,
 * 盖住了页脚分隔线和外面的世界。</p>
 *
 * <p>同一个矩形被两处独立算出来,迟早对不上。所以这里是<b>唯一</b>的一份:渲染、
 * 按钮定位、验收测试都从这里取,不再各算各的。</p>
 *
 * <p>纵向预算(内容区 h≈166):库区 → 详情卡片(52) → 动作按钮行(16),
 * 中间各留 4px。详情固定高、库区吃剩下的——因为详情的内容条数是固定的,
 * 而库区能多显示一行图标就是实打实的浏览效率。</p>
 */
public final class WorkshopLayout {

    /** 躯体图列宽。够放下人形与最宽的一排槽位点(INTERNAL 10 个)。 */
    public static final int BODY_W = 132;
    /** 左右两列之间的缝隙。 */
    public static final int GAP = 6;
    /** 详情卡片高度:图标行 + 槽位行 + 负载行 + 材料行。 */
    public static final int DETAIL_H = 74;
    /** 分区之间的缝隙。 */
    public static final int SECTION_GAP = 4;

    private WorkshopLayout() {
    }

    public static int libX(int x) {
        return x + BODY_W + GAP;
    }

    public static int libW(int w) {
        return w - BODY_W - GAP;
    }

    /** 动作按钮行的 Y(安装/启用/卸载)。 */
    public static int actionRowY(int y, int h) {
        return y + h - ArsenalScreenStyle.BUTTON_H;
    }

    /** 详情卡片顶边。 */
    public static int detailY(int y, int h) {
        return actionRowY(y, h) - SECTION_GAP - DETAIL_H;
    }

    /** 详情卡片底边(必须 ≤ 动作按钮行顶边)。 */
    public static int detailBottom(int y, int h) {
        return detailY(y, h) + DETAIL_H;
    }

    /** 库区高度:从内容区顶到详情卡片之间。 */
    public static int libraryH(int y, int h) {
        return detailY(y, h) - SECTION_GAP - y;
    }

    /**
     * 躯体图高度:标题下方起算,一直用到内容区底部。
     *
     * <p>原来是 {@code h - 44},底下空出 28px 无用的留白——左侧内框看起来像没画完。
     * 人形与六组槽位点按这份高度重排(见 {@code BodySilhouette} 的落位表),
     * 高度不够时点阵会自己往上收,不会探出内框。</p>
     */
    public static int bodyH(int h) {
        return h - 16;
    }
}
