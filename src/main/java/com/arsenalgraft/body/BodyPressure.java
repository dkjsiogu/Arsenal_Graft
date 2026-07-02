package com.arsenalgraft.body;

import java.util.Locale;

/** Pressure generated when the body is pushed beyond comfortable limits. */
public enum BodyPressure {
    HEAT("heat", BodySignal.HEAT),
    REJECTION("rejection", BodySignal.REJECTION),
    ARCANE_PRESSURE("arcane_pressure", BodySignal.ARCANE_PRESSURE),
    NEURAL_OVERLOAD("neural_overload", BodySignal.NEURAL_OVERLOAD);

    private final String id;
    private final BodySignal signal;

    BodyPressure(String id, BodySignal signal) {
        this.id = id;
        this.signal = signal;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "body_pressure.arsenalgraft." + id;
    }

    public BodySignal signal() {
        return signal;
    }

    public static BodyPressure fromId(String id) {
        String normalized = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        for (BodyPressure pressure : values()) {
            if (pressure.id.equals(normalized)) {
                return pressure;
            }
        }
        throw new IllegalArgumentException("Unknown body pressure: " + id);
    }
}
