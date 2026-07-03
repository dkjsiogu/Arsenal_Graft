package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** Records near-field extraction stage coverage from the real client renderer. */
public final class RiftExtractionStageVisualValidation {
    private static final RiftExtractionStageVisualValidation GLOBAL = new RiftExtractionStageVisualValidation();

    private final EnumMap<RiftRitualRoute.VisualSide, Frame> frames =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    public static void recordGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                    int marked, int stripping, int depleted,
                                    int flowFeatures, long gameTime) {
        GLOBAL.record(side, phase, marked, stripping, depleted, flowFeatures, gameTime);
    }

    public static boolean hasFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                         int minMarked, int minStripping, int minDepleted,
                                         int minFlowFeatures, long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(side, phase, minMarked, minStripping, minDepleted,
                minFlowFeatures, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                          int minMarked, int minStripping, int minDepleted,
                                          int minFlowFeatures, long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(side, phase, minMarked, minStripping, minDepleted,
                minFlowFeatures, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftExtractionStageVisual] missing "
                    + GLOBAL.describeFresh(side, phase, minMarked, minStripping, minDepleted,
                    minFlowFeatures, gameTime, maxAgeTicks));
        }
    }

    public static String globalSummary(long gameTime) {
        return GLOBAL.summary(gameTime);
    }

    public void record(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                       int marked, int stripping, int depleted, int flowFeatures, long gameTime) {
        if (side == null || phase == null) {
            return;
        }
        int totalStages = Math.max(0, marked) + Math.max(0, stripping) + Math.max(0, depleted);
        if (totalStages <= 0 && flowFeatures <= 0) {
            return;
        }
        frames.put(side, new Frame(phase, Math.max(0, marked), Math.max(0, stripping),
                Math.max(0, depleted), Math.max(0, flowFeatures), gameTime));
    }

    public void reset() {
        frames.clear();
    }

    public boolean hasFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                            int minMarked, int minStripping, int minDepleted,
                            int minFlowFeatures, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        return frame != null
                && frame.phase() == phase
                && frame.marked() >= minMarked
                && frame.stripping() >= minStripping
                && frame.depleted() >= minDepleted
                && frame.flowFeatures() >= minFlowFeatures
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                int minMarked, int minStripping, int minDepleted,
                                int minFlowFeatures, long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        if (frame == null) {
            return "side=" + side + " missing phase=" + phase
                    + " minMarked=" + minMarked
                    + " minStripping=" + minStripping
                    + " minDepleted=" + minDepleted
                    + " minFlowFeatures=" + minFlowFeatures;
        }
        return "side=" + side
                + " expectedPhase=" + phase
                + " actualPhase=" + frame.phase()
                + " marked=" + frame.marked()
                + " minMarked=" + minMarked
                + " stripping=" + frame.stripping()
                + " minStripping=" + minStripping
                + " depleted=" + frame.depleted()
                + " minDepleted=" + minDepleted
                + " flowFeatures=" + frame.flowFeatures()
                + " minFlowFeatures=" + minFlowFeatures
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        StringBuilder builder = new StringBuilder();
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            Frame frame = frames.get(side);
            if (frame == null) {
                append(builder, side + "=missing");
                continue;
            }
            append(builder, side + "{" + frame.phase()
                    + " marked=" + frame.marked()
                    + " stripping=" + frame.stripping()
                    + " depleted=" + frame.depleted()
                    + " flow=" + frame.flowFeatures()
                    + "@" + age(frame, gameTime) + "}");
        }
        return builder.toString();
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

    private record Frame(RiftRitualPhase phase, int marked, int stripping, int depleted,
                         int flowFeatures, long gameTime) {
    }
}
