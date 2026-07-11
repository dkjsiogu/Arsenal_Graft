package com.arsenalgraft.body.organ;

import javax.annotation.Nonnull;

/** One organ's runtime behavior, executed in a fixed phase of the body tick pipeline. */
public interface OrganBehavior {

    @Nonnull
    BodyTickPhase phase();

    /** Ascending execution order inside the phase; ties keep registration order. */
    default int priority() {
        return 0;
    }

    /** Contract gate — usually a listens/outputs match over the installed profiles. */
    boolean matches(@Nonnull BodyContext context);

    void tick(@Nonnull BodyContext context);
}
