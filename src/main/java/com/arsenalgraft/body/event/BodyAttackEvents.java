package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Helper for firing mechanical ATTACK events whose real damage happens between the request and its
 * consequences. Call {@link #begin} before executing the hit (emits the attack request), then
 * {@link #resolve} after with the actual landed count (spends stored impact, emits secondary/heat).
 *
 * <p>Reproduces the old {@code recordAttackRequest} (pre) + {@code recordSecondaryAttack} (post)
 * split, but contract-gated through the event bus.</p>
 */
public final class BodyAttackEvents {

    private BodyAttackEvents() {}

    /** Fires the request side of a mechanical attack for a requested weapon count. */
    @Nonnull
    public static BodyEvent begin(@Nonnull BodyContext context, int requestedCount, @Nullable String subject) {
        BodyEvent event = new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.LIMB,
                BodyRoute.MECHANICAL, requestedCount, subject);
        BodyEventDispatcher.source(context, event);
        return event;
    }

    /**
     * Resolves an attack begun with {@link #begin} using the actual landed count. Stored impact is
     * only spendable when at least one attack landed, matching the old {@code attackCount <= 0} guard.
     *
     * @return stored impact spent into this attack.
     */
    public static double resolve(@Nonnull BodyContext context, @Nonnull BodyEvent event,
                                 int actualCount, boolean consumeStoredImpact) {
        event.setMagnitude(actualCount);
        if (actualCount > 0 && consumeStoredImpact) {
            event.addFlag(BodyEventFlag.CONSUME_STORED_IMPACT);
        }
        BodyEventDispatcher.resolve(context, event);
        return event.bonus();
    }
}
