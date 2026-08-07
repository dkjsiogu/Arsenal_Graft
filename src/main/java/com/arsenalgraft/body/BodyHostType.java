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

    /** 宿主标识色(终端/宿主可视标记共用,单一来源)。 */
    public int hostColor() {
        return switch (this) {
            case PLAYER_BODY -> 0xFFD8F4FF;
            case MAGIC_GOLEM -> 0xFFB8A2FF;
            case MECHANICAL_AUTOMATON -> 0xFFFFB247;
            case FLESH_GOLEM -> 0xFFB86A70;
        };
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
