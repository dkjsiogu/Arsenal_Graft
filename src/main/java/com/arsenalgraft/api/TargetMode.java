package com.arsenalgraft.api;

import java.util.Locale;

/** 战斗目标模式:散布所有可见目标 / 锁定首个目标直到松开。 */
public enum TargetMode {
    AOE,
    LOCK;

    public TargetMode next() {
        TargetMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static TargetMode fromId(String id) {
        if (id == null || id.isBlank()) {
            return AOE;
        }
        try {
            return TargetMode.valueOf(id.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return AOE;
        }
    }
}
