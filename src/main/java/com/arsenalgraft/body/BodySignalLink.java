package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import java.util.Collection;

/** Relays selected stable signals between compatible bodies. */
public final class BodySignalLink {
    private BodySignalLink() {}

    public static boolean supportsStableRelay(@Nonnull Collection<ModificationBodyProfile> profiles,
                                              @Nonnull BodySignal listened,
                                              @Nonnull Collection<BodySignal> signals) {
        if (signals.isEmpty() || signals.stream().anyMatch(signal -> signal.lifecycle() != BodySignalLifecycle.STATE)) {
            return false;
        }
        return PlayerBodySignalRuntime.hasActiveSignalContract(profiles, listened,
                signals.toArray(BodySignal[]::new));
    }

    public static int relayStates(@Nonnull BodySignalNetwork source,
                                  @Nonnull BodySignalNetwork target,
                                  @Nonnull Collection<BodySignal> signals,
                                  @Nonnull String linkSource) {
        int copied = 0;
        for (BodySignal signal : signals) {
            if (signal.lifecycle() != BodySignalLifecycle.STATE) {
                continue;
            }
            var value = source.read(signal);
            if (value.isEmpty()) {
                continue;
            }
            target.setState(signal, value.get().strength(), linkSource, value.get().subject());
            copied++;
        }
        return copied;
    }
}
