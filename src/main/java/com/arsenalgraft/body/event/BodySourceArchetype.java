package com.arsenalgraft.body.event;

/**
 * How an organ fires body events. Reverse-engineered from the two well-formed flagship organs:
 *
 * <ul>
 *   <li>{@code LIMB} — polymorphic source; the held item decides which event it fires
 *       (sword → attack, pickaxe → mine, block → place). The mechanical arm is the first limb.</li>
 *   <li>{@code CONDUIT} — single-event source; fires only one event type. Void Aspect is the first
 *       conduit (cast only).</li>
 *   <li>{@code BODY} — no intermediary; the organism itself performs the action at biological scale.
 *       The flesh route's source.</li>
 * </ul>
 */
public enum BodySourceArchetype {
    LIMB,
    CONDUIT,
    BODY
}
