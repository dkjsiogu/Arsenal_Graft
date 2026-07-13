package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyInertiaSignals;
import com.arsenalgraft.body.event.BodyMoveEvents;

import javax.annotation.Nonnull;

/** SENSE phase sampler that publishes meaningful player motion onto the MOVE event bus. */
public final class MoveEventBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        double magnitude = BodyInertiaSignals.samplePlayer(context.player());
        if (magnitude > 0.0D) {
            BodyMoveEvents.dispatch(context, magnitude, "motion");
        }
    }
}
