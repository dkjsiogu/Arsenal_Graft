package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;

/** GOVERN：刻痕免疫膜每 tick 记忆当前最高压力并优先治理它，自适应而非固定减压。 */
public final class ImmuneMemoryGovernorBehavior implements OrganBehavior {

    private static final String SOURCE = "immune_memory";
    private static final double RELIEF_PER_TICK = 1.0D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.GOVERN;
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 同时监听四压力并输出至少一种治理。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.HEAT)
                    && profile.listens().contains(BodySignal.REJECTION)
                    && profile.listens().contains(BodySignal.ARCANE_PRESSURE)
                    && profile.listens().contains(BodySignal.NEURAL_OVERLOAD)
                    && (profile.outputs().contains(BodySignal.COOLING)
                    || profile.outputs().contains(BodySignal.SUPPRESSION)
                    || profile.outputs().contains(BodySignal.STABILIZING))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        BodyPressure highest = null;
        double strongest = 0.0D;
        for (BodyPressure pressure : BodyPressure.values()) {
            double strength = network.read(pressure.signal())
                    .filter(value -> !SOURCE.equals(value.source()))
                    .map(BodySignalValue::strength)
                    .orElse(0.0D);
            if (strength > strongest) {
                strongest = strength;
                highest = pressure;
            }
        }
        if (highest == null || strongest <= 0.0D) {
            return;
        }
        reducePressure(network, highest, Math.min(RELIEF_PER_TICK, strongest));
    }

    private static void reducePressure(BodySignalNetwork network, BodyPressure pressure, double relief) {
        BodySignal signal = pressure.signal();
        Optional<BodySignalValue> current = network.read(signal);
        if (current.isEmpty()) {
            return;
        }
        governorPulse(network, pressure, Math.min(current.get().strength(), relief));
        double reduced = Math.max(0.0D, current.get().strength() - relief);
        if (reduced <= 0.0D) {
            network.clear(signal);
        } else if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(signal, reduced, current.get().source(), current.get().subject());
        } else {
            network.setState(signal, reduced, current.get().source(), current.get().subject());
        }
    }

    private static void governorPulse(BodySignalNetwork network, BodyPressure pressure, double strength) {
        switch (pressure) {
            case HEAT -> network.pulse(BodySignal.COOLING, Math.max(0.1D, strength), SOURCE, null);
            case REJECTION -> network.pulse(BodySignal.SUPPRESSION, Math.max(0.1D, strength), SOURCE, null);
            case ARCANE_PRESSURE -> network.pulse(BodySignal.STABILIZING, Math.max(0.1D, strength), SOURCE, null);
            default -> { }
        }
    }
}
