package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Per-body blackboard used by organs to exchange protocol signals. */
public class BodySignalNetwork {

    private final Map<BodySignal, BodySignalValue> states = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, BodySignalValue> decayingStates = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, List<BodySignalValue>> pulses = new EnumMap<>(BodySignal.class);

    public void emit(@Nonnull BodySignalValue value) {
        switch (value.signal().lifecycle()) {
            case PULSE -> pulses.computeIfAbsent(value.signal(), ignored -> new ArrayList<>()).add(value);
            case STATE -> states.put(value.signal(), value);
            case DECAYING_STATE -> {
                BodySignalValue current = decayingStates.get(value.signal());
                double strength = current != null ? current.strength() + value.strength() : value.strength();
                decayingStates.put(value.signal(),
                        BodySignalValue.of(value.signal(), strength, value.source(), value.subject()));
            }
        }
    }

    public void setState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                         @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.STATE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void pulse(@Nonnull BodySignal signal, double strength, @Nullable String source,
                      @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.PULSE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void addDecayingState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                                 @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.DECAYING_STATE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void setDecayingState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                                 @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.DECAYING_STATE);
        decayingStates.put(signal, BodySignalValue.of(signal, strength, source, subject));
    }

    public Optional<BodySignalValue> read(@Nonnull BodySignal signal) {
        return switch (signal.lifecycle()) {
            case PULSE -> pulses(signal).stream().findFirst();
            case STATE -> Optional.ofNullable(states.get(signal));
            case DECAYING_STATE -> Optional.ofNullable(decayingStates.get(signal));
        };
    }

    public List<BodySignalValue> pulses(@Nonnull BodySignal signal) {
        requireLifecycle(signal, BodySignalLifecycle.PULSE);
        List<BodySignalValue> values = pulses.get(signal);
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(values);
    }

    public boolean has(@Nonnull BodySignal signal) {
        return read(signal).isPresent();
    }

    public void clear(@Nonnull BodySignal signal) {
        switch (signal.lifecycle()) {
            case PULSE -> pulses.remove(signal);
            case STATE -> states.remove(signal);
            case DECAYING_STATE -> decayingStates.remove(signal);
        }
    }

    public void endTick(double decayAmount) {
        pulses.clear();
        if (decayAmount <= 0.0) {
            return;
        }
        decayingStates.replaceAll((signal, value) -> value.withStrength(value.strength() - decayAmount));
        decayingStates.entrySet().removeIf(entry -> entry.getValue().strength() <= 0.0);
    }

    /** Same as {@link #endTick(double)} but each decaying signal decays at its own rate. */
    public void endTick(@Nonnull java.util.function.ToDoubleFunction<BodySignal> decayFor) {
        pulses.clear();
        decayingStates.replaceAll((signal, value) ->
                value.withStrength(value.strength() - Math.max(0.0, decayFor.applyAsDouble(signal))));
        decayingStates.entrySet().removeIf(entry -> entry.getValue().strength() <= 0.0);
    }

    private static void requireLifecycle(BodySignal signal, BodySignalLifecycle expected) {
        if (signal.lifecycle() != expected) {
            throw new IllegalArgumentException(signal.id() + " is " + signal.lifecycle() + ", not " + expected);
        }
    }
}
