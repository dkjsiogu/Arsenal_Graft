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
 * The mechanical actuator's consequence of an attack: the {@code secondary_attack} pulse plus
 * {@code heat}, scaled by the resolved intensity (base count plus any stored impact spent by a
 * modifier). Reproduces the write half of the old {@code recordSecondaryAttack} glue, contract-gated
 * on an installed actuator that outputs {@code secondary_attack}.
 */
public final class MechanicalHeatReactor implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.ATTACK;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0
                && PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SECONDARY_ATTACK);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        double count = event.magnitude();
        double stored = event.bonus();
        context.network().pulse(BodySignal.SECONDARY_ATTACK, count + stored, "combat_intelligence", event.subject());
        context.network().addDecayingState(BodySignal.HEAT, Math.max(1.0, count * 0.5 + stored * 0.25),
                "combat_intelligence", event.subject());
    }
}
