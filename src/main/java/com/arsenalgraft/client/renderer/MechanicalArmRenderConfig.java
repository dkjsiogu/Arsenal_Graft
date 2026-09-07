package com.arsenalgraft.client.renderer;

import net.minecraft.util.Mth;

public final class MechanicalArmRenderConfig {

    public static final float DEFAULT_ANCHOR_X = 0.305f;
    public static final float DEFAULT_ANCHOR_Y = 0.100f;
    public static final float DEFAULT_ANCHOR_Z = 0.145f;
    public static final float DEFAULT_SIDE_SPACING = 0.100f;
    public static final float DEFAULT_VERTICAL_SPACING = -0.025f;
    public static final float DEFAULT_DEPTH_SPACING = 0.075f;
    public static final float DEFAULT_YAW_SPREAD = 50.0f;
    public static final float DEFAULT_OUTER_YAW_STEP = 12.0f;
    public static final float DEFAULT_ROLL = 0.0f;
    public static final float DEFAULT_OUTER_ROLL_STEP = 0.0f;
    public static final float DEFAULT_ARM_SCALE = 0.90f;
    public static final float DEFAULT_UPPER_LENGTH = 1.150f;
    public static final float DEFAULT_FOREARM_LENGTH = 1.050f;
    public static final float DEFAULT_WRIST_LENGTH = 0.250f;
    public static final float DEFAULT_TARGET_REACH = 2.200f;
    public static final float DEFAULT_TARGET_SIDE_LIMIT = 1.050f;
    public static final float DEFAULT_STRIKE_SIDE_OFFSET = 0.258f;
    public static final float DEFAULT_STRIKE_SIDE_LANE = 0.070f;
    public static final float DEFAULT_STRIKE_VERTICAL_LANE = 0.022f;
    public static final float DEFAULT_STRIKE_DEPTH_LANE = 0.084f;
    public static final float DEFAULT_PREVIEW_SWING = 0.32f;
    public static final int DEFAULT_PREVIEW_ARM_COUNT = 4;

    private static float anchorX = DEFAULT_ANCHOR_X;
    private static float anchorY = DEFAULT_ANCHOR_Y;
    private static float anchorZ = DEFAULT_ANCHOR_Z;
    private static float sideSpacing = DEFAULT_SIDE_SPACING;
    private static float verticalSpacing = DEFAULT_VERTICAL_SPACING;
    private static float depthSpacing = DEFAULT_DEPTH_SPACING;
    private static float yawSpread = DEFAULT_YAW_SPREAD;
    private static float outerYawStep = DEFAULT_OUTER_YAW_STEP;
    private static float roll = DEFAULT_ROLL;
    private static float outerRollStep = DEFAULT_OUTER_ROLL_STEP;
    private static float armScale = DEFAULT_ARM_SCALE;
    private static float strikeSideOffset = DEFAULT_STRIKE_SIDE_OFFSET;
    private static float strikeSideLane = DEFAULT_STRIKE_SIDE_LANE;
    private static float strikeVerticalLane = DEFAULT_STRIKE_VERTICAL_LANE;
    private static float strikeDepthLane = DEFAULT_STRIKE_DEPTH_LANE;

    private MechanicalArmRenderConfig() {}

    public static void reset() {
        anchorX = DEFAULT_ANCHOR_X;
        anchorY = DEFAULT_ANCHOR_Y;
        anchorZ = DEFAULT_ANCHOR_Z;
        sideSpacing = DEFAULT_SIDE_SPACING;
        verticalSpacing = DEFAULT_VERTICAL_SPACING;
        depthSpacing = DEFAULT_DEPTH_SPACING;
        yawSpread = DEFAULT_YAW_SPREAD;
        outerYawStep = DEFAULT_OUTER_YAW_STEP;
        roll = DEFAULT_ROLL;
        outerRollStep = DEFAULT_OUTER_ROLL_STEP;
        armScale = DEFAULT_ARM_SCALE;
        strikeSideOffset = DEFAULT_STRIKE_SIDE_OFFSET;
        strikeSideLane = DEFAULT_STRIKE_SIDE_LANE;
        strikeVerticalLane = DEFAULT_STRIKE_VERTICAL_LANE;
        strikeDepthLane = DEFAULT_STRIKE_DEPTH_LANE;
    }

    public static float anchorX() {
        return anchorX;
    }

    public static void setAnchorX(float value) {
        anchorX = clamp(value, 0.0f, 0.45f);
    }

    public static void setAnchorX(double value) {
        setAnchorX((float) value);
    }

    public static float anchorY() {
        return anchorY;
    }

    public static void setAnchorY(float value) {
        anchorY = clamp(value, -0.20f, 0.75f);
    }

    public static void setAnchorY(double value) {
        setAnchorY((float) value);
    }

    public static float anchorZ() {
        return anchorZ;
    }

    public static void setAnchorZ(float value) {
        anchorZ = clamp(value, -0.05f, 0.45f);
    }

    public static void setAnchorZ(double value) {
        setAnchorZ((float) value);
    }

    public static float sideSpacing() {
        return sideSpacing;
    }

    public static void setSideSpacing(float value) {
        sideSpacing = clamp(value, 0.0f, 0.18f);
    }

    public static void setSideSpacing(double value) {
        setSideSpacing((float) value);
    }

    public static float verticalSpacing() {
        return verticalSpacing;
    }

    public static void setVerticalSpacing(float value) {
        verticalSpacing = clamp(value, -0.05f, 0.20f);
    }

    public static void setVerticalSpacing(double value) {
        setVerticalSpacing((float) value);
    }

    public static float depthSpacing() {
        return depthSpacing;
    }

    public static void setDepthSpacing(float value) {
        depthSpacing = clamp(value, -0.05f, 0.10f);
    }

    public static void setDepthSpacing(double value) {
        setDepthSpacing((float) value);
    }

    public static float yawSpread() {
        return yawSpread;
    }

    public static void setYawSpread(float value) {
        yawSpread = clamp(value, 0.0f, 60.0f);
    }

    public static void setYawSpread(double value) {
        setYawSpread((float) value);
    }

    public static float outerYawStep() {
        return outerYawStep;
    }

    public static void setOuterYawStep(float value) {
        outerYawStep = clamp(value, 0.0f, 25.0f);
    }

    public static void setOuterYawStep(double value) {
        setOuterYawStep((float) value);
    }

    public static float roll() {
        return roll;
    }

    public static void setRoll(float value) {
        roll = clamp(value, -20.0f, 20.0f);
    }

    public static void setRoll(double value) {
        setRoll((float) value);
    }

    public static float outerRollStep() {
        return outerRollStep;
    }

    public static void setOuterRollStep(float value) {
        outerRollStep = clamp(value, -12.0f, 12.0f);
    }

    public static void setOuterRollStep(double value) {
        setOuterRollStep((float) value);
    }

    public static float armScale() {
        return armScale;
    }

    public static void setArmScale(float value) {
        armScale = clamp(value, 0.55f, 1.65f);
    }

    public static void setArmScale(double value) {
        setArmScale((float) value);
    }

    public static float upperLength() {
        return DEFAULT_UPPER_LENGTH * armScale;
    }

    public static float forearmLength() {
        return DEFAULT_FOREARM_LENGTH * armScale;
    }

    public static float wristLength() {
        return DEFAULT_WRIST_LENGTH * armScale;
    }

    public static float targetReach() {
        return DEFAULT_TARGET_REACH * armScale;
    }

    public static float targetSideLimit() {
        return DEFAULT_TARGET_SIDE_LIMIT * armScale;
    }

    public static float strikeSideOffset() {
        return strikeSideOffset;
    }

    public static void setStrikeSideOffset(float value) {
        strikeSideOffset = clamp(value, 0.0f, 0.45f);
    }

    public static void setStrikeSideOffset(double value) {
        setStrikeSideOffset((float) value);
    }

    public static float strikeSideLane() {
        return strikeSideLane;
    }

    public static void setStrikeSideLane(float value) {
        strikeSideLane = clamp(value, 0.0f, 0.16f);
    }

    public static void setStrikeSideLane(double value) {
        setStrikeSideLane((float) value);
    }

    public static float strikeVerticalLane() {
        return strikeVerticalLane;
    }

    public static void setStrikeVerticalLane(float value) {
        strikeVerticalLane = clamp(value, -0.08f, 0.12f);
    }

    public static void setStrikeVerticalLane(double value) {
        setStrikeVerticalLane((float) value);
    }

    public static float strikeDepthLane() {
        return strikeDepthLane;
    }

    public static void setStrikeDepthLane(float value) {
        strikeDepthLane = clamp(value, 0.0f, 0.18f);
    }

    public static void setStrikeDepthLane(double value) {
        setStrikeDepthLane((float) value);
    }

    private static float clamp(float value, float min, float max) {
        return Mth.clamp(value, min, max);
    }
}
