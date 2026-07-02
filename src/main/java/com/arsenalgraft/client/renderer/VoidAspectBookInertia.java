package com.arsenalgraft.client.renderer;

import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@OnlyIn(Dist.CLIENT)
public final class VoidAspectBookInertia {
    private static final float BODY_STIFFNESS = 0.17f;
    private static final float BODY_DAMPING = 0.72f;
    private static final float ROT_STIFFNESS = 0.16f;
    private static final float ROT_DAMPING = 0.70f;
    private static final float AIM_STIFFNESS = 0.24f;
    private static final float AIM_DAMPING = 0.68f;
    private static final Map<Integer, PlayerState> PLAYERS = new ConcurrentHashMap<>();
    private static final Map<Long, AimState> AIMS = new ConcurrentHashMap<>();

    private VoidAspectBookInertia() {
    }

    public static void tick(AbstractClientPlayer player) {
        PlayerState state = PLAYERS.computeIfAbsent(player.getId(), id -> new PlayerState());
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        float yRot = player.getYRot();
        if (!state.init) {
            state.lastX = x;
            state.lastY = y;
            state.lastZ = z;
            state.lastYRot = yRot;
            state.init = true;
            return;
        }

        double vWorldX = x - state.lastX;
        double vWorldY = y - state.lastY;
        double vWorldZ = z - state.lastZ;
        state.lastX = x;
        state.lastY = y;
        state.lastZ = z;

        double yawRad = Math.toRadians(yRot);
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        float vForward = (float) (vWorldX * fx + vWorldZ * fz);
        float vRight = (float) (vWorldX * (-fz) + vWorldZ * fx);
        float vUp = (float) vWorldY;
        float aForward = vForward - state.lastVForward;
        float aRight = vRight - state.lastVRight;
        float aUp = vUp - state.lastVUp;
        float turnDegrees = degreesDifference(state.lastYRot, yRot);
        state.lastVForward = vForward;
        state.lastVRight = vRight;
        state.lastVUp = vUp;
        state.lastYRot = yRot;

        state.previous = state.current.copy();
        stepBody(state.current, new Driver(vForward, vRight, vUp, aForward, aRight, aUp, turnDegrees));
    }

    public static Motion motion(int playerId, int index, int count, float partialTick) {
        PlayerState state = PLAYERS.get(playerId);
        if (state == null) {
            return Motion.NONE;
        }
        return sampleBody(state.previous, state.current, index, count, partialTick);
    }

    public static Aim aim(int playerId, int slot, float rawYawDegrees, float rawPitchDegrees,
                          float rawStrength, long gameTime, float partialTick) {
        AimState state = AIMS.computeIfAbsent(aimKey(playerId, slot), key -> new AimState());
        if (!state.init) {
            state.yawDegrees = rawYawDegrees;
            state.pitchDegrees = rawPitchDegrees;
            state.strength = 0.0f;
            state.previousYawDegrees = rawYawDegrees;
            state.previousPitchDegrees = rawPitchDegrees;
            state.previousStrength = 0.0f;
            state.lastGameTime = gameTime - 1L;
            state.init = true;
        }
        if (state.lastGameTime != gameTime) {
            state.previousYawDegrees = state.yawDegrees;
            state.previousPitchDegrees = state.pitchDegrees;
            state.previousStrength = state.strength;
            stepAim(state, rawYawDegrees, rawPitchDegrees, clamp(rawStrength));
            state.lastGameTime = gameTime;
        }
        return new Aim(
                lerp(partialTick, state.previousYawDegrees, state.yawDegrees),
                lerp(partialTick, state.previousPitchDegrees, state.pitchDegrees),
                clamp(lerp(partialTick, state.previousStrength, state.strength))
        );
    }

    public static void retainOnly(Collection<Integer> playerIds) {
        PLAYERS.keySet().retainAll(playerIds);
        AIMS.keySet().removeIf(key -> !playerIds.contains((int) (key >> 32)));
    }

    public static void clear() {
        PLAYERS.clear();
        AIMS.clear();
    }

    static void stepBody(BodyState state, Driver driver) {
        float targetX = clamp(driver.vRight() * -0.62f - driver.turnDegrees() * 0.004f, -0.24f, 0.24f);
        float targetY = clamp(driver.vUp() * -0.54f - Math.abs(driver.vForward()) * 0.035f, -0.18f, 0.16f);
        float targetZ = clamp(driver.vForward() * 0.66f, -0.18f, 0.30f);

        state.xVel += driver.aRight() * -1.65f - driver.turnDegrees() * 0.006f;
        state.yVel += driver.aUp() * -1.35f;
        state.zVel += driver.aForward() * 1.85f;
        SpringStep xStep = advance(state.x, targetX, state.xVel, BODY_STIFFNESS, BODY_DAMPING,
                -0.28f, 0.28f);
        state.x = xStep.value();
        state.xVel = xStep.velocity();
        SpringStep yStep = advance(state.y, targetY, state.yVel, BODY_STIFFNESS, BODY_DAMPING,
                -0.20f, 0.18f);
        state.y = yStep.value();
        state.yVel = yStep.velocity();
        SpringStep zStep = advance(state.z, targetZ, state.zVel, BODY_STIFFNESS, BODY_DAMPING,
                -0.22f, 0.34f);
        state.z = zStep.value();
        state.zVel = zStep.velocity();

        float targetYaw = clamp(driver.turnDegrees() * -0.72f + driver.vRight() * -34.0f, -18.0f, 18.0f);
        float targetPitch = clamp(driver.vForward() * 36.0f + driver.vUp() * -18.0f, -16.0f, 16.0f);
        float targetRoll = clamp(driver.vRight() * -24.0f + driver.turnDegrees() * -0.30f, -17.0f, 17.0f);
        state.yawVel += driver.turnDegrees() * -0.28f + driver.aRight() * -11.0f;
        state.pitchVel += driver.aForward() * 13.0f + driver.aUp() * -8.0f;
        state.rollVel += driver.aRight() * -16.0f + driver.turnDegrees() * -0.10f;
        SpringStep yawStep = advance(state.yawDegrees, targetYaw, state.yawVel,
                ROT_STIFFNESS, ROT_DAMPING, -22.0f, 22.0f);
        state.yawDegrees = yawStep.value();
        state.yawVel = yawStep.velocity();
        SpringStep pitchStep = advance(state.pitchDegrees, targetPitch, state.pitchVel,
                ROT_STIFFNESS, ROT_DAMPING, -20.0f, 20.0f);
        state.pitchDegrees = pitchStep.value();
        state.pitchVel = pitchStep.velocity();
        SpringStep rollStep = advance(state.rollDegrees, targetRoll, state.rollVel,
                ROT_STIFFNESS, ROT_DAMPING, -22.0f, 22.0f);
        state.rollDegrees = rollStep.value();
        state.rollVel = rollStep.velocity();

        float energyTarget = clamp(
                Math.abs(driver.aForward()) * 3.0f
                        + Math.abs(driver.aRight()) * 3.2f
                        + Math.abs(driver.aUp()) * 2.4f
                        + Math.abs(driver.turnDegrees()) * 0.035f,
                0.0f, 1.0f);
        state.energy += (energyTarget - state.energy) * 0.24f;
    }

    static Motion sampleBody(BodyState previous, BodyState current, int index, int count, float partialTick) {
        float center = (count - 1) * 0.5f;
        float lane = count <= 1 ? 0.0f : index - center;
        float side = Math.signum(lane);
        float absLane = Math.min(1.0f, Math.abs(lane));
        float x = lerp(partialTick, previous.x, current.x);
        float y = lerp(partialTick, previous.y, current.y);
        float z = lerp(partialTick, previous.z, current.z);
        float yaw = lerp(partialTick, previous.yawDegrees, current.yawDegrees);
        float pitch = lerp(partialTick, previous.pitchDegrees, current.pitchDegrees);
        float roll = lerp(partialTick, previous.rollDegrees, current.rollDegrees);
        float energy = clamp(lerp(partialTick, previous.energy, current.energy));

        Vector3f offset = new Vector3f(
                x * (0.78f + absLane * 0.28f) + side * energy * 0.010f,
                y * (0.84f + absLane * 0.12f),
                z * (0.76f + absLane * 0.24f)
        );
        return new Motion(offset,
                yaw * (0.82f + absLane * 0.20f) + side * roll * 0.18f,
                pitch * (0.88f + absLane * 0.10f),
                roll * (0.82f + absLane * 0.24f) - side * yaw * 0.12f,
                energy * (1.5f + absLane * 1.2f),
                energy * (0.018f + absLane * 0.012f),
                energy);
    }

    static void stepAim(AimState state, float rawYawDegrees, float rawPitchDegrees, float rawStrength) {
        if (rawStrength > 0.0f) {
            state.yawVel += degreesDifference(state.yawDegrees, rawYawDegrees) * AIM_STIFFNESS;
            state.pitchVel += (rawPitchDegrees - state.pitchDegrees) * AIM_STIFFNESS;
        }
        state.strengthVel += (rawStrength - state.strength) * 0.26f;
        state.yawVel = clamp(state.yawVel * AIM_DAMPING, -18.0f, 18.0f);
        state.pitchVel = clamp(state.pitchVel * AIM_DAMPING, -14.0f, 14.0f);
        state.strengthVel = clamp(state.strengthVel * 0.72f, -0.18f, 0.18f);
        state.yawDegrees += state.yawVel;
        state.pitchDegrees = clamp(state.pitchDegrees + state.pitchVel, -72.0f, 72.0f);
        state.strength = clamp(state.strength + state.strengthVel);
    }

    private static long aimKey(int playerId, int slot) {
        return ((long) playerId << 32) ^ (slot & 0xffffffffL);
    }

    private static SpringStep advance(float value, float target, float velocity, float stiffness, float damping,
                                      float minValue, float maxValue) {
        float nextVelocity = clamp((velocity + (target - value) * stiffness) * damping,
                minValue * 0.40f, maxValue * 0.40f);
        float next = clamp(value + nextVelocity, minValue, maxValue);
        if (next == minValue || next == maxValue) {
            nextVelocity *= 0.45f;
        }
        return new SpringStep(next, nextVelocity);
    }

    private static float degreesDifference(float from, float to) {
        float delta = (to - from) % 360.0f;
        if (delta >= 180.0f) {
            delta -= 360.0f;
        }
        if (delta < -180.0f) {
            delta += 360.0f;
        }
        return delta;
    }

    private static float clamp(float value) {
        return clamp(value, 0.0f, 1.0f);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float lerp(float partialTick, float previous, float current) {
        return previous + (current - previous) * partialTick;
    }

    static final class BodyState {
        float x, xVel;
        float y, yVel;
        float z, zVel;
        float yawDegrees, yawVel;
        float pitchDegrees, pitchVel;
        float rollDegrees, rollVel;
        float energy;

        BodyState copy() {
            BodyState copy = new BodyState();
            copy.x = x;
            copy.xVel = xVel;
            copy.y = y;
            copy.yVel = yVel;
            copy.z = z;
            copy.zVel = zVel;
            copy.yawDegrees = yawDegrees;
            copy.yawVel = yawVel;
            copy.pitchDegrees = pitchDegrees;
            copy.pitchVel = pitchVel;
            copy.rollDegrees = rollDegrees;
            copy.rollVel = rollVel;
            copy.energy = energy;
            return copy;
        }
    }

    static final class AimState {
        float yawDegrees;
        float yawVel;
        float pitchDegrees;
        float pitchVel;
        float strength;
        float strengthVel;
        float previousYawDegrees;
        float previousPitchDegrees;
        float previousStrength;
        long lastGameTime;
        boolean init;
    }

    private static final class PlayerState {
        BodyState previous = new BodyState();
        BodyState current = new BodyState();
        double lastX, lastY, lastZ;
        float lastVForward, lastVRight, lastVUp;
        float lastYRot;
        boolean init;
    }

    static record Driver(float vForward, float vRight, float vUp,
                         float aForward, float aRight, float aUp,
                         float turnDegrees) {
    }

    private record SpringStep(float value, float velocity) {
    }

    public record Motion(Vector3f offset, float yawDegrees, float pitchDegrees, float rollDegrees,
                         float pageFlutterDegrees, float beamSlack, float energy) {
        public static final Motion NONE = new Motion(new Vector3f(), 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f);
    }

    public record Aim(float yawDegrees, float pitchDegrees, float strength) {
    }
}
