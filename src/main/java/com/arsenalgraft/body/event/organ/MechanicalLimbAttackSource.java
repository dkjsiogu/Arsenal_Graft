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
 * The mechanical limb sourcing an ATTACK event. Contract gate: an installed actuator that outputs
 * {@code secondary_attack} (mechanical arm, combat intelligence, heterograft combat). Seeds the
 * same request signals the old {@code recordAttackRequest} glue wrote, but only when the contract
 * is present — pull the arm's actuator contract and the event is no longer sourced.
 */
public final class MechanicalLimbAttackSource implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.ATTACK;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SECONDARY_ATTACK);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        double count = Math.max(1, event.magnitude());
        context.network().setState(BodySignal.FREE_LIMB, count, "combat_intelligence", null);
        context.network().pulse(BodySignal.ATTACK_REQUEST, count, "combat_intelligence", event.subject());
    }
}
