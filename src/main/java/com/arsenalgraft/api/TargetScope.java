package com.arsenalgraft.api;

import java.util.Locale;

/** 自动索敌范围:默认只打敌对与正在打自己的目标;中立与玩家需要玩家自己切换打开。 */
public enum TargetScope {
    HOSTILE,
    NEUTRAL,
    ALL;

    public TargetScope next() {
        TargetScope[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public String translationKey() {
        return "targeting.arsenalgraft.scope." + name().toLowerCase(Locale.ROOT);
    }

    public static TargetScope fromId(String id) {
        if (id == null || id.isBlank()) {
            return HOSTILE;
        }
        try {
            return TargetScope.valueOf(id.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return HOSTILE;
        }
    }
}
