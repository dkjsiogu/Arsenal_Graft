package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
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
import java.util.function.Predicate;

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

    public enum ScopeFilter {
        ALL("gui.arsenalgraft.scope_all"),
        EARLY("gui.arsenalgraft.scope_early"),
        CRAFTABLE("gui.arsenalgraft.scope_craftable"),
        INSTALLED("gui.arsenalgraft.scope_installed");

        public final String key;
        ScopeFilter(String key) { this.key = key; }
    }

    public static final int CELL = 20;
    private static final int NAMED_COLUMNS = 3;
    private static final int NAMED_LIMIT = 30;
    private static final int SEARCH_H = 14;
    private static final int FILTER_H = 12;
    private static final int TAB_GAP_X = 2;
    private static final int TAB_GAP_Y = 2;
    private static final int SECTION_GAP = 3;

    private String query = "";
    private ScopeFilter scopeFilter = ScopeFilter.ALL;
    @Nullable
    private BodyRoute routeFilter;
    @Nullable
    private SlotType slotFilter;
    private int scroll;

    private final List<TemplateSummary> visible = new ArrayList<>();
    private final List<int[]> cellBoxes = new ArrayList<>();
    private final List<int[]> routeTabBoxes = new ArrayList<>();
    private final List<int[]> scopeTabBoxes = new ArrayList<>();
    private int searchBoxY;
    private int searchBoxX;
    private int searchBoxW;
    private boolean searchFocused;
    @Nullable
    private TemplateSummary hovered;

    public void setScopeFilter(ScopeFilter scope) {
        this.scopeFilter = scope == null ? ScopeFilter.ALL : scope;
        this.scroll = 0;
    }

    public ScopeFilter scopeFilter() {
        return scopeFilter;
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

    /** 上一帧鼠标悬停在哪个格子上;长文详情走 tooltip,不占版面。 */
    @Nullable
    public TemplateSummary hovered() {
        return hovered;
    }

    /** 当前筛选后剩几件(验收脚本据此判断点击是否真的改了筛选)。 */
    public int visibleCount() {
        return visible.size();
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
     * @param source     条目来源,已按"路线 → 阶段"排好序(见 {@link CatalogRouteLayout#ordered})。
     *                   由调用方按目录版本缓存,库这边只负责筛与画。
     * @param selectedId 当前选中的改造,用于高亮
     * @param installed  该改造是否已装在身上;已装的格子打角标,否则玩家分不清"有没有装过"
     * @return 本次渲染出的可见条目(供点击命中时索引)
     */
    public List<TemplateSummary> render(GuiGraphics g, int x, int y, int w, int h,
                                        List<TemplateSummary> source,
                                        @Nullable ResourceLocation selectedId,
                                        Predicate<ResourceLocation> installed,
                                        Predicate<TemplateSummary> craftable,
                                        int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        cellBoxes.clear();
        hovered = null;

        int scopeTotalW = drawScopePills(g, font, x, y, w, mouseX, mouseY);
        int searchW = Math.max(60, w - scopeTotalW - 4);
        searchBoxY = y;
        searchBoxX = x;
        searchBoxW = searchW;
        g.fill(x, y, x + searchW, y + SEARCH_H, ArsenalScreenStyle.BG_CONTENT);
        ArsenalScreenStyle.border1px(g, x, y, searchW, SEARCH_H,
                searchFocused ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE);
        String shown = query.isEmpty()
                ? Component.translatable("gui.arsenalgraft.library_search").getString()
                : query + (searchFocused ? "_" : "");
        g.drawString(font, font.plainSubstrByWidth(shown, Math.max(8, searchW - 8)), x + 4, y + 3,
                query.isEmpty() ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.TEXT, false);

        int fy = y + SEARCH_H + SECTION_GAP;
        int tabsH = drawRouteTabs(g, font, x, fy, w, mouseX, mouseY);

        int gridY = fy + tabsH + SECTION_GAP;
        int gridH = Math.max(0, h - (gridY - y));
        int scrollReserve = 4;
        rebuildVisible(source, installed, craftable);
        boolean named = visible.size() <= NAMED_LIMIT;
        int cols = named ? NAMED_COLUMNS : Math.max(1, (w - scrollReserve) / CELL);
        int stride = named ? (w - scrollReserve) / NAMED_COLUMNS : CELL;
        int rows = (visible.size() + cols - 1) / cols;
        int contentH = rows * CELL;
        int maxScroll = Math.max(0, contentH - gridH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        g.enableScissor(x, gridY, x + w - scrollReserve, gridY + gridH);
        for (int i = 0; i < visible.size(); i++) {
            int r = i / cols;
            int c = i % cols;
            int cxp = x + c * stride;
            int cyp = gridY + r * CELL - scroll;
            if (cyp + CELL < gridY || cyp > gridY + gridH) {
                cellBoxes.add(null);
                continue;
            }
            TemplateSummary s = visible.get(i);
            boolean sel = s.id().equals(selectedId);
            boolean isInst = installed.test(s.id());
            boolean isCraft = !isInst && craftable.test(s);
            int cellW = stride - 2;
            int cellH = CELL - 2;
            int cellBg = sel ? 0xFF19323B
                    : isInst ? 0xFF122320
                    : isCraft ? 0xFF152028
                              : 0xFF0A1014;
            g.fill(cxp, cyp, cxp + cellW, cyp + cellH, cellBg);
            boolean hoverCell = mouseX >= cxp && mouseX < cxp + cellW
                    && mouseY >= cyp && mouseY < cyp + cellH;
            if (hoverCell) {
                g.fill(cxp, cyp, cxp + cellW, cyp + cellH, 0x456CD0DE);
            }
            int border = sel ? ArsenalScreenStyle.ACCENT
                    : hoverCell ? ArsenalScreenStyle.COPPER
                    : isInst ? 0xFF3A7860
                    : isCraft ? ArsenalScreenStyle.LINE_SOFT
                              : ArsenalScreenStyle.LINE;
            ArsenalScreenStyle.border1px(g, cxp, cyp, cellW, cellH, border);
            if (sel) {
                g.fill(cxp, cyp, cxp + 2, cyp + cellH, ArsenalScreenStyle.ACCENT);
            } else if (isCraft) {
                g.fill(cxp + 2, cyp + cellH - 2, cxp + cellW - 2, cyp + cellH - 1, ArsenalScreenStyle.COPPER);
            }
            if (!ModificationIcons.draw(g, s.id(), cxp + 1, cyp + 1, ModificationIcons.SIZE)) {
                g.drawString(font, s.name().substring(0, Math.min(1, s.name().length())),
                        cxp + 6, cyp + 5, ArsenalScreenStyle.TEXT, false);
            }
            if (named) {
                g.drawString(font, font.plainSubstrByWidth(s.name(), cellW - ModificationIcons.SIZE - 10),
                        cxp + ModificationIcons.SIZE + 4, cyp + 5,
                        sel ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
            }
            if (isInst) {
                g.fill(cxp + cellW - 5, cyp + 1, cxp + cellW - 1, cyp + 5, 0xFF0A1814);
                g.fill(cxp + cellW - 4, cyp + 2, cxp + cellW - 2, cyp + 4, ArsenalScreenStyle.OK);
            }
            if (hoverCell) {
                hovered = s;
            }
            cellBoxes.add(new int[]{cxp, cyp, cellW, cellH});
        }
        g.disableScissor();
        ArsenalScreenStyle.drawScrollbar(g, x + w - 2, gridY, gridH, scroll, contentH);

        if (visible.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, x, gridY, w - scrollReserve, gridH,
                    Component.translatable("gui.arsenalgraft.library_empty").getString(),
                    Component.translatable("gui.arsenalgraft.library_empty_hint").getString());
        }
        return visible;
    }

    private int drawScopePills(GuiGraphics g, Font font, int x, int y, int w, int mouseX, int mouseY) {
        scopeTabBoxes.clear();
        ScopeFilter[] scopes = ScopeFilter.values();
        Component[] labels = new Component[scopes.length];
        int[] widths = new int[scopes.length];
        int total = 0;
        for (int i = 0; i < scopes.length; i++) {
            labels[i] = Component.translatable(scopes[i].key);
            widths[i] = font.width(labels[i]) + 8;
            total += widths[i] + (i > 0 ? 2 : 0);
        }
        int cx = x + w - total;
        for (int i = 0; i < scopes.length; i++) {
            int pw = widths[i];
            boolean active = scopes[i] == scopeFilter;
            boolean hov = mouseX >= cx && mouseX < cx + pw && mouseY >= y && mouseY < y + SEARCH_H;
            int accent = scopes[i] == ScopeFilter.CRAFTABLE ? ArsenalScreenStyle.COPPER
                    : scopes[i] == ScopeFilter.INSTALLED ? ArsenalScreenStyle.OK
                                                         : ArsenalScreenStyle.ACCENT;
            ArsenalScreenStyle.drawPill(g, cx, y, pw, SEARCH_H, active, hov, accent);
            g.drawString(font, labels[i], cx + 4, y + 3,
                    active ? ArsenalScreenStyle.TEXT : hov ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.TEXT_FAINT,
                    false);
            scopeTabBoxes.add(new int[]{cx, y, pw, SEARCH_H, scopes[i].ordinal()});
            cx += pw + 2;
        }
        return total;
    }

    private int drawRouteTabs(GuiGraphics g, Font font, int x, int y, int w, int mouseX, int mouseY) {
        routeTabBoxes.clear();
        BodyRoute[] routes = BodyRoute.values();
        Component[] labels = new Component[routes.length + 1];
        labels[0] = Component.translatable("gui.arsenalgraft.route_all");
        for (int i = 0; i < routes.length; i++) {
            labels[i + 1] = Component.translatable(routes[i].shortTranslationKey());
        }
        int[] widths = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            widths[i] = font.width(labels[i]) + 7;
        }

        RouteTabStrip.Layout layout =
                RouteTabStrip.layout(widths, w, FILTER_H, TAB_GAP_X, TAB_GAP_Y);
        for (RouteTabStrip.Box box : layout.boxes()) {
            int bx = x + box.x();
            int by = y + box.y();
            BodyRoute route = box.index() == 0 ? null : routes[box.index() - 1];
            boolean active = route == routeFilter;
            boolean hov = mouseX >= bx && mouseX < bx + box.w() && mouseY >= by && mouseY < by + FILTER_H;
            int accent = routeAccent(route);
            ArsenalScreenStyle.drawPill(g, bx, by, box.w(), FILTER_H, active, hov, accent);
            if (!active && (route == BodyRoute.MECHANICAL || route == BodyRoute.FLESH || route == BodyRoute.MAGIC)) {
                g.fill(bx + 2, by + FILTER_H - 2, bx + box.w() - 2, by + FILTER_H - 1,
                        (accent & 0x00FFFFFF) | 0x66000000);
            }
            g.drawString(font, labels[box.index()], bx + 3, by + 2,
                    active ? ArsenalScreenStyle.TEXT : hov ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.TEXT_FAINT,
                    false);
            routeTabBoxes.add(new int[]{bx, by, box.w(), FILTER_H, route == null ? -1 : route.ordinal()});
        }
        return layout.height();
    }

    private static int routeAccent(@Nullable BodyRoute route) {
        if (route == null) return ArsenalScreenStyle.ACCENT;
        return switch (route) {
            case MECHANICAL -> ArsenalScreenStyle.ACCENT;
            case FLESH -> 0xFFD06068;
            case MAGIC -> ArsenalScreenStyle.MAGIC_ACCENT;
            default -> ArsenalScreenStyle.COPPER;
        };
    }

    /**
     * 三个筛选条件叠加:搜索词 ∧ 路线 ∧ 槽位。
     *
     * <p>纯函数,不碰渲染:躯体图点击 → 槽位筛选这条联动没法靠截图验证(静态图看不出点击),
     * 只能在这里用测试钉住。</p>
     */
    public static boolean matches(TemplateSummary s, String query,
                                  @Nullable BodyRoute route, @Nullable SlotType slot) {
        if (slot != null && s.slot() != slot) {
            return false;
        }
        if (route != null && s.bodyProfile().route() != route) {
            return false;
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return q.isEmpty()
                || s.name().toLowerCase(Locale.ROOT).contains(q)
                || s.id().getPath().contains(q);
    }

    private void rebuildVisible(List<TemplateSummary> source,
                                Predicate<ResourceLocation> installed,
                                Predicate<TemplateSummary> craftable) {
        visible.clear();
        for (TemplateSummary s : source) {
            if (!matches(s, query, routeFilter, slotFilter)) {
                continue;
            }
            boolean scopeOk = switch (scopeFilter) {
                case ALL -> true;
                case EARLY -> s.bodyProfile().stage() == BodyStage.EARLY;
                case CRAFTABLE -> craftable.test(s) || installed.test(s.id());
                case INSTALLED -> installed.test(s.id());
            };
            if (scopeOk) {
                visible.add(s);
            }
        }
    }

    @Nullable
    public TemplateSummary mouseClicked(double mx, double my, int x, int w) {
        for (int[] box : scopeTabBoxes) {
            if (mx >= box[0] && mx <= box[0] + box[2] && my >= box[1] && my <= box[1] + box[3]) {
                scopeFilter = ScopeFilter.values()[box[4]];
                searchFocused = false;
                scroll = 0;
                return null;
            }
        }
        searchFocused = my >= searchBoxY && my <= searchBoxY + SEARCH_H
                && mx >= searchBoxX && mx <= searchBoxX + searchBoxW;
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

    /**
     * 上一帧真正画出来的、第一个满足条件的格子中心 {x, y};没有返回 null。
     *
     * <p>给实机验收点击用。坐标取自渲染产物而不是脚本重算——重算只能验证
     * "我算得和我算得一样",验不了画出来的格子点不点得到。</p>
     */
    @Nullable
    public int[] cellCenter(Predicate<ResourceLocation> which) {
        for (int i = 0; i < cellBoxes.size() && i < visible.size(); i++) {
            int[] b = cellBoxes.get(i);
            if (b != null && which.test(visible.get(i).id())) {
                return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
            }
        }
        return null;
    }

    /** 搜索框中心 {x, y},同样取自上一帧的渲染位置。 */
    public int[] searchBoxCenter() {
        return new int[]{searchBoxX + searchBoxW / 2, searchBoxY + SEARCH_H / 2};
    }
}
