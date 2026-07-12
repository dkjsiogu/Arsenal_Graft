package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * Sources a DEFEND event by recording the incoming threat pulse (incoming_attack / incoming_projectile).
 * The body always senses incoming damage, so this matches unconditionally — the parry/store organs
 * downstream are the contract-gated ones.
 */
public final class IncomingThreatSource implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.DEFEND;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0;
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        BodySignal incoming = event.hasFlag(BodyEventFlag.PROJECTILE)
                ? BodySignal.INCOMING_PROJECTILE : BodySignal.INCOMING_ATTACK;
        PlayerBodySignalRuntime.recordIncomingThreat(context.network(), incoming, event.magnitude(), event.subject());
    }
}
