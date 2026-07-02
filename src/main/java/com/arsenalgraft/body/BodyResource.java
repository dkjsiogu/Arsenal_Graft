package com.arsenalgraft.body;

import java.util.Locale;

/** Capacity axis used by installed organs. */
public enum BodyResource {
    NEURAL_CAPACITY("neural_capacity", BodyPressure.NEURAL_OVERLOAD),
    STRUCTURAL_LOAD("structural_load", BodyPressure.HEAT),
    METABOLIC_LOAD("metabolic_load", BodyPressure.REJECTION),
    ARCANE_STABILITY("arcane_stability", BodyPressure.ARCANE_PRESSURE);

    private final String id;
    private final BodyPressure overloadPressure;

    BodyResource(String id, BodyPressure overloadPressure) {
        this.id = id;
        this.overloadPressure = overloadPressure;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_resource.arsenalgraft." + id;
    }

    public BodyPressure overloadPressure() {
        return overloadPressure;
    }

    public static BodyResource fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyResource resource : values()) {
            if (resource.id.equals(normalized)) {
                return resource;
            }
        }
        throw new IllegalArgumentException("Unknown body resource: " + id);
    }
}
