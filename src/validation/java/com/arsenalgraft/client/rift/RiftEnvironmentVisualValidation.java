package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** Tracks real-client coverage for dimension depletion and returning environment visuals. */
public final class RiftEnvironmentVisualValidation {
    private static final RiftEnvironmentVisualValidation GLOBAL = new RiftEnvironmentVisualValidation();

    private final EnumMap<RiftRitualRoute.VisualSide, Frame> frames =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    public static void recordGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                    int tintBands, int farGlints, int returningSeeds,
                                    int restorationBands, long gameTime) {
        GLOBAL.record(side, phase, tintBands, farGlints, returningSeeds, restorationBands, gameTime);
    }

    public static boolean hasFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                         int minTintBands, int minFarGlints, int minReturningSeeds,
                                         int minRestorationBands, long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(side, phase, minTintBands, minFarGlints, minReturningSeeds,
                minRestorationBands, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                          int minTintBands, int minFarGlints, int minReturningSeeds,
                                          int minRestorationBands, long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(side, phase, minTintBands, minFarGlints, minReturningSeeds,
                minRestorationBands, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftEnvironmentVisual] missing "
                    + GLOBAL.describeFresh(side, phase, minTintBands, minFarGlints,
                    minReturningSeeds, minRestorationBands, gameTime, maxAgeTicks));
        }
    }

    public static String globalSummary(long gameTime) {
        return GLOBAL.summary(gameTime);
    }

    public void record(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                       int tintBands, int farGlints, int returningSeeds,
                       int restorationBands, long gameTime) {
        int total = Math.max(0, tintBands) + Math.max(0, farGlints)
                + Math.max(0, returningSeeds) + Math.max(0, restorationBands);
        if (side == null || phase == null || total <= 0) {
            return;
        }
        frames.put(side, new Frame(phase, Math.max(0, tintBands), Math.max(0, farGlints),
                Math.max(0, returningSeeds), Math.max(0, restorationBands), gameTime));
    }

    public boolean hasFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                            int minTintBands, int minFarGlints, int minReturningSeeds,
                            int minRestorationBands, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        return frame != null
                && frame.phase() == phase
                && frame.tintBands() >= minTintBands
                && frame.farGlints() >= minFarGlints
                && frame.returningSeeds() >= minReturningSeeds
                && frame.restorationBands() >= minRestorationBands
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                int minTintBands, int minFarGlints, int minReturningSeeds,
                                int minRestorationBands, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        if (frame == null) {
            return "side=" + side + " missing phase=" + phase
                    + " minTintBands=" + minTintBands
                    + " minFarGlints=" + minFarGlints
                    + " minReturningSeeds=" + minReturningSeeds
                    + " minRestorationBands=" + minRestorationBands;
        }
        return "side=" + side
                + " expectedPhase=" + phase
                + " actualPhase=" + frame.phase()
                + " tintBands=" + frame.tintBands()
                + " minTintBands=" + minTintBands
                + " farGlints=" + frame.farGlints()
                + " minFarGlints=" + minFarGlints
                + " returningSeeds=" + frame.returningSeeds()
                + " minReturningSeeds=" + minReturningSeeds
                + " restorationBands=" + frame.restorationBands()
                + " minRestorationBands=" + minRestorationBands
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        StringBuilder summary = new StringBuilder();
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            Frame frame = frames.get(side);
            if (frame == null) {
                append(summary, side + "=missing");
                continue;
            }
            append(summary, side + "{" + frame.phase()
                    + " tint=" + frame.tintBands()
                    + " far=" + frame.farGlints()
                    + " seeds=" + frame.returningSeeds()
                    + " restore=" + frame.restorationBands()
                    + "@" + age(frame, gameTime) + "}");
        }
        return summary.toString();
    }

    private static long age(Frame frame, long gameTime) {
        return Math.max(0L, gameTime - frame.gameTime());
    }

    private static void append(StringBuilder builder, String value) {
        if (!builder.isEmpty()) {
            builder.append(", ");
        }
        builder.append(value);
    }

    private record Frame(RiftRitualPhase phase, int tintBands, int farGlints,
                         int returningSeeds, int restorationBands, long gameTime) {
    }
}
