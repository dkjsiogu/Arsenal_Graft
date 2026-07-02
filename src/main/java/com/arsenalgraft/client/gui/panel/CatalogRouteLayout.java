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
