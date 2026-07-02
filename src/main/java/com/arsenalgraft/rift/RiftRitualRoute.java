package com.arsenalgraft.rift;

/** Visual route used by the rift ritual. Survival and heterograft share the bio side. */
public enum RiftRitualRoute {
    MECHANICAL("mechanical", VisualSide.MECHANICAL, 0xFFD8B45A, 0xFFD36B2F),
    MAGIC("magic", VisualSide.MAGIC, 0xFFD8DCFF, 0xFF8F6EE8),
    SURVIVAL("survival", VisualSide.BIO, 0xFF76B06A, 0xFFB86A70),
    HETEROGRAFT("heterograft", VisualSide.BIO, 0xFFB86A70, 0xFF7B2633),
    HYBRID("hybrid", VisualSide.HYBRID, 0xFFE1C46A, 0xFFB8A2FF);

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
        BIO,
        HYBRID
    }
}
