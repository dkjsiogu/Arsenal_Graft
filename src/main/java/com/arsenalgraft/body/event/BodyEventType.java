package com.arsenalgraft.body.event;

/**
 * The shared body-event buses. Organs source, modify, or react to these; a single event
 * type is a bus that any matching organ can hook regardless of who fired it, which is where
 * cross-organ emergence comes from.
 *
 * <p>The route of the firing source (mechanical / magic / flesh) rides on the {@link BodyEvent}
 * itself, so a physical vs magical "medium" is a property of the event, not a separate bus.</p>
 */
public enum BodyEventType {
    ATTACK,
    CAST,
    DEFEND,
    MINE,
    PLACE,
    MOVE
}
