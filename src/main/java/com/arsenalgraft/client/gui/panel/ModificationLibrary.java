package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ModificationIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 改造库:搜索 + 路线筛选 + 图标网格。
 *
 * <p>取代原来的纯文字列表。130 个改造用列表浏览需要不停滚动、逐行读名字,
 * 实机反馈"器官配置效率实在太低下"指的就是这个。网格让一屏能看到二十多件,
 * 搜索与筛选把"找某一件"从滚动变成输入。</p>
 *
 * <p>筛选条件是<b>叠加</b>的:搜索词 ∧ 路线 ∧ 槽位。槽位筛选由左侧躯体图点击驱动——
 * 点身体的某个部位,右边只剩装得进那儿的改造。这是"左边选位置、右边选东西"的核心联动。</p>
 */
public final class ModificationLibrary {

    /** 图标格边长(含内边距)。 */
    public static final int CELL = 20;
    private static final int SEARCH_H = 12;
    private static final int FILTER_H = 12;

    private String query = "";
    @Nullable
    private BodyRoute routeFilter;
    @Nullable
    private SlotType slotFilter;
    private int scroll;

    private final List<TemplateSummary> visible = new ArrayList<>();
    private final List<int[]> cellBoxes = new ArrayList<>();
    private final List<int[]> routeTabBoxes = new ArrayList<>();
    private int searchBoxY;
    private boolean searchFocused;

    public String query() {
        return query;
    }

    public void setSlotFilter(@Nullable SlotType slot) {
        // 再点一次同一个部位 = 取消筛选,避免用户被困在某个部位里出不来。
        this.slotFilter = slot == this.slotFilter ? null : slot;
        this.scroll = 0;
    }

    @Nullable
    public SlotType slotFilter() {
        return slotFilter;
    }

    public boolean searchFocused() {
        return searchFocused;
    }

    /** 键盘输入:只在搜索框聚焦时吃字符。 */
    public boolean charTyped(char ch) {
        if (!searchFocused) {
            return false;
        }
        query += ch;
        scroll = 0;
        return true;
    }

    public boolean backspace() {
        if (!searchFocused || query.isEmpty()) {
            return false;
        }
        query = query.substring(0, query.length() - 1);
        scroll = 0;
        return true;
    }

    /**
     * 画整个库区。
     *
     * @param selectedId 当前选中的改造,用于高亮
     * @return 本次渲染出的可见条目(供点击命中时索引)
     */
    public List<TemplateSummary> render(GuiGraphics g, int x, int y, int w, int h,
                                        @Nullable ResourceLocation selectedId) {
        Font font = Minecraft.getInstance().font;
        cellBoxes.clear();
        routeTabBoxes.clear();

        // ── 搜索框 ──
        searchBoxY = y;
        g.fill(x, y, x + w, y + SEARCH_H, ArsenalScreenStyle.ROW_BG);
        String shown = query.isEmpty()
                ? Component.translatable("gui.arsenalgraft.library_search").getString()
                : query + (searchFocused ? "_" : "");
        g.drawString(font, shown, x + 4, y + 2,
                query.isEmpty() ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.TEXT, false);

        // ── 路线筛选 ──
        int fy = y + SEARCH_H + 3;
        int tabX = x;
        tabX = drawRouteTab(g, tabX, fy, null, Component.translatable("gui.arsenalgraft.route_all"));
        for (BodyRoute route : BodyRoute.values()) {
            tabX = drawRouteTab(g, tabX, fy, route,
                    Component.translatable("body_route.arsenalgraft." + route.id()));
            if (tabX > x + w - 24) {
                break;
            }
        }

        // ── 网格 ──
        int gridY = fy + FILTER_H + 3;
        int gridH = h - (gridY - y);
        int cols = Math.max(1, w / CELL);
        rebuildVisible();
        int rows = (visible.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, rows * CELL - gridH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        g.enableScissor(x, gridY, x + w, gridY + gridH);
        for (int i = 0; i < visible.size(); i++) {
            int r = i / cols;
            int c = i % cols;
            int cxp = x + c * CELL;
            int cyp = gridY + r * CELL - scroll;
            if (cyp + CELL < gridY || cyp > gridY + gridH) {
                cellBoxes.add(null);
                continue;
            }
            TemplateSummary s = visible.get(i);
            boolean sel = s.id().equals(selectedId);
            g.fill(cxp, cyp, cxp + CELL - 2, cyp + CELL - 2,
                    sel ? ArsenalScreenStyle.SURFACE : ArsenalScreenStyle.ROW_BG);
            if (!ModificationIcons.draw(g, s.id(), cxp + 2, cyp + 2, ModificationIcons.SIZE)) {
                // 没图标时退回名字首字,总比空格子强。
                g.drawString(font, s.name().substring(0, Math.min(1, s.name().length())),
                        cxp + 6, cyp + 5, ArsenalScreenStyle.TEXT, false);
            }
            cellBoxes.add(new int[]{cxp, cyp, CELL - 2, CELL - 2});
        }
        g.disableScissor();

        if (visible.isEmpty()) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.library_empty"),
                    x + 4, gridY + 4, ArsenalScreenStyle.TEXT_DIM, false);
        }
        return visible;
    }

    private int drawRouteTab(GuiGraphics g, int x, int y, @Nullable BodyRoute route, Component label) {
        Font font = Minecraft.getInstance().font;
        int w = font.width(label) + 6;
        boolean active = route == routeFilter;
        g.fill(x, y, x + w, y + FILTER_H, active ? ArsenalScreenStyle.SURFACE : ArsenalScreenStyle.ROW_BG);
        g.drawString(font, label, x + 3, y + 2,
                active ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
        routeTabBoxes.add(new int[]{x, y, w, FILTER_H, route == null ? -1 : route.ordinal()});
        return x + w + 2;
    }

    /** 三个筛选条件叠加:搜索词 ∧ 路线 ∧ 槽位。 */
    private void rebuildVisible() {
        visible.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (TemplateSummary s : ClientModificationCatalog.all()) {
            if (slotFilter != null && s.slot() != slotFilter) {
                continue;
            }
            if (routeFilter != null && s.bodyProfile().route() != routeFilter) {
                continue;
            }
            if (!q.isEmpty()
                    && !s.name().toLowerCase(Locale.ROOT).contains(q)
                    && !s.id().getPath().contains(q)) {
                continue;
            }
            visible.add(s);
        }
    }

    /** 返回被点中的改造;没点中返回 null。同时处理搜索框聚焦与路线切换。 */
    @Nullable
    public TemplateSummary mouseClicked(double mx, double my, int x, int w) {
        searchFocused = my >= searchBoxY && my <= searchBoxY + SEARCH_H && mx >= x && mx <= x + w;
        for (int[] box : routeTabBoxes) {
            if (mx >= box[0] && mx <= box[0] + box[2] && my >= box[1] && my <= box[1] + box[3]) {
                BodyRoute picked = box[4] < 0 ? null : BodyRoute.values()[box[4]];
                routeFilter = picked == routeFilter ? null : picked;
                scroll = 0;
                return null;
            }
        }
        for (int i = 0; i < cellBoxes.size() && i < visible.size(); i++) {
            int[] b = cellBoxes.get(i);
            if (b != null && mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                return visible.get(i);
            }
        }
        return null;
    }

    public void scroll(double delta) {
        scroll = Math.max(0, scroll - (int) (delta * CELL));
    }
}
