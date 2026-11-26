package com.arsenalgraft.client.chrono;

import com.arsenalgraft.config.ArsenalConfig;

/** 二阶阻尼弹簧镜头震动求解器：为重击、过热与巨构展开提供可配置的物理打击感。 */
public final class CameraSpringShake {

    private static final float STIFFNESS = 190.0F;
    private static final float DAMPING = 17.0F;
    private static final float MAX_OFFSET = 4.5F;

    private static float pitchPos;
    private static float pitchVel;
    private static float yawPos;
    private static float yawVel;
    private static float rollPos;
    private static float rollVel;

    private CameraSpringShake() {}

    public static void impulse(float pitchKick, float yawKick, float rollKick) {
        float scale = (float) ArsenalConfig.cameraShakeIntensity();
        if (scale <= 0.001F) return;
        pitchVel += pitchKick * 12.0F * scale;
        yawVel += yawKick * 12.0F * scale;
        rollVel += rollKick * 12.0F * scale;
    }

    public static void step(float dtSeconds) {
        float dt = Math.min(0.05F, Math.max(0.0F, dtSeconds));
        if (dt <= 0.0F) return;
        float[] p = integrate(pitchPos, pitchVel, dt);
        pitchPos = p[0]; pitchVel = p[1];
        float[] y = integrate(yawPos, yawVel, dt);
        yawPos = y[0]; yawVel = y[1];
        float[] r = integrate(rollPos, rollVel, dt);
        rollPos = r[0]; rollVel = r[1];
    }

    public static float pitchOffset() { return pitchPos; }
    public static float yawOffset() { return yawPos; }
    public static float rollOffset() { return rollPos; }

    public static boolean active() {
        return Math.abs(pitchPos) > 0.002F || Math.abs(pitchVel) > 0.002F
                || Math.abs(yawPos) > 0.002F || Math.abs(yawVel) > 0.002F
                || Math.abs(rollPos) > 0.002F || Math.abs(rollVel) > 0.002F;
    }

    public static void reset() {
        pitchPos = pitchVel = yawPos = yawVel = rollPos = rollVel = 0.0F;
    }

    private static float[] integrate(float pos, float vel, float dt) {
        float accel = -STIFFNESS * pos - DAMPING * vel;
        vel += accel * dt;
        pos += vel * dt;
        pos = Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, pos));
        if (Math.abs(pos) < 0.001F && Math.abs(vel) < 0.001F) {
            return new float[]{0.0F, 0.0F};
        }
        return new float[]{pos, vel};
    }
}
