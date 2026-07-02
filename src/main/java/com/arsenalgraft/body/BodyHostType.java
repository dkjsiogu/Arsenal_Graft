package com.arsenalgraft.body;

import java.util.Locale;

/** Body host categories that can run the same organ protocol. */
public enum BodyHostType {
    PLAYER_BODY("player_body"),
    MAGIC_GOLEM("magic_golem"),
    MECHANICAL_AUTOMATON("mechanical_automaton"),
    FLESH_GOLEM("flesh_golem");

    private final String id;

    BodyHostType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_host.arsenalgraft." + id;
    }

    public static BodyHostType fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyHostType type : values()) {
            if (type.id.equals(normalized)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown body host type: " + id);
    }
}
