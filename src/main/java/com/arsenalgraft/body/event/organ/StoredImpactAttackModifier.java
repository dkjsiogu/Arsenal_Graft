package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * Spends the reservoir's {@code stored_impact} into an attack event's bonus. This is the second
 * consumer of {@code stored_impact} beyond the mechanical attack damage path, and the first proof
 * that the reservoir signal is a shared bus: flywheel spine and kinetic reservoir both produce it,
 * this modifier reads it. Only runs when the firing path flagged the hit as impact-consuming.
 */
public final class StoredImpactAttackModifier implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.ATTACK;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.MODIFIER;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.hasFlag(BodyEventFlag.CONSUME_STORED_IMPACT);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        event.addBonus(PlayerBodySignalRuntime.consumeStoredImpact(context.network()));
    }
}
