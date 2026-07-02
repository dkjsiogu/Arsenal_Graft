package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import java.util.Collection;

/** Executes a set of organs against one per-body signal network. */
public final class BodySignalRunner {

    private BodySignalRunner() {}

    public static void tick(@Nonnull BodySignalNetwork network,
                            @Nonnull Collection<? extends BodySignalOrgan> organs,
                            double decayAmount) {
        for (BodySignalOrgan organ : organs) {
            organ.tick(network);
        }
        network.endTick(decayAmount);
    }
}
