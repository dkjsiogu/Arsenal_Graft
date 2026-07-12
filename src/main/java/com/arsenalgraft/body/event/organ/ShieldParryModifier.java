package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.combat.CombatTuning;

import javax.annotation.Nonnull;

/**
 * The shield arm's DEFEND modifier: parries the incoming threat (parry_request + impact_absorbed)
 * and writes the absorbed amount into the event bonus so the damage handler can subtract it.
 * Reproduces {@code recordReactiveParry} + the handler's absorption budget, contract-gated on an
 * installed shield arm.
 */
public final class ShieldParryModifier implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.DEFEND;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.MODIFIER;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0
                && PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.PARRY_REQUEST);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        boolean projectile = event.hasFlag(BodyEventFlag.PROJECTILE);
        BodySignal incoming = projectile ? BodySignal.INCOMING_PROJECTILE : BodySignal.INCOMING_ATTACK;
        double budget = projectile
                ? event.magnitude()
                : Math.min(CombatTuning.maxMeleeParry(), event.magnitude() * CombatTuning.meleeParryRatio());
        double absorbed = PlayerBodySignalRuntime.recordReactiveParry(context.network(), context.profiles(),
                incoming, budget, event.subject());
        event.addBonus(absorbed);
    }
}
