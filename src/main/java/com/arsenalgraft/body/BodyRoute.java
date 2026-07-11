package com.arsenalgraft.body;

import java.util.Locale;

/** Player-facing build route for a modification. */
public enum BodyRoute {
    MECHANICAL("mechanical"),
    MAGIC("magic"),
    HETEROGRAFT("heterograft"),
    SURVIVAL("survival"),
    HYBRID("hybrid"),
    GENERAL("general"),
    /** Gene-ascension / apex-organism route: the body itself is the tool and weapon. */
    FLESH("flesh");

    private final String id;

    BodyRoute(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_route.arsenalgraft." + id;
    }

    public static BodyRoute fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyRoute route : values()) {
            if (route.id.equals(normalized)) {
                return route;
            }
        }
        return GENERAL;
    }
}
