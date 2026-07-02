package com.arsenalgraft.body;

import java.util.Locale;

/** Progression stage for a body modification. */
public enum BodyStage {
    EARLY("early"),
    MID("mid"),
    LATE("late"),
    ENDGAME("endgame");

    private final String id;

    BodyStage(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_stage.arsenalgraft." + id;
    }

    public static BodyStage fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyStage stage : values()) {
            if (stage.id.equals(normalized)) {
                return stage;
            }
        }
        return MID;
    }
}
