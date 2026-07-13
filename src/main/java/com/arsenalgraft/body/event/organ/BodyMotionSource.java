package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/** Natural body movement source: meaningful player motion authorises a MOVE event. */
public final class BodyMotionSource implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.MOVE;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.sourceArchetype() == BodySourceArchetype.BODY && event.magnitude() > 0.0D;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        // Movement itself is the source. Modifiers and reactors own all consequences.
    }
}
