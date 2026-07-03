package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.Map;

/** Computes structural acceptance metrics for rift core JSON assets. */
final class RiftCoreModelValidation {
    static final int MIN_PARTS_PER_CORE = 55;
    static final float MIN_TARGET_EXTENT = 8.90F;
    static final float MIN_VESSEL_VISIBILITY = 0.30F;
    static final int MIN_CONNECTION_PORTS = 4;
    static final float MAX_MONOLITH_RISK = 0.44F;

    private static final int LOWER = 1;
    private static final int MIDDLE = 2;
    private static final int UPPER = 4;
    private static final int ALL_LAYERS = LOWER | MIDDLE | UPPER;

    private RiftCoreModelValidation() {
    }

    static void requireCompleteDefaultCore(Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores) {
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            RiftCorePartTemplate.Core core = cores.get(side);
            if (core == null) {
                throw new IllegalArgumentException("missing rift core asset side=" + side);
            }
            requireComplete(metrics(core));
        }
    }

    static void requireComplete(Metrics metrics) {
        if (metrics.structuralFeatures() < MIN_PARTS_PER_CORE) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " has too few asset parts: " + metrics.structuralFeatures());
        }
        if (metrics.width() < MIN_TARGET_EXTENT
                || metrics.depth() < MIN_TARGET_EXTENT
                || metrics.height() < MIN_TARGET_EXTENT) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " is below 9x9x9 scale: " + metrics.sizeSummary());
        }
        if ((metrics.layerMask() & ALL_LAYERS) != ALL_LAYERS) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " misses lower/middle/upper layers: " + metrics.layerMask());
        }
        if (metrics.vesselVisibility() < MIN_VESSEL_VISIBILITY) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " hides the main vessel: " + metrics.vesselVisibility());
        }
        if (metrics.connectionPorts() < MIN_CONNECTION_PORTS) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " has too few visible connection ports: " + metrics.connectionPorts());
        }
        if (metrics.monolithRisk() > MAX_MONOLITH_RISK) {
            throw new IllegalArgumentException("rift core " + metrics.side()
                    + " reads as one dominant block: " + metrics.monolithRisk());
        }
    }

    static Metrics metrics(RiftCorePartTemplate.Core core) {
        Bounds bounds = Bounds.empty();
        float totalBulk = 0.0F;
        float largestOpaque = 0.0F;
        int layerMask = 0;
        int vesselParts = 0;
        int vesselGlowParts = 0;
        int ports = 0;
        for (RiftCorePartTemplate.Part part : core.parts()) {
            Bounds partBounds = bounds(part);
            bounds = bounds.include(partBounds);
            layerMask |= layers(partBounds);
            float volume = bulkyVolume(part);
            totalBulk += volume;
            if (part.opaqueStructural()) {
                largestOpaque = Math.max(largestOpaque, volume);
                if (part.sx() > 2.5F && part.sy() > 2.5F && part.sz() > 2.5F) {
                    largestOpaque = Math.max(largestOpaque, totalBulk + volume);
                }
            }
            if (part.hasTag("vessel")) {
                vesselParts++;
                if (part.fullBright()) {
                    vesselGlowParts++;
                }
            }
            if (part.hasTag("port")) {
                ports++;
            }
        }
        float vesselVisibility = Math.min(0.95F, vesselParts * 0.055F + vesselGlowParts * 0.040F);
        float monolithRisk = totalBulk <= 0.0F ? 0.0F : largestOpaque / totalBulk;
        return new Metrics(core.side(), bounds.width(), bounds.depth(), bounds.height(), layerMask,
                core.parts().size(), silhouetteSignature(core.side()), vesselVisibility, ports, monolithRisk);
    }

    private static float bulkyVolume(RiftCorePartTemplate.Part part) {
        float min = Math.min(part.sx(), Math.min(part.sy(), part.sz()));
        float max = Math.max(part.sx(), Math.max(part.sy(), part.sz()));
        if (max <= 0.0F) {
            return 0.0F;
        }
        return part.volume() * (min / max);
    }

    private static int layers(Bounds bounds) {
        int mask = 0;
        if (bounds.minY() <= 2.80F) {
            mask |= LOWER;
        }
        if (bounds.maxY() >= 2.40F && bounds.minY() <= 6.20F) {
            mask |= MIDDLE;
        }
        if (bounds.maxY() >= 6.00F) {
            mask |= UPPER;
        }
        return mask;
    }

    private static int silhouetteSignature(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> 1;
            case MAGIC -> 2;
            case BIO -> 3;
            case HYBRID -> 4;
        };
    }

    private static Bounds bounds(RiftCorePartTemplate.Part part) {
        float hx = part.sx() * 0.5F;
        float hy = part.sy() * 0.5F;
        float hz = part.sz() * 0.5F;
        Bounds bounds = Bounds.empty();
        for (int ix = -1; ix <= 1; ix += 2) {
            for (int iy = -1; iy <= 1; iy += 2) {
                for (int iz = -1; iz <= 1; iz += 2) {
                    float[] point = rotate(ix * hx, iy * hy, iz * hz,
                            part.pitch(), part.yaw(), part.roll());
                    bounds = bounds.include(part.x() + point[0], part.y() + point[1], part.z() + point[2]);
                }
            }
        }
        return bounds;
    }

    private static float[] rotate(float x, float y, float z, float pitchDegrees,
                                  float yawDegrees, float rollDegrees) {
        double roll = Math.toRadians(rollDegrees);
        double rollSin = Math.sin(roll);
        double rollCos = Math.cos(roll);
        double rx = x * rollCos - y * rollSin;
        double ry = x * rollSin + y * rollCos;
        double rz = z;

        double pitch = Math.toRadians(pitchDegrees);
        double pitchSin = Math.sin(pitch);
        double pitchCos = Math.cos(pitch);
        double px = rx;
        double py = ry * pitchCos - rz * pitchSin;
        double pz = ry * pitchSin + rz * pitchCos;

        double yaw = Math.toRadians(yawDegrees);
        double yawSin = Math.sin(yaw);
        double yawCos = Math.cos(yaw);
        return new float[]{
                (float) (px * yawCos - pz * yawSin),
                (float) py,
                (float) (px * yawSin + pz * yawCos)
        };
    }

    record Metrics(RiftRitualRoute.VisualSide side, float width, float depth, float height,
                   int layerMask, int structuralFeatures, int silhouetteSignature,
                   float vesselVisibility, int connectionPorts, float monolithRisk) {
        String sizeSummary() {
            return String.format("%.2fx%.2fx%.2f", width, depth, height);
        }
    }

    private record Bounds(float minX, float maxX, float minY, float maxY, float minZ, float maxZ) {
        static Bounds empty() {
            return new Bounds(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                    Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                    Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
        }

        Bounds include(float x, float y, float z) {
            return new Bounds(Math.min(minX, x), Math.max(maxX, x),
                    Math.min(minY, y), Math.max(maxY, y),
                    Math.min(minZ, z), Math.max(maxZ, z));
        }

        Bounds include(Bounds other) {
            return new Bounds(Math.min(minX, other.minX), Math.max(maxX, other.maxX),
                    Math.min(minY, other.minY), Math.max(maxY, other.maxY),
                    Math.min(minZ, other.minZ), Math.max(maxZ, other.maxZ));
        }

        float width() {
            return maxX - minX;
        }

        float height() {
            return maxY - minY;
        }

        float depth() {
            return maxZ - minZ;
        }
    }
}
