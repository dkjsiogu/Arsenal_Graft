package com.arsenalgraft.body.event;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * Runs one body event through its organs in fixed {@code SOURCE → AMPLIFIER → MODIFIER → REACTOR} order.
 *
 * <p>The load-bearing rule: if no {@code SOURCE} organ matches, the event is a no-op — nothing
 * modifies or reacts. Pull the organ that sources the action and the action stops, instead of the
 * old unconditional signal writes that ran whether or not a matching organ was installed.</p>
 */
public final class BodyEventDispatcher {

    private BodyEventDispatcher() {}

    /**
     * Dispatches {@code event} against {@code context} in one shot (source then resolve). The same
     * event instance is mutated in place and returned so the caller can read back accumulated
     * magnitude/bonus/flags.
     *
     * <p>For actions whose real execution happens between the request and its consequences (e.g. the
     * combat-intelligence chip), call {@link #source} before the execution and {@link #resolve}
     * after, so modifiers/reactors see the actual resolved count.</p>
     *
     * @return the dispatched event (unchanged reference).
     */
    @Nonnull
    public static BodyEvent dispatch(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        source(context, event);
        return resolve(context, event);
    }

    /**
     * Runs the SOURCE role. Marks the event sourced if any source organ matched; if none do, the
     * event is a no-op and {@link #resolve} will skip (the load-bearing rule).
     */
    @Nonnull
    public static BodyEvent source(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        for (BodyEventOrgan source : BodyEventRegistry.forEventRole(event.type(), BodyEventRole.SOURCE)) {
            if (runGuarded(source, context, event)) {
                event.markSourced();
            }
        }
        return event;
    }

    /**
     * Runs AMPLIFIER, then MODIFIER, then REACTOR — but only if a source authorised the event and
     * it is not cancelled. The amplifier pass sits before modifiers so spent bonus (stored impact)
     * is multiplied by the same multiplier as the base magnitude.
     */
    @Nonnull
    public static BodyEvent resolve(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        if (!event.isSourced() || event.isCancelled()) {
            return event;
        }
        runRole(context, event, BodyEventRole.AMPLIFIER);
        if (event.isCancelled()) {
            return event;
        }
        runRole(context, event, BodyEventRole.MODIFIER);
        if (event.isCancelled()) {
            return event;
        }
        runRole(context, event, BodyEventRole.REACTOR);
        return event;
    }

    /**
     * Runs only AMPLIFIER then MODIFIER — no REACTOR — and returns the accumulated multiplier.
     *
     * <p>Exists for damage that is delivered outside the body-event buses but must still ride the
     * player's build multipliers: Iron's {@code SpellDamageEvent} lands long after the CAST event
     * that produced it (projectile travel), so the spell-damage listener re-fires a CAST event here
     * purely to collect amplification. REACTOR is deliberately skipped — reactors have side effects
     * ({@code record_cast} writes arcane pressure) that already ran at real cast time, and running
     * them again per damage tick would double-count them.</p>
     *
     * <p>The event must already be sourced by the caller: the real action (the spell) is what
     * authorises it, so the load-bearing SOURCE gate has effectively already been satisfied.</p>
     */
    @Nonnull
    public static BodyEvent amplifyOnly(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        if (!event.isSourced() || event.isCancelled()) {
            return event;
        }
        runRole(context, event, BodyEventRole.AMPLIFIER);
        if (event.isCancelled()) {
            return event;
        }
        runRole(context, event, BodyEventRole.MODIFIER);
        return event;
    }

    private static void runRole(@Nonnull BodyContext context, @Nonnull BodyEvent event,
                                @Nonnull BodyEventRole role) {        for (BodyEventOrgan organ : BodyEventRegistry.forEventRole(event.type(), role)) {
            runGuarded(organ, context, event);
        }
    }

    /**
     * Runs one organ's matches/onEvent, isolating its failures: the buses sit inside vanilla
     * event handlers (damage, block break, right-click), so one broken organ must not abort the
     * remaining organs or the vanilla action.
     *
     * @return true if the organ matched and ran (successfully or not).
     */
    private static boolean runGuarded(@Nonnull BodyEventOrgan organ, @Nonnull BodyContext context,
                                      @Nonnull BodyEvent event) {
        try {
            if (!organ.matches(context, event)) {
                return false;
            }
            organ.onEvent(context, event);
            return true;
        } catch (Exception e) {
            ArsenalGraft.LOGGER.error("[bodyEvent] organ {} failed on {} event; skipping it",
                    organ.getClass().getSimpleName(), event.type(), e);
            return false;
        }
    }
}
