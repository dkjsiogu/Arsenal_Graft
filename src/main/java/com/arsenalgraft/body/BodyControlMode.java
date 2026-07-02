package com.arsenalgraft.body;

import java.util.Locale;

/** Describes where a body gets action requests from. */
public enum BodyControlMode {
    PLAYER_INPUT("player_input"),
    COMBAT_STANCE_AI("combat_stance_ai"),
    NEURAL_LINK("neural_link");

    private final String id;

    BodyControlMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_control.arsenalgraft." + id;
    }

    public static BodyControlMode fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyControlMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Unknown body control mode: " + id);
    }
}
