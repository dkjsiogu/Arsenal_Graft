package com.arsenalgraft.body.event;

import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * One organ's reaction on a body-event bus. Unlike {@link com.arsenalgraft.body.organ.OrganBehavior}
 * (which polls every tick), an event organ only runs when a matching {@link BodyEvent} is
 * dispatched, in the fixed {@code SOURCE → MODIFIER → REACTOR} order of its {@link #role()}.
 *
 * <p>{@link #matches(BodyContext, BodyEvent)} is the contract gate — normally a
 * {@code listens()/outputs()} check over the installed profiles, exactly like the tick pipeline.
 * That gate is what makes the whole action contract-driven: remove the organ's contract and it
 * stops participating.</p>
 */
public interface BodyEventOrgan {

    @Nonnull
    BodyEventType eventType();

    @Nonnull
    BodyEventRole role();

    /** Ascending execution order inside the role; ties keep registration order. */
    default int priority() {
        return 0;
    }

    boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event);

    void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event);
}
