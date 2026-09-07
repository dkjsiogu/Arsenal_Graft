package com.arsenalgraft.client.renderer;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

enum MechanicalArmAttackStyle {
    CHOP(0,
            new Keyframes(0.0f, 0.0f, 0.0f),
            new Keyframes(1.20f, -0.34f, -0.413f),
            new Keyframes(-0.72f, 0.72f, -0.178f),
            new Keyframes(0.58f, -0.38f, -0.172f),
            false,
            GripRollMode.JAW_TO_WORLD_UP,
            true),

    SLASH(1,
            new Keyframes(1.02f, -0.18f, -0.589f),
            new Keyframes(0.28f, -0.06f, 0.138f),
            new Keyframes(-0.80f, 0.58f, 0.100f),
            new Keyframes(0.34f, -0.16f, -0.328f),
            true,
            GripRollMode.JAW_DERIVED_CUTTING_PLANE,
            false),

    THRUST(2,
            new Keyframes(0.0f, 0.0f, 0.0f),
            new Keyframes(0.52f, -0.20f, 0.08f),
            new Keyframes(-1.05f, 0.94f, -0.28f),
            new Keyframes(0.24f, -0.18f, -0.10f),
            false,
            GripRollMode.NONE,
            true);

    private final int id;
    private final Keyframes yaw;
    private final Keyframes shoulder;
    private final Keyframes elbow;
    private final Keyframes wrist;
    private final boolean yawMirrorsBySide;
    private final GripRollMode gripRollMode;
    private final boolean allowOppositeGripAxis;

    MechanicalArmAttackStyle(int id, Keyframes yaw, Keyframes shoulder, Keyframes elbow, Keyframes wrist,
                             boolean yawMirrorsBySide, GripRollMode gripRollMode,
                             boolean allowOppositeGripAxis) {
        this.id = id;
        this.yaw = yaw;
        this.shoulder = shoulder;
        this.elbow = elbow;
        this.wrist = wrist;
        this.yawMirrorsBySide = yawMirrorsBySide;
        this.gripRollMode = gripRollMode;
        this.allowOppositeGripAxis = allowOppositeGripAxis;
    }

    static MechanicalArmAttackStyle forRoot(MechanicalArmKinematics.RootState rs) {
        int sideOffset = rs.isLeft() ? 0 : 1;
        return byId((rs.sideIndex() * 2 + sideOffset) % values().length);
    }

    static MechanicalArmAttackStyle byId(int id) {
        for (MechanicalArmAttackStyle style : values()) {
            if (style.id == id) {
                return style;
            }
        }
        return THRUST;
    }

    int id() {
        return id;
    }

    float yawOffset(float progress, float side) {
        float value = sample(yaw, progress);
        return yawMirrorsBySide ? side * value : value;
    }

    float shoulderOffset(float progress) {
        return sample(shoulder, progress);
    }

    float elbowOffset(float progress) {
        return sample(elbow, progress);
    }

    float wristOffset(float progress) {
        return sample(wrist, progress);
    }

    boolean rollsGrip() {
        return gripRollMode != GripRollMode.NONE;
    }

    boolean derivesGripUpFromJawAndBlade() {
        return gripRollMode == GripRollMode.JAW_DERIVED_CUTTING_PLANE;
    }

    boolean allowOppositeGripAxis() {
        return allowOppositeGripAxis;
    }

    Vector3f preferredJaw(float side) {
        return switch (gripRollMode) {
            case JAW_TO_WORLD_UP -> new Vector3f(0.0f, 1.0f, 0.0f);
            case JAW_DERIVED_CUTTING_PLANE -> new Vector3f(side, 0.0f, 0.0f);
            case NONE -> new Vector3f(side, 0.0f, 0.0f);
        };
    }

    Vector3f fallbackJaw(float side) {
        return switch (gripRollMode) {
            case JAW_TO_WORLD_UP -> new Vector3f(side, 0.0f, 0.0f);
            case JAW_DERIVED_CUTTING_PLANE, NONE -> new Vector3f(0.0f, 1.0f, 0.0f);
        };
    }

    private static float sample(Keyframes keys, float progress) {
        if (progress < 0.40f) {
            return Mth.lerp(smoothStep(progress / 0.40f), 0.0f, keys.windup());
        }
        if (progress < 0.50f) {
            float t = Mth.clamp((progress - 0.40f) / 0.10f, 0.0f, 1.0f);
            return Mth.lerp(t * t, keys.windup(), keys.contact());
        }
        if (progress < 0.72f) {
            float t = Mth.clamp((progress - 0.50f) / 0.22f, 0.0f, 1.0f);
            return Mth.lerp(1.0f - (1.0f - t) * (1.0f - t), keys.contact(), keys.follow());
        }
        return Mth.lerp(smoothStep((progress - 0.72f) / 0.28f), keys.follow(), 0.0f);
    }

    private static float smoothStep(float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        return clamped * clamped * (3.0f - 2.0f * clamped);
    }

    private enum GripRollMode {
        NONE,
        JAW_TO_WORLD_UP,
        JAW_DERIVED_CUTTING_PLANE
    }

    private record Keyframes(float windup, float contact, float follow) {}
}
