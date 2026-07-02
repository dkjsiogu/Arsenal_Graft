package com.arsenalgraft.body;

import javax.annotation.Nonnull;

/** A body organ that reads and writes only through the signal network. */
public interface BodySignalOrgan {
    void tick(@Nonnull BodySignalNetwork network);
}
