package com.arsenalgraft.body;

import java.util.Locale;

/** Functional role used by the body signal contract. */
public enum BodyOrganRole {
    SENSOR("sensor"),
    ACTUATOR("actuator"),
    CONVERTER("converter"),
    RESERVOIR("reservoir"),
    GOVERNOR("governor"),
    SUPPORT("support");

    private final String id;

    BodyOrganRole(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_role.arsenalgraft." + id;
    }

    public static BodyOrganRole fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyOrganRole role : values()) {
            if (role.id.equals(normalized)) {
                return role;
            }
        }
        return SUPPORT;
    }
}
