package com.arsenalgraft.body.event;

/**
 * An organ's relationship to a body event. Dispatch always runs the roles in this fixed order:
 * {@code SOURCE → AMPLIFIER → MODIFIER → REACTOR}.
 *
 * <ul>
 *   <li>{@code SOURCE} — produces/authorises the event and seeds its base signals. If no source
 *       organ matches, the event is a no-op (the load-bearing property: pull the source, the
 *       action stops).</li>
 *   <li>{@code AMPLIFIER} — multiplies the event's resolved output via {@code event.multiply()}
 *       before modifiers spend into it. It is a meta-rule, not an attribute: standalone it is
 *       dead (its contract gate needs a target class to amplify).</li>
 *   <li>{@code MODIFIER} — alters the event before resolution (adds flags, scales magnitude,
 *       spends a stored resource into the event bonus).</li>
 *   <li>{@code REACTOR} — responds after resolution (writes consequences: heat, stored charge,
 *       biomass, etc.).</li>
 * </ul>
 */
public enum BodyEventRole {
    SOURCE,
    AMPLIFIER,
    MODIFIER,
    REACTOR
}
