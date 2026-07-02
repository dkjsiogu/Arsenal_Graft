package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;

import java.util.List;

public final class BodyRouteGuide {
    public static final List<BodyStage> GOAL_STAGES = List.of(
            BodyStage.EARLY,
            BodyStage.MID,
            BodyStage.LATE,
            BodyStage.ENDGAME
    );

    private BodyRouteGuide() {
    }

    public static boolean hasGoals(BodyRoute route) {
        return route != BodyRoute.GENERAL;
    }

    public static String goalKey(BodyRoute route, BodyStage stage) {
        return "body_route_goal.arsenalgraft." + route.id() + "." + stage.id();
    }

    public static String acquisitionKey(BodyRoute route, BodyStage stage) {
        return "body_route_acquisition.arsenalgraft." + route.id() + "." + stage.id();
    }
}
