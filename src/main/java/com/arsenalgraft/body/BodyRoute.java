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

    /**
     * 短名,给横排页签一类宽度吃紧的地方用。
     *
     * <p>全名是"机械武装流"这种五字名,八个页签横排要 260px 以上,而改造库只有 206px。
     * 缩到两字("机械")才排得下——七条路线的头两个字本来就互不相同,信息没丢。</p>
     */
    public String shortTranslationKey() {
        return translationKey() + ".short";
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
