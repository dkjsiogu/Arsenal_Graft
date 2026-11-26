package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** Validates that rift core visuals keep a strong, readable endgame presence. */
public final class RiftCoreScaleValidation {
    private static final RiftCoreScaleValidation GLOBAL = new RiftCoreScaleValidation();
    private static final int MIN_STRUCTURAL_FEATURES = RiftCoreModelValidation.MIN_PARTS_PER_CORE;
    private static final float MIN_VESSEL_VISIBILITY = 0.30F;
    private static final int MIN_CONNECTION_PORTS = 4;
    private static final float MAX_MONOLITH_RISK = 0.44F;
    private static final int MIN_GROUPS = RiftCoreModelValidation.MIN_GROUPS_PER_CORE;
    private static final int MIN_MATERIALS = RiftCoreModelValidation.MIN_MATERIALS_PER_CORE;
    private static final int MIN_TEXTURES = RiftCoreModelValidation.MIN_TEXTURES_PER_CORE;
    private static final float MIN_FINE_DETAIL_RATIO = RiftCoreModelValidation.MIN_FINE_DETAIL_RATIO;
    private static final float MIN_ROTATED_DETAIL_RATIO = RiftCoreModelValidation.MIN_ROTATED_DETAIL_RATIO;
    private static final float MAX_FULL_BRIGHT_RATIO = RiftCoreModelValidation.MAX_FULL_BRIGHT_RATIO;
    private static final float MAX_DOMINANT_TEXTURE_RATIO = RiftCoreModelValidation.MAX_DOMINANT_TEXTURE_RATIO;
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
                                    float monolithRisk, int groupCount, int materialCount,
                                    int textureCount, float fineDetailRatio, float rotatedDetailRatio,
                                    float fullBrightRatio, float dominantTextureRatio, long gameTime) {
        GLOBAL.record(side, phase, width, depth, height, layerMask, structuralFeatures,
                silhouetteSignature, vesselVisibility, connectionPorts, monolithRisk,
                groupCount, materialCount, textureCount, fineDetailRatio, rotatedDetailRatio,
                fullBrightRatio, dominantTextureRatio, gameTime);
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
                       float monolithRisk, int groupCount, int materialCount, int textureCount,
                       float fineDetailRatio, float rotatedDetailRatio,
                       float fullBrightRatio, float dominantTextureRatio, long gameTime) {
        if (side == null || phase == null) {
            return;
        }
        frames.put(side, new Frame(phase, width, depth, height, layerMask,
                structuralFeatures, silhouetteSignature, vesselVisibility,
                connectionPorts, monolithRisk, groupCount, materialCount,
                textureCount, fineDetailRatio, rotatedDetailRatio, fullBrightRatio,
                dominantTextureRatio, gameTime));
    }

    public boolean hasFresh(RiftRitualRoute.VisualSide side, RiftRitualPhase phase,
                            long gameTime, int maxAgeTicks) {
        Frame frame = frames.get(side);
        return frame != null
                && frame.phase() == phase
                && (frame.layerMask() & ALL_LAYERS) == ALL_LAYERS
                && frame.structuralFeatures() >= MIN_STRUCTURAL_FEATURES
                && frame.vesselVisibility() >= MIN_VESSEL_VISIBILITY
                && frame.connectionPorts() >= MIN_CONNECTION_PORTS
                && frame.monolithRisk() <= MAX_MONOLITH_RISK
                && frame.groupCount() >= MIN_GROUPS
                && frame.materialCount() >= MIN_MATERIALS
                && frame.textureCount() >= MIN_TEXTURES
                && frame.fineDetailRatio() >= MIN_FINE_DETAIL_RATIO
                && frame.rotatedDetailRatio() >= MIN_ROTATED_DETAIL_RATIO
                && frame.fullBrightRatio() <= MAX_FULL_BRIGHT_RATIO
                && frame.dominantTextureRatio() <= MAX_DOMINANT_TEXTURE_RATIO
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
                + " groups=" + frame.groupCount()
                + " minGroups=" + MIN_GROUPS
                + " materials=" + frame.materialCount()
                + " minMaterials=" + MIN_MATERIALS
                + " textures=" + frame.textureCount()
                + " minTextures=" + MIN_TEXTURES
                + " detail=" + String.format("%.2f", frame.fineDetailRatio())
                + " minDetail=" + MIN_FINE_DETAIL_RATIO
                + " rotated=" + String.format("%.2f", frame.rotatedDetailRatio())
                + " minRotated=" + MIN_ROTATED_DETAIL_RATIO
                + " fullBright=" + String.format("%.2f", frame.fullBrightRatio())
                + " maxFullBright=" + MAX_FULL_BRIGHT_RATIO
                + " dominantTexture=" + String.format("%.2f", frame.dominantTextureRatio())
                + " maxDominantTexture=" + MAX_DOMINANT_TEXTURE_RATIO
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
                         int groupCount, int materialCount, int textureCount,
                         float fineDetailRatio, float rotatedDetailRatio, float fullBrightRatio,
                         float dominantTextureRatio,
                         long gameTime) {
    }
}
