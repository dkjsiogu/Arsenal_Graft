package com.arsenalgraft.client.renderer;

import org.joml.Vector3f;

/**
 * Pure pose model for Void Aspect book casting.
 */
public final class VoidAspectCastingPose {
    private VoidAspectCastingPose() {
    }

    /**
     * Computes the visual casting pose for one floating spell book.
     *
     * @param index book index in the rendered formation
     * @param count total rendered book count
     * @param baseAnchor already converted model-space idle anchor
     * @param targetStrength 0 when idle, 1 when this book has a synced target
     * @param selected whether this book is the currently selected primary channel
     * @param ageInTicks render tick time for subtle casting pulse
     * @return resolved pose and per-channel visual weights
     */
    public static Pose resolve(int index, int count, Vector3f baseAnchor, float targetStrength,
                               boolean selected, float ageInTicks) {
        float focus = smoothStep(clamp(targetStrength));
        float primary = selected ? 1.0f : 0.0f;
        float activeWeight = focus * (selected ? 1.0f : 0.74f);
        float stanceWeight = Math.max(activeWeight, selected ? 0.34f : 0.0f);

        float center = (count - 1) * 0.5f;
        float lane = count <= 1 ? 0.0f : index - center;
        float outwardLane = Math.abs(lane) < 0.25f ? 0.0f : -lane;
        float pulse = (float) Math.sin(ageInTicks * 0.18f + index * 1.37f) * 0.010f * focus;

        Vector3f anchor = new Vector3f(baseAnchor).add(
                outwardLane * (0.080f + primary * 0.020f) * focus,
                -(0.100f + primary * 0.035f) * focus - pulse,
                (0.145f + primary * 0.035f) * focus
        );

        float beamAlpha = focus > 0.0f ? 0.50f + primary * 0.25f : (selected ? 0.58f : 0.22f);
        float beamWidth = focus > 0.0f ? 0.013f + primary * 0.007f : (selected ? 0.018f : 0.008f);
        float moteAlpha = focus > 0.0f ? 0.42f + primary * 0.24f : (selected ? 0.38f : 0.0f);
        float moteSize = focus > 0.0f ? 0.027f + primary * 0.006f : (selected ? 0.026f : 0.0f);
        float glyphAlpha = focus > 0.0f ? 0.60f + primary * 0.24f : (selected ? 0.66f : 0.34f);
        float glyphSize = focus > 0.0f ? 0.050f + primary * 0.010f : (selected ? 0.056f : 0.038f);
        float bookScale = 0.50f + stanceWeight * 0.105f + primary * 0.015f;

        return new Pose(anchor, beamAlpha, beamWidth, moteAlpha, moteSize, glyphAlpha, glyphSize, bookScale,
                activeWeight);
    }

    private static float clamp(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static float smoothStep(float value) {
        return value * value * (3.0f - 2.0f * value);
    }

    public record Pose(Vector3f anchor, float beamAlpha, float beamWidth, float moteAlpha, float moteSize,
                       float glyphAlpha, float glyphSize, float bookScale, float activeWeight) {
    }
}
