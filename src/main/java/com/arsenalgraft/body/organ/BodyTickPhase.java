package com.arsenalgraft.body.organ;

/** Fixed execution order of one body signal tick; DECAY is the pipeline tail, not a behavior slot. */
public enum BodyTickPhase {
    SENSE,
    HUB,
    ACT,
    GOVERN,
    CONSEQUENCE,
    DECAY
}
