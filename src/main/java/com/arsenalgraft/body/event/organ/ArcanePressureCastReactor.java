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
 * The magic caster's consequence of a resolved CAST: the {@code spell_signature} state plus
 * {@code arcane_pressure}, scaled by the number of spells actually released. Reproduces
 * {@code recordVoidAspectCast}, contract-gated on an installed caster.
 */
public final class ArcanePressureCastReactor implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.CAST;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0
                && (PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SPELL_SIGNATURE)
                || PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SPELL_CHANNEL_READY));
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        PlayerBodySignalRuntime.recordVoidAspectCast(context.network(), (int) Math.round(event.magnitude()), event.subject());
    }
}
