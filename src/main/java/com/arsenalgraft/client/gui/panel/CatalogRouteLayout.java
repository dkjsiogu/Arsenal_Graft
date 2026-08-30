package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

final class CatalogRouteLayout {
    private CatalogRouteLayout() {
    }

    static List<Row> buildRows(List<TemplateSummary> summaries) {
        List<Row> rows = new java.util.ArrayList<>();
        for (BodyRoute route : BodyRoute.values()) {
            boolean wroteRoute = false;
            for (BodyStage stage : BodyStage.values()) {
                List<TemplateSummary> entries = summaries.stream()
                        .filter(summary -> summary.bodyProfile().route() == route)
                        .filter(summary -> summary.bodyProfile().stage() == stage)
                        .sorted(Comparator.comparing(TemplateSummary::name))
                        .toList();
                if (entries.isEmpty()) {
                    continue;
                }
                if (!wroteRoute) {
                    rows.add(Row.route(route));
                    wroteRoute = true;
                }
                rows.add(Row.stage(stage));
                entries.forEach(summary -> rows.add(Row.entry(summary)));
            }
        }
        return rows;
    }

    /**
     * 按"路线 → 阶段 → 名称"摊平成条目序列(去掉分组标题行)。
     *
     * <p>图标网格画不了标题行,但<b>顺序</b>照旧有意义:同一路线的改造在网格里连成一片,
     * 早期的排在前面。按目录原始顺序铺格子就是一盘散沙——七条路线互相穿插,
     * 玩家没法靠位置记住任何东西。</p>
     */
    static List<TemplateSummary> ordered(List<TemplateSummary> summaries) {
        List<TemplateSummary> flat = new java.util.ArrayList<>(summaries.size());
        for (Row row : buildRows(summaries)) {
            if (row.summary() != null) {
                flat.add(row.summary());
            }
        }
        return flat;
    }

    record Row(@Nullable BodyRoute route, @Nullable BodyStage stage, @Nullable TemplateSummary summary) {
        static Row route(BodyRoute route) {
            return new Row(route, null, null);
        }

        static Row stage(BodyStage stage) {
            return new Row(null, stage, null);
        }

        static Row entry(TemplateSummary summary) {
            return new Row(null, null, summary);
        }
    }
}
