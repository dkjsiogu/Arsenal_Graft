package com.arsenalgraft.magic;

import com.arsenalgraft.body.BodyRoute;

import java.util.Locale;

/** The small, orthogonal vocabulary used by organ-emergent body protocols. */
public final class ProtocolGrammar {
    private ProtocolGrammar() {}

    public enum Delivery {
        SELF("self", 0, 0xD8F5FF),
        CONE("cone", 1, 0xFFB15C),
        AIM_POINT("aim_point", 2, 0x7CD9FF),
        RAY_LINE("ray_line", 3, 0xB6A0FF),
        ANCHOR("anchor", 3, 0x8CCBFF);

        private final String id;
        private final int weight;
        private final int accentColor;

        Delivery(String id, int weight, int accentColor) {
            this.id = id;
            this.weight = weight;
            this.accentColor = accentColor;
        }

        public String id() { return id; }
        public String translationKey() { return "protocol.arsenalgraft.delivery." + id; }
        public int accentColor() { return accentColor; }
        public int costWeight() { return weight; }
        public int weight() { return weight; }

        public static Delivery fromId(String id) {
            String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            for (Delivery delivery : values()) if (delivery.id.equals(value) || delivery.name().equalsIgnoreCase(value)) return delivery;
            throw new IllegalArgumentException("Unknown protocol delivery: " + id);
        }
    }

    public enum Verb {
        STASIS_SHELL("stasis_shell", 2, 0xEBCB72),
        WINCH_PULL("winch_pull", 2, 0xE6A23C),
        KINETIC_BLAST("kinetic_blast", 3, 0xBDEBFF),
        LUNGE_STEP("lunge_step", 3, 0xD94B43),
        SONAR_PING("sonar_ping", 1, 0xF2C36B),
        BLOOD_ROAR("blood_roar", 2, 0xD7445D),
        TETHER_RECALL("tether_recall", 2, 0x8CCBFF),
        GRAVITY_WELL("gravity_well", 3, 0x9F8CFF);

        private final String id;
        private final int tier;
        private final int accentColor;

        Verb(String id, int tier, int accentColor) {
            this.id = id;
            this.tier = tier;
            this.accentColor = accentColor;
        }

        public String id() { return id; }
        public String translationKey() { return "protocol.arsenalgraft.verb." + id; }
        public int accentColor() { return accentColor; }
        public int tier() { return tier; }
        public int costTier() { return tier; }
        public int costWeight() { return tier; }
        public int weight() { return tier; }

        public static Verb fromId(String id) {
            String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            for (Verb verb : values()) if (verb.id.equals(value) || verb.name().equalsIgnoreCase(value)) return verb;
            throw new IllegalArgumentException("Unknown protocol verb: " + id);
        }
    }

    public enum Coupling {
        OVERPRESSURE("overpressure", 1, 0xFFD37A),
        ANTIGRAVITY("antigravity", 1, 0x9BE8FF),
        ECHO_REPLAY("echo_replay", 2, 0xD8B4FF),
        CHAIN_ARC("chain_arc", 2, 0xFFF0A6),
        VENOM_MIST("venom_mist", 1, 0x80D36B),
        VAMPIRIC_SIPHON("vampiric_siphon", 1, 0xF27A86),
        COOLING_VENT("cooling_vent", 1, 0xBDEBFF),
        PHASE_PIERCE("phase_pierce", 1, 0xC0B4FF);

        private final String id;
        private final int weight;
        private final int accentColor;

        Coupling(String id, int weight, int accentColor) {
            this.id = id;
            this.weight = weight;
            this.accentColor = accentColor;
        }

        public String id() { return id; }
        public String translationKey() { return "protocol.arsenalgraft.coupling." + id; }
        public int accentColor() { return accentColor; }
        public int costWeight() { return weight; }
        public int weight() { return weight; }

        public static Coupling fromId(String id) {
            String value = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
            for (Coupling coupling : values()) if (coupling.id.equals(value) || coupling.name().equalsIgnoreCase(value)) return coupling;
            throw new IllegalArgumentException("Unknown protocol coupling: " + id);
        }
    }

    public static int routeAccent(BodyRoute route) {
        if (route == null) return 0xD8F5FF;
        return switch (route) {
            case MECHANICAL -> 0xFFB15C;
            case MAGIC -> 0xB6A0FF;
            case FLESH, HETEROGRAFT -> 0xE05248;
            case SURVIVAL -> 0x7AD67A;
            case HYBRID -> 0xD8B4FF;
            case GENERAL -> 0xD8F5FF;
        };
    }
}
