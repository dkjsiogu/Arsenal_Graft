package com.arsenalgraft.rift;

/** 三种镇守核心，独立于身体改造的六种分类。 */
public enum RiftRitualRoute {
    FLESH("flesh", VisualSide.FLESH, 0xFFDC9B92, 0xFF982642),
    MECHANICAL("mechanical", VisualSide.MECHANICAL, 0xFFD8B45A, 0xFFD36B2F),
    MAGIC("magic", VisualSide.MAGIC, 0xFFD8DCFF, 0xFF8F6EE8);

    private final String id;
    private final VisualSide visualSide;
    private final int primaryColor;
    private final int accentColor;

    RiftRitualRoute(String id, VisualSide visualSide, int primaryColor, int accentColor) {
        this.id = id;
        this.visualSide = visualSide;
        this.primaryColor = primaryColor;
        this.accentColor = accentColor;
    }

    public String id() {
        return id;
    }

    public VisualSide visualSide() {
        return visualSide;
    }

    public int primaryColor() {
        return primaryColor;
    }

    public int accentColor() {
        return accentColor;
    }

    public static RiftRitualRoute fromId(String id) {
        if (id == null || id.isBlank()) {
            return MECHANICAL;
        }
        if (id.equalsIgnoreCase("survival") || id.equalsIgnoreCase("heterograft") || id.equalsIgnoreCase("bio")) {
            return FLESH;
        }
        for (RiftRitualRoute route : values()) {
            if (route.id.equalsIgnoreCase(id) || route.name().equalsIgnoreCase(id)) {
                return route;
            }
        }
        return MECHANICAL;
    }

    public enum VisualSide {
        MECHANICAL,
        MAGIC,
        FLESH
    }
}
