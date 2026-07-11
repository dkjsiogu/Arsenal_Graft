package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/** Per-signal decay rates for decaying states; datapack-tunable, defaults preserve legacy 0.25. */
public final class BodySignalTuning {

    public static final double DEFAULT_DECAY = 0.25D;

    private static volatile Map<BodySignal, Double> decayRates = Map.of();

    private BodySignalTuning() {}

    public static double decayRate(@Nonnull BodySignal signal) {
        return decayRates.getOrDefault(signal, DEFAULT_DECAY);
    }

    @Nonnull
    public static ToDoubleFunction<BodySignal> decayFunction() {
        return BodySignalTuning::decayRate;
    }

    /** Replaces all datapack-provided rates; entries for non-decaying signals are ignored. */
    public static void acceptDecayRates(@Nonnull Map<BodySignal, Double> rates) {
        Map<BodySignal, Double> filtered = new EnumMap<>(BodySignal.class);
        for (var entry : rates.entrySet()) {
            if (entry.getKey().lifecycle() == BodySignalLifecycle.DECAYING_STATE && entry.getValue() >= 0.0D) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        decayRates = Map.copyOf(filtered);
    }

    public static void reset() {
        decayRates = Map.of();
    }
}
