package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** 记录镇守仪式核心渲染层的真实客户端覆盖。 */
public final class RiftVisualCoverageValidation {
    private static final RiftVisualCoverageValidation GLOBAL = new RiftVisualCoverageValidation();

    private final EnumMap<Layer, EnumMap<RiftRitualRoute.VisualSide, Frame>> frames =
            new EnumMap<>(Layer.class);

    public enum Layer {
        ALTAR,
        ALTAR_IMPACT,
        VESSEL,
        EXTRACTION_NEAR,
        EXTRACTION_MEDIUM,
        EXTRACTION_DEPLETED,
        EXTRACTION_RETURNING,
        EXTRACTION_INTERRUPTED,
        MAINTENANCE_RECONNECT
    }

    public static void recordGlobal(Layer layer, RiftRitualRoute.VisualSide side,
                                    RiftRitualPhase phase, int features, long gameTime) {
        GLOBAL.record(layer, side, phase, features, gameTime);
    }

    public static boolean hasFreshGlobal(Layer layer, RiftRitualRoute.VisualSide side,
                                         RiftRitualPhase phase, int minFeatures,
                                         long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(layer, side, phase, minFeatures, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(Layer layer, RiftRitualRoute.VisualSide side,
                                          RiftRitualPhase phase, int minFeatures,
                                          long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(layer, side, phase, minFeatures, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftVisualCoverage] missing "
                    + GLOBAL.describeFresh(layer, side, phase, minFeatures, gameTime, maxAgeTicks));
        }
    }

    public static String globalSummary(long gameTime) {
        return GLOBAL.summary(gameTime);
    }

    public void record(Layer layer, RiftRitualRoute.VisualSide side,
                       RiftRitualPhase phase, int features, long gameTime) {
        if (layer == null || side == null || phase == null || features <= 0) {
            return;
        }
        frames.computeIfAbsent(layer, ignored -> new EnumMap<>(RiftRitualRoute.VisualSide.class))
                .put(side, new Frame(phase, features, gameTime));
    }

    public void reset() {
        frames.clear();
    }

    public boolean hasFresh(Layer layer, RiftRitualRoute.VisualSide side,
                            RiftRitualPhase phase, int minFeatures,
                            long gameTime, int maxAgeTicks) {
        Frame frame = frame(layer, side);
        return frame != null
                && frame.phase() == phase
                && frame.features() >= minFeatures
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(Layer layer, RiftRitualRoute.VisualSide side,
                                RiftRitualPhase phase, int minFeatures,
                                long gameTime, int maxAgeTicks) {
        Frame frame = frame(layer, side);
        if (frame == null) {
            return "layer=" + layer + " side=" + side + " missing phase=" + phase
                    + " minFeatures=" + minFeatures;
        }
        return "layer=" + layer
                + " side=" + side
                + " expectedPhase=" + phase
                + " actualPhase=" + frame.phase()
                + " features=" + frame.features()
                + " minFeatures=" + minFeatures
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public String summary(long gameTime) {
        StringBuilder summary = new StringBuilder();
        for (Layer layer : Layer.values()) {
            EnumMap<RiftRitualRoute.VisualSide, Frame> bySide = frames.get(layer);
            if (bySide == null || bySide.isEmpty()) {
                append(summary, layer + "=missing");
                continue;
            }
            StringBuilder layerSummary = new StringBuilder(layer.name()).append("{");
            boolean first = true;
            for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
                Frame frame = bySide.get(side);
                if (frame == null) {
                    continue;
                }
                if (!first) {
                    layerSummary.append(" ");
                }
                first = false;
                layerSummary.append(side)
                        .append("=")
                        .append(frame.phase())
                        .append("/")
                        .append(frame.features())
                        .append("@")
                        .append(age(frame, gameTime));
            }
            append(summary, layerSummary.append("}").toString());
        }
        return summary.toString();
    }

    private Frame frame(Layer layer, RiftRitualRoute.VisualSide side) {
        EnumMap<RiftRitualRoute.VisualSide, Frame> bySide = frames.get(layer);
        return bySide == null ? null : bySide.get(side);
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

    private record Frame(RiftRitualPhase phase, int features, long gameTime) {
    }
}
