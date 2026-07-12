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
 * The magic conduit sourcing a CAST event (Void Aspect / Hex Core). Emits the request signals the
 * old cast glue wrote (cast_request + spell_channel_ready), contract-gated on an installed caster
 * that outputs a spell channel or signature. First use of the CONDUIT source archetype.
 */
public final class VoidAspectCastSource implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.CAST;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.SOURCE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SPELL_SIGNATURE)
                || PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.SPELL_CHANNEL_READY);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        PlayerBodySignalRuntime.recordCastRequest(context.network(), event.subject());
        PlayerBodySignalRuntime.recordSpellChannels(context.network(), (int) Math.round(event.magnitude()));
    }
}
