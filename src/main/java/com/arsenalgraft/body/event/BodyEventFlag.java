package com.arsenalgraft.body.event;

/**
 * Boolean tags accumulated on a {@link BodyEvent} during dispatch — the "tear flags" of the
 * body system. A source seeds them, modifiers add more, reactors read them. Kept as a typed
 * enum for now; open-ended (datapack) flags can replace this later without touching dispatch.
 */
public enum BodyEventFlag {
    /** The firing path allows a modifier to spend {@code stored_impact} into the event bonus. */
    CONSUME_STORED_IMPACT,
    /** A DEFEND event whose incoming damage came from a projectile (vs a melee attack). */
    PROJECTILE
}
