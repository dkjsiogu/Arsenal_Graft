package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Entry point for body movement actions dispatched on the MOVE event bus. */
public final class BodyMoveEvents {

    private BodyMoveEvents() {}

    /** Dispatches one resolved movement sample through SOURCE, MODIFIER, and REACTOR organs. */
    @Nonnull
    public static BodyEvent dispatch(@Nonnull BodyContext context, double magnitude,
                                     @Nullable String subject) {
        BodyEvent event = new BodyEvent(BodyEventType.MOVE, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, Math.max(0.0D, magnitude), subject);
        return BodyEventDispatcher.dispatch(context, event);
    }
}
