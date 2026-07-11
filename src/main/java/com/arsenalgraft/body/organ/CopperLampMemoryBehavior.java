package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;

/**
 * HUB：铜灯记忆肺把身体姿态/威胁/压力锁存为可读状态（sleep/cruise/guard/flare）。
 *
 * <p>器官按契约而非 ID 匹配：任何"监听姿态与来袭、输出变量/诊断痕迹与至少一种调节脉冲"
 * 的激活部件都能参与，datapack 部件可平替官方铜灯。</p>
 */
public final class CopperLampMemoryBehavior implements OrganBehavior {

    private static final String SOURCE = "copper_lamp_memory";

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.HUB;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return !memoryLungs(context.profiles()).isEmpty();
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        int pulses = record(context.network(), context.profiles());
        if (pulses > 0 && context.player() != null) {
            PlayerBodySignalRuntime.logSnapshot(context.player(), "copper_lamp_memory");
        }
    }

    /**
     * Records the copper lamp memory lung's latched body state.
     *
     * @param network Body signal network to update.
     * @param profiles Active body profiles.
     * @return Number of fixed-state output pulses emitted.
     */
    public static int record(@Nonnull BodySignalNetwork network,
                             @Nonnull Collection<ModificationBodyProfile> profiles) {
        Collection<ModificationBodyProfile> memoryLungs = memoryLungs(profiles);
        if (memoryLungs.isEmpty()) {
            return 0;
        }

        double stance = network.read(BodySignal.COMBAT_STANCE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double incoming = pulseStrength(network, BodySignal.INCOMING_ATTACK);
        double heat = signalStrengthExcluding(network, BodySignal.HEAT, SOURCE);
        double rejection = signalStrengthExcluding(network, BodySignal.REJECTION, SOURCE);
        double arcane = signalStrengthExcluding(network, BodySignal.ARCANE_PRESSURE, SOURCE);
        double neural = signalStrengthExcluding(network, BodySignal.NEURAL_OVERLOAD, SOURCE);
        double stress = Math.max(incoming, Math.max(Math.max(heat, rejection), Math.max(arcane, neural)));
        if (stance <= 0.0D && incoming <= 0.0D && stress <= 0.0D) {
            clearOverload(network);
            return 0;
        }

        EnumSet<BodySignal> outputs = memoryOutputs(memoryLungs);
        String previousLatch = network.read(BodySignal.SIGNAL_VARIABLE)
                .filter(value -> SOURCE.equals(value.source()))
                .map(BodySignalValue::subject)
                .orElse("");
        String latch = latchFor(stance, incoming, stress, neural);
        boolean transition = !latch.equals(previousLatch) || incoming > 0.0D;
        double traceStrength = Math.min(8.0D, Math.max(1.0D, stance + incoming + stress));
        network.setState(BodySignal.SIGNAL_VARIABLE, traceStrength, SOURCE, latch);
        network.setDecayingState(BodySignal.DIAGNOSTIC_TRACE, traceStrength,
                SOURCE, "oxidation:" + oxidationBand(traceStrength));

        int emitted = 0;
        emitted += emitMemoryPulse(network, outputs, fixedGovernorSignal(latch),
                Math.max(0.5D, Math.min(3.0D, traceStrength * 0.5D)), latch);
        if (transition && outputs.contains(BodySignal.HEAT)
                && ("guard".equals(latch) || "flare".equals(latch))) {
            emitHeat(network, "flare".equals(latch) ? 0.75D : 0.35D, latch);
        }
        if (transition && outputs.contains(BodySignal.NEURAL_OVERLOAD)
                && ("flare".equals(latch) || neural >= 3.0D || incoming >= 3.0D)) {
            network.setState(BodySignal.NEURAL_OVERLOAD, Math.max(1.0D, Math.min(4.0D, traceStrength * 0.4D)),
                    SOURCE, latch);
        } else if (!"flare".equals(latch)) {
            clearOverload(network);
        }
        return emitted;
    }

    private static Collection<ModificationBodyProfile> memoryLungs(Collection<ModificationBodyProfile> profiles) {
        Collection<ModificationBodyProfile> matches = new ArrayList<>();
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.COMBAT_STANCE)
                    && profile.listens().contains(BodySignal.INCOMING_ATTACK)
                    && profile.outputs().contains(BodySignal.SIGNAL_VARIABLE)
                    && profile.outputs().contains(BodySignal.DIAGNOSTIC_TRACE)
                    && (profile.outputs().contains(BodySignal.COOLING)
                    || profile.outputs().contains(BodySignal.SUPPRESSION)
                    || profile.outputs().contains(BodySignal.STABILIZING))) {
                matches.add(profile);
            }
        }
        return matches;
    }

    private static EnumSet<BodySignal> memoryOutputs(Collection<ModificationBodyProfile> profiles) {
        EnumSet<BodySignal> outputs = EnumSet.noneOf(BodySignal.class);
        for (ModificationBodyProfile profile : profiles) {
            outputs.addAll(profile.outputs());
        }
        return outputs;
    }

    private static double signalStrengthExcluding(BodySignalNetwork network, BodySignal signal, String source) {
        return network.read(signal)
                .filter(value -> !source.equals(value.source()))
                .map(BodySignalValue::strength)
                .orElse(0.0D);
    }

    private static double pulseStrength(BodySignalNetwork network, BodySignal signal) {
        double total = 0.0D;
        for (BodySignalValue pulse : network.pulses(signal)) {
            total += Math.max(0.0D, pulse.strength());
        }
        return total;
    }

    private static String latchFor(double stance, double incoming, double stress, double neural) {
        if (neural >= 3.0D || incoming >= 3.0D || stress >= 5.0D) {
            return "flare";
        }
        if (incoming > 0.0D || stance >= 0.7D || stress >= 2.0D) {
            return "guard";
        }
        if (stance <= 0.15D && stress <= 0.5D) {
            return "sleep";
        }
        return "cruise";
    }

    private static String oxidationBand(double strength) {
        if (strength >= 5.0D) {
            return "weathered";
        }
        if (strength >= 2.5D) {
            return "exposed";
        }
        return "fresh";
    }

    private static BodySignal fixedGovernorSignal(String latch) {
        return switch (latch) {
            case "sleep" -> BodySignal.SUPPRESSION;
            case "guard" -> BodySignal.STABILIZING;
            case "flare" -> BodySignal.COOLING;
            default -> BodySignal.SUPPRESSION;
        };
    }

    private static int emitMemoryPulse(BodySignalNetwork network, EnumSet<BodySignal> outputs,
                                       BodySignal signal, double strength, String subject) {
        if (!outputs.contains(signal)) {
            return 0;
        }
        network.pulse(signal, strength, SOURCE, subject);
        return 1;
    }

    private static void emitHeat(BodySignalNetwork network, double strength, String latch) {
        Optional<BodySignalValue> current = network.read(BodySignal.HEAT);
        if (current.isPresent() && !SOURCE.equals(current.get().source())) {
            return;
        }
        network.addDecayingState(BodySignal.HEAT, strength, SOURCE, latch);
    }

    private static void clearOverload(BodySignalNetwork network) {
        network.read(BodySignal.NEURAL_OVERLOAD)
                .filter(value -> SOURCE.equals(value.source()))
                .ifPresent(ignored -> network.clear(BodySignal.NEURAL_OVERLOAD));
    }
}
