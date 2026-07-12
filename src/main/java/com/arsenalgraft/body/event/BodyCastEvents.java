package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Helper for firing magic CAST events whose real spell execution happens between the request and
 * its consequences. Call {@link #begin} before casting (emits cast_request + spell_channel_ready),
 * then {@link #resolve} after with the actual cast count (emits spell_signature + arcane_pressure,
 * plus any echo). Mirrors {@link BodyAttackEvents}; the caster is a CONDUIT source.
 *
 * <p>Begin-only usage is legal: Hex Core deliberately never resolves — its arcane pressure comes
 * from the Iron's overcast integration instead of the CAST reactors, so it only wants the request
 * signals. An unresolved event is simply discarded; nothing retains it.</p>
 */
public final class BodyCastEvents {

    private BodyCastEvents() {}

    /** Fires the request side of a cast for a requested channel count. */
    @Nonnull
    public static BodyEvent begin(@Nonnull BodyContext context, int requestedChannels, @Nullable String subject) {
        BodyEvent event = new BodyEvent(BodyEventType.CAST, BodySourceArchetype.CONDUIT,
                BodyRoute.MAGIC, requestedChannels, subject);
        BodyEventDispatcher.source(context, event);
        return event;
    }

    /** Resolves a cast begun with {@link #begin} using the actual number of spells released. */
    public static void resolve(@Nonnull BodyContext context, @Nonnull BodyEvent event, int castCount) {
        event.setMagnitude(castCount);
        BodyEventDispatcher.resolve(context, event);
    }
}
