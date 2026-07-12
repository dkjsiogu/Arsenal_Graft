package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * The kinetic reservoir's DEFEND reactor: stores this event's absorbed impact ({@code event.bonus()},
 * written by the parry modifier) into {@code stored_impact}, to be spent by the next mechanical
 * attack. Contract-gated on an installed reservoir. This is the parry -> reservoir -> attack bridge,
 * now entirely on the event buses. Uses the event's own bonus rather than rescanning network pulses,
 * so a second hit in the same tick cannot double-store the first hit's absorption.
 */
public final class KineticStoreReactor implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.DEFEND;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.bonus() > 0.0
                && PlayerBodySignalRuntime.hasActiveSignalContract(context.profiles(),
                BodySignal.IMPACT_ABSORBED, BodySignal.STORED_IMPACT);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        PlayerBodySignalRuntime.storeAbsorbedImpact(context.network(), context.profiles(),
                event.bonus(), event.subject());
    }
}
