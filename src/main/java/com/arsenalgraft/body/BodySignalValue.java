package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** One readable value on the body signal network. */
public record BodySignalValue(
        @Nonnull BodySignal signal,
        double strength,
        @Nullable String source,
        @Nullable String subject
) {
    public BodySignalValue {
        if (signal == null) {
            throw new IllegalArgumentException("signal cannot be null");
        }
    }

    public static BodySignalValue of(BodySignal signal, double strength, @Nullable String source,
                                     @Nullable String subject) {
        return new BodySignalValue(signal, Math.max(0.0, strength), source, subject);
    }

    BodySignalValue withStrength(double newStrength) {
        return new BodySignalValue(signal, Math.max(0.0, newStrength), source, subject);
    }
}
