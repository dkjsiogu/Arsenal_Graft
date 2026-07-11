package com.arsenalgraft.body.event;

/**
 * An organ's relationship to a body event. Dispatch always runs the roles in this fixed order:
 * {@code SOURCE → MODIFIER → REACTOR}.
 *
 * <ul>
 *   <li>{@code SOURCE} — produces/authorises the event and seeds its base signals. If no source
 *       organ matches, the event is a no-op (the load-bearing property: pull the source, the
 *       action stops).</li>
 *   <li>{@code MODIFIER} — alters the event before resolution (adds flags, scales magnitude,
 *       spends a stored resource into the event bonus).</li>
 *   <li>{@code REACTOR} — responds after resolution (writes consequences: heat, stored charge,
 *       biomass, etc.).</li>
 * </ul>
 */
public enum BodyEventRole {
    SOURCE,
    MODIFIER,
    REACTOR
}
