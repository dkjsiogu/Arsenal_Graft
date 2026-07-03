package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Cue;
import com.arsenalgraft.client.rift.RiftRitualSoundPlanner.Layer;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.EnumMap;

/** 记录真实客户端镇守声音验收覆盖。 */
public final class RiftRitualSoundValidation {
    private final EnumMap<Layer, Integer> layers = new EnumMap<>(Layer.class);
    private final EnumMap<RiftRitualRoute.VisualSide, Integer> sides =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    public void record(Cue cue) {
        if (cue == null) {
            return;
        }
        layers.merge(cue.layer(), 1, Integer::sum);
        sides.merge(cue.side(), 1, Integer::sum);
    }

    public void reset() {
        layers.clear();
        sides.clear();
    }

    public int layerCount(Layer layer) {
        return layers.getOrDefault(layer, 0);
    }

    public int sideCount(RiftRitualRoute.VisualSide side) {
        return sides.getOrDefault(side, 0);
    }

    public boolean hasRequiredAutoShotCoverage() {
        for (Layer layer : Layer.values()) {
            if (layerCount(layer) <= 0) {
                return false;
            }
        }
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            if (sideCount(side) <= 0) {
                return false;
            }
        }
        return true;
    }

    public String missingAutoShotCoverage() {
        StringBuilder missing = new StringBuilder();
        for (Layer layer : Layer.values()) {
            if (layerCount(layer) <= 0) {
                appendMissing(missing, "layer=" + layer);
            }
        }
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            if (sideCount(side) <= 0) {
                appendMissing(missing, "side=" + side);
            }
        }
        return missing.isEmpty() ? "none" : missing.toString();
    }

    public String summary() {
        StringBuilder summary = new StringBuilder();
        for (Layer layer : Layer.values()) {
            appendMissing(summary, layer + "=" + layerCount(layer));
        }
        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            appendMissing(summary, side + "=" + sideCount(side));
        }
        return summary.toString();
    }

    private static void appendMissing(StringBuilder builder, String value) {
        if (!builder.isEmpty()) {
            builder.append(", ");
        }
        builder.append(value);
    }
}
