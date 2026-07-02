package com.arsenalgraft.rift;

/** Runtime phase for the rift warding ritual visual state machine. */
public enum RiftRitualPhase {
    INACTIVE("inactive"),
    PRIMING("priming"),
    RUNNING("running"),
    STRAINED("strained"),
    CRITICAL("critical"),
    INTERRUPTED("interrupted"),
    RETURNING("returning");

    private final String id;

    RiftRitualPhase(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean active() {
        return this != INACTIVE && this != INTERRUPTED;
    }

    public boolean dangerous() {
        return this == STRAINED || this == CRITICAL || this == INTERRUPTED;
    }

    public static RiftRitualPhase fromId(String id) {
        if (id == null || id.isBlank()) {
            return INACTIVE;
        }
        for (RiftRitualPhase phase : values()) {
            if (phase.id.equalsIgnoreCase(id) || phase.name().equalsIgnoreCase(id)) {
                return phase;
            }
        }
        return INACTIVE;
    }
}
