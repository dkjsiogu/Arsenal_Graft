package com.arsenalgraft.entity;

import com.arsenalgraft.body.BodyControlMode;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLink;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Signal-level combat stance driver for non-player Body hosts. */
public final class BodyHostCombatBrain {
    private static final String AI_SOURCE = "body_host_ai";
    private static final String SENSOR_SOURCE = "body_host_sensor";
    private static final String VIBRATION_SOURCE = "body_host_vibration";
    private static final String NEURAL_LINK_SOURCE = "neural_link";
    private static final List<BodySignal> NEURAL_LINK_SIGNALS =
            List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE);

    private BodyHostCombatBrain() {
    }

    /**
     * Advances the host's autonomous combat stance once.
     *
     * @param network Host-local signal network.
     * @param profiles Active installed organ profiles.
     * @param host Host profile that owns the network.
     * @param targetSubject Entity subject selected by the host sensor, or null when no target is visible.
     * @param threatScore Target threat score in the range 0..1.
     * @param stage Host health stage; enraged/desperate intensify the stance.
     * @return Summary of emitted autonomous signals.
     */
    @Nonnull
    public static Result tick(@Nonnull BodySignalNetwork network,
                              @Nonnull Collection<ModificationBodyProfile> profiles,
                              @Nonnull BodyHostProfile host,
                              @Nullable String targetSubject,
                              double threatScore,
                              @Nonnull HealthStage stage) {
        if (host.controlMode() != BodyControlMode.COMBAT_STANCE_AI || profiles.isEmpty()) {
            return Result.idle();
        }

        Optional<String> linkedTarget = linkedTargetSubject(network, profiles);
        boolean localTargetAvailable = hasTarget(targetSubject);
        boolean linkedTargetAvailable = linkedTarget.isPresent();
        double stanceStrength = localTargetAvailable || linkedTargetAvailable ? 1.0 : 0.25;
        // 受压/濒死阶段姿态更强:视觉与压力读数都会反映到战斗强度上。
        if (stage != HealthStage.NORMAL) {
            stanceStrength = Math.min(1.0, stanceStrength + (stage == HealthStage.DESPERATE ? 0.35 : 0.2));
        }
        network.setState(BodySignal.COMBAT_STANCE, stanceStrength, AI_SOURCE, host.type().id());
        if (!localTargetAvailable && !linkedTargetAvailable) {
            return new Result(stanceStrength, false, 0, 0, 0);
        }

        boolean targetLocked = false;
        String effectiveTarget = linkedTarget.orElse(targetSubject);
        boolean vibrationSensor = hasVibrationSensor(profiles);
        if (localTargetAvailable && hasTargetSensor(profiles)) {
            String sensorSource = vibrationSensor ? VIBRATION_SOURCE : SENSOR_SOURCE;
            double clampedThreat = clampThreat(threatScore);
            network.setState(BodySignal.TARGET_LOCK, 1.0, sensorSource, targetSubject);
            network.setState(BodySignal.THREAT_SCORE, clampedThreat, sensorSource, targetSubject);
            if (vibrationSensor) {
                network.setState(BodySignal.VIBRATION_MAP, Math.max(0.1, clampedThreat),
                        VIBRATION_SOURCE, targetSubject);
                if (PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.NEURAL_OVERLOAD)) {
                    network.setState(BodySignal.NEURAL_OVERLOAD, Math.max(0.25, 1.0 - clampedThreat),
                            VIBRATION_SOURCE, targetSubject);
                }
            }
            targetLocked = true;
            effectiveTarget = targetSubject;
        } else if (linkedTargetAvailable) {
            targetLocked = true;
        }

        int castRequests = 0;
        if (targetLocked && PlayerBodySignalRuntime.hasActiveSignalContract(profiles, BodySignal.CAST_REQUEST,
                BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE)) {
            castRequests = Math.max(1, countCastActuators(profiles));
            network.pulse(BodySignal.CAST_REQUEST, castRequests, AI_SOURCE, effectiveTarget);
            PlayerBodySignalRuntime.recordSpellChannels(network, castRequests);
            PlayerBodySignalRuntime.recordVoidAspectCast(network, castRequests, effectiveTarget);
            PlayerBodySignalRuntime.recordSpellSignatureEchoes(network, profiles);
        }

        int attackRequests = 0;
        if (targetLocked && PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.ATTACK_REQUEST)) {
            attackRequests = Math.max(1, countOutput(profiles, BodySignal.ATTACK_REQUEST));
            PlayerBodySignalRuntime.recordAttackRequest(network, attackRequests, effectiveTarget);
        }

        int secondaryAttacks = 0;
        if (attackRequests > 0 && PlayerBodySignalRuntime.hasActiveSignalContract(profiles,
                BodySignal.ATTACK_REQUEST, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT)) {
            secondaryAttacks = Math.max(1, countAttackActuators(profiles));
        }

        // 多阶段:濒死阶段把每一路信号都抬高(全力反扑),代价由 BodyHostEntity 以更高
        // 导航速度 + 更重的 HEAT 体现;受压阶段只加进攻通道。
        if (stage == HealthStage.DESPERATE) {
            if (attackRequests > 0) {
                attackRequests += 1;
                secondaryAttacks += 1;
            }
            if (castRequests > 0) {
                castRequests += 1;
            }
            network.addDecayingState(BodySignal.HEAT, 2.0, AI_SOURCE, effectiveTarget);
        } else if (stage == HealthStage.ENRAGED && attackRequests > 0) {
            attackRequests += 1;
        }

        return new Result(stanceStrength, targetLocked, castRequests, attackRequests, secondaryAttacks);
    }

    private static boolean hasTarget(@Nullable String targetSubject) {
        return targetSubject != null && !targetSubject.isBlank();
    }

    private static int countOutput(Collection<ModificationBodyProfile> profiles, BodySignal output) {
        int count = 0;
        for (ModificationBodyProfile profile : profiles) {
            if (profile.outputs().contains(output)) {
                count++;
            }
        }
        return count;
    }

    private static int countAttackActuators(Collection<ModificationBodyProfile> profiles) {
        int count = 0;
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.ATTACK_REQUEST)
                    && profile.outputs().contains(BodySignal.SECONDARY_ATTACK)) {
                count++;
            }
        }
        return count;
    }

    private static int countCastActuators(Collection<ModificationBodyProfile> profiles) {
        int count = 0;
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.CAST_REQUEST)
                    && profile.outputs().contains(BodySignal.SPELL_SIGNATURE)) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasTargetSensor(Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalContract(profiles, BodySignal.COMBAT_STANCE,
                BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE);
    }

    private static boolean hasVibrationSensor(Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalContract(profiles, BodySignal.COMBAT_STANCE,
                BodySignal.VIBRATION_MAP, BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE);
    }

    private static Optional<String> linkedTargetSubject(BodySignalNetwork network,
                                                        Collection<ModificationBodyProfile> profiles) {
        if (!BodySignalLink.supportsStableRelay(profiles, BodySignal.TARGET_LOCK, NEURAL_LINK_SIGNALS)) {
            return Optional.empty();
        }
        return network.read(BodySignal.TARGET_LOCK)
                .filter(value -> value.source() != null && value.source().startsWith(NEURAL_LINK_SOURCE))
                .map(value -> value.subject())
                .filter(BodyHostCombatBrain::hasTarget);
    }

    private static double clampThreat(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    public record Result(
            double stanceStrength,
            boolean targetLocked,
            int castRequests,
            int attackRequests,
            int secondaryAttacks
    ) {
        public static Result idle() {
            return new Result(0.0, false, 0, 0, 0);
        }

        public boolean acted() {
            return targetLocked || castRequests > 0 || attackRequests > 0 || secondaryAttacks > 0;
        }
    }
}
