package com.arsenalgraft.client.gui.panel;

import java.util.ArrayList;
import java.util.List;

/**
 * 横排页签的换行排布。
 *
 * <p>改造库的路线筛选有八个页签(全部 + 七条路线),而库区只有 206px 宽。第一版直接横着排、
 * 排满就 {@code break}——后面几条路线<b>根本画不出来</b>,玩家无从知道它们存在,
 * 更点不到。截断不是布局,是丢功能。</p>
 *
 * <p>这里换成换行:放不下就起一行,高度按<b>实际行数</b>算回给调用方,网格从页签块下面开始。
 * 之所以要算而不是写死"一行"或"两行":中文短名(机械/法术/…)一行就够,英文
 * (Mechanical/Heterograft/…)必然要两行——同一份代码要在两种语言下都不截断,
 * 唯一的办法是量完再决定占多高。</p>
 *
 * <p>纯几何,不碰渲染:这样它能在无 GL 环境里被测试直接调用。</p>
 */
public final class RouteTabStrip {

    /** 一个页签的位置。{@code index} 是调用方传入宽度数组里的下标。 */
    public record Box(int index, int x, int y, int w) {
    }

    /** 排布结果。{@code height} 已含行间距,调用方直接拿它往下推内容。 */
    public record Layout(List<Box> boxes, int rows, int height) {
    }

    private RouteTabStrip() {
    }

    /**
     * 把一串页签排进 {@code availW} 宽的区域。
     *
     * @param widths 每个页签的期望宽度(含内边距)
     * @param availW 可用宽度
     * @param tabH   页签高
     * @param gapX   同行页签间距
     * @param gapY   行间距
     */
    public static Layout layout(int[] widths, int availW, int tabH, int gapX, int gapY) {
        List<Box> boxes = new ArrayList<>(widths.length);
        int usableW = Math.max(1, availW);
        int cursorX = 0;
        int row = 0;
        for (int i = 0; i < widths.length; i++) {
            // 单个页签比整行还宽时压到行宽:宁可让文字被裁,也不能让它探到区域外面去。
            int w = Math.min(Math.max(1, widths[i]), usableW);
            if (cursorX > 0 && cursorX + w > usableW) {
                row++;
                cursorX = 0;
            }
            boxes.add(new Box(i, cursorX, row * (tabH + gapY), w));
            cursorX += w + gapX;
        }
        int rows = widths.length == 0 ? 0 : row + 1;
        int height = rows == 0 ? 0 : rows * tabH + (rows - 1) * gapY;
        return new Layout(List.copyOf(boxes), rows, height);
    }
}
