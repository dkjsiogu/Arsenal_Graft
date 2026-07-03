package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** Validates that rift core visuals keep the requested 9x9x9 endgame scale. */
public final class RiftCoreScaleValidation {
    private static final RiftCoreScaleValidation GLOBAL = new RiftCoreScaleValidation();
    private static final float MIN_TARGET_EXTENT = 8.90F;
    private static final int MIN_STRUCTURAL_FEATURES = 10;
    private static final float MIN_VESSEL_VISIBILITY = 0.30F;
    private static final int MIN_CONNECTION_PORTS = 4;
    private static final float MAX_MONOLITH_RISK = 0.44F;
    private static final int ALL_LAYERS = LayerBand.LOWER.bit | LayerBand.MIDDLE.bit | LayerBand.UPPER.bit;

    private final EnumMap<RiftRitualRoute.VisualSide, Frame> frames =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    public enum LayerBand {
        LOWER(1),
        MIDDLE(2),
        UPPER(4);

        private final int bit;

        LayerBand(int bit) {
            this.bit = bit;
        }
    }

    public static void recordGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                    float width, float depth, float height, int layerMask,
                                    int structuralFeatures, int silhouetteSignature,
                                    float vesselVisibility, int connectionPorts,
                                    float monolithRisk, long gameTime) {
        GLOBAL.record(side, phase, width, depth, height, layerMask, structuralFeatures,
                silhouetteSignature, vesselVisibility, connectionPorts, monolithRisk, gameTime);
    }

    public static boolean hasFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                         long gameTime, int maxAgeTicks) {
        return GLOBAL.hasFresh(side, phase, gameTime, maxAgeTicks);
    }

    public static void requireFreshGlobal(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                          long gameTime, int maxAgeTicks) {
        if (!hasFreshGlobal(side, phase, gameTime, maxAgeTicks)) {
            throw new IllegalStateException("[riftCoreScale] missing "
                    + GLOBAL.describeFresh(side, phase, gameTime, maxAgeTicks));
        }
    }

    public static void resetGlobal() {
        GLOBAL.reset();
    }

    public static void requireDistinctGlobalSilhouettes(long gameTime, int maxAgeTicks) {
        int seen = 0;
        StringBuilder missing = new StringBuilder();
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            Frame frame = GLOBAL.frames.get(side);
            if (frame == null || age(frame, gameTime) > maxAgeTicks) {
                append(missing, side.name());
                continue;
            }
            int bit = 1 << Math.min(30, Math.max(0, frame.silhouetteSignature()));
            if ((seen & bit) != 0) {
                throw new IllegalStateException("[riftCoreScale] duplicate silhouette signature side="
                        + side + " signature=" + frame.silhouetteSignature());
            }
            seen |= bit;
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("[riftCoreScale] stale or missing silhouettes: " + missing);
        }
    }

    public void record(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                       float width, float depth, float height, int layerMask,
                       int structuralFeatures, int silhouetteSignature,
                       float vesselVisibility, int connectionPorts,
                       float monolithRisk, long gameTime) {
        if (side == null || phase == null) {
            return;
        }
        frames.put(side, new Frame(phase, width, depth, height, layerMask,
                structuralFeatures, silhouetteSignature, vesselVisibility,
                connectionPorts, monolithRisk, gameTime));
    }

    public boolean hasFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                            long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        return frame != null
                && frame.phase() == phase
                && frame.width() >= MIN_TARGET_EXTENT
                && frame.depth() >= MIN_TARGET_EXTENT
                && frame.height() >= MIN_TARGET_EXTENT
                && (frame.layerMask() & ALL_LAYERS) == ALL_LAYERS
                && frame.structuralFeatures() >= MIN_STRUCTURAL_FEATURES
                && frame.vesselVisibility() >= MIN_VESSEL_VISIBILITY
                && frame.connectionPorts() >= MIN_CONNECTION_PORTS
                && frame.monolithRisk() <= MAX_MONOLITH_RISK
                && age(frame, gameTime) <= maxAgeTicks;
    }

    public String describeFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                                long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        if (frame == null) {
            return "side=" + side + " missing phase=" + phase;
        }
        return "side=" + side
                + " expectedPhase=" + phase
                + " actualPhase=" + frame.phase()
                + " size=" + String.format("%.2fx%.2fx%.2f", frame.width(), frame.depth(), frame.height())
                + " min=" + MIN_TARGET_EXTENT
                + " layers=" + frame.layerMask()
                + " requiredLayers=" + ALL_LAYERS
                + " features=" + frame.structuralFeatures()
                + " minFeatures=" + MIN_STRUCTURAL_FEATURES
                + " signature=" + frame.silhouetteSignature()
                + " vessel=" + String.format("%.2f", frame.vesselVisibility())
                + " minVessel=" + MIN_VESSEL_VISIBILITY
                + " ports=" + frame.connectionPorts()
                + " minPorts=" + MIN_CONNECTION_PORTS
                + " monolithRisk=" + String.format("%.2f", frame.monolithRisk())
                + " maxMonolithRisk=" + MAX_MONOLITH_RISK
                + " age=" + age(frame, gameTime)
                + " maxAge=" + maxAgeTicks;
    }

    public void reset() {
        frames.clear();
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

    private record Frame(RiftRitualPhase phase, float width, float depth, float height,
                         int layerMask, int structuralFeatures, int silhouetteSignature,
                         float vesselVisibility, int connectionPorts, float monolithRisk,
                         long gameTime) {
    }
}
