package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyRoute;
import net.minecraft.core.BlockPos;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Set;

/**
 * A single in-flight body action on one of the {@link BodyEventType} buses. Mutable: source and
 * modifier organs accumulate flags, magnitude, and a bonus onto it during
 * {@link BodyEventDispatcher} dispatch; the caller reads the result back after dispatch.
 *
 * <p>{@link #magnitude()} is the base size of the action (e.g. mechanical-arm attack count).
 * {@link #bonus()} is what modifiers add (e.g. spent {@code stored_impact}).
 * {@link #totalMagnitude()} is their sum — the resolved intensity reactors act on.</p>
 *
 * <p>Direction caveat: on the ATTACK bus the bonus <em>adds to</em> the output (extra damage),
 * while on the DEFEND bus it is <em>subtracted from</em> the input (damage absorbed by a parry).
 * {@link #totalMagnitude()} is therefore only meaningful on output buses (ATTACK/CAST/MINE/PLACE/MOVE);
 * a DEFEND reactor must read {@link #bonus()} directly, never totalMagnitude.</p>
 */
public final class BodyEvent {

    private final BodyEventType type;
    private final BodySourceArchetype sourceArchetype;
    private final BodyRoute route;
    @Nullable
    private final String subject;
    private final Set<BodyEventFlag> flags = EnumSet.noneOf(BodyEventFlag.class);

    private double magnitude;
    private double bonus;
    private boolean sourced;
    private boolean cancelled;
    @Nullable
    private BlockPos origin;

    public BodyEvent(@Nonnull BodyEventType type,
                     @Nonnull BodySourceArchetype sourceArchetype,
                     @Nonnull BodyRoute route,
                     double magnitude,
                     @Nullable String subject) {
        this.type = type;
        this.sourceArchetype = sourceArchetype;
        this.route = route;
        this.magnitude = magnitude;
        this.subject = subject;
    }

    @Nonnull
    public BodyEventType type() {
        return type;
    }

    @Nonnull
    public BodySourceArchetype sourceArchetype() {
        return sourceArchetype;
    }

    @Nonnull
    public BodyRoute route() {
        return route;
    }

    @Nullable
    public String subject() {
        return subject;
    }

    public double magnitude() {
        return magnitude;
    }

    public void setMagnitude(double magnitude) {
        this.magnitude = magnitude;
    }

    public double bonus() {
        return bonus;
    }

    /** Adds to the modifier bonus (e.g. stored impact spent into this hit). */
    public void addBonus(double amount) {
        if (amount > 0.0) {
            bonus += amount;
        }
    }

    /** Base plus accumulated modifier bonus — the intensity reactors resolve against. */
    public double totalMagnitude() {
        return magnitude + bonus;
    }

    public boolean hasFlag(@Nonnull BodyEventFlag flag) {
        return flags.contains(flag);
    }

    public void addFlag(@Nonnull BodyEventFlag flag) {
        flags.add(flag);
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        this.cancelled = true;
    }

    /** True once at least one SOURCE organ has authorised this event. */
    public boolean isSourced() {
        return sourced;
    }

    public void markSourced() {
        this.sourced = true;
    }

    /** Where a world action happened (the mined/placed block); null for non-world events like ATTACK. */
    @Nullable
    public BlockPos origin() {
        return origin;
    }

    public void setOrigin(@Nullable BlockPos origin) {
        this.origin = origin;
    }
}
