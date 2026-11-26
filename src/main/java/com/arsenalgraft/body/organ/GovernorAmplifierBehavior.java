package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.AmplifierEntry;
import com.arsenalgraft.body.AmplifierSolver;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * GOVERN：治理调速中枢——治理乘区的运行消费方。装在事件总线上的 {@code amplifies} 由
 * amplifier_pass.json 的放大规则消费(放大输出强度),治理减压没有事件总线,所以这条 GOVERN
 * 相位通道在这里把乘区直接算进运行减压:减压总量 = 平直 governors × M_governor。
 *
 * <p>它是元规则不是属性:单独站着是死的——matches 门控在 {@code amplifies.governor} 契约上,
 * 没有治理放大器时本通道零效果;M_governor 由同一个 {@link AmplifierSolver} 求解
 * (类目封顶 5.0),平直减压基数来自其它 governor 器官声明的 {@code governors}——
 * 没有基础治理件时同样零效果。base 的契约门槛与 {@code applyRuntimeGovernors} 一致
 * (listens 压力 + outputs 对应治理脉冲),叠加后总减压 = flat × M,不多算不漏算。</p>
 */
public final class GovernorAmplifierBehavior implements OrganBehavior {

    private static final String SOURCE = "governor_amplifier";
    private static final String BODY_LOAD_SOURCE = "body_load";
    private static final String GOVERNOR_CATEGORY = "governor";

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.GOVERN;
    }

    @Override
    public int priority() {
        return 15;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 声明了 governor 类目的放大(治理乘区)。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.amplifies().containsKey(GOVERNOR_CATEGORY)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double multiplier = governorMultiplierForContext(context);
        if (multiplier <= 1.0D) {
            return;
        }
        Map<BodyPressure, Double> flat = runtimeReliefBase(context.profiles());
        int regulated = 0;
        for (BodyPressure pressure : BodyPressure.values()) {
            double base = flat.getOrDefault(pressure, 0.0D);
            if (base <= 0.0D) {
                continue;
            }
            Optional<BodySignalValue> current = network.read(pressure.signal());
            if (current.isEmpty() || BODY_LOAD_SOURCE.equals(current.get().source())) {
                continue;
            }
            regulated += relieve(network, pressure, current.get(), base * (multiplier - 1.0D));
        }
        if (regulated > 0 && context.player() != null) {
            PlayerBodySignalRuntime.logSnapshot(context.player(), "governor_amplifier");
        }
    }

    private static double governorMultiplierForContext(@Nonnull BodyContext context) {
        if (context.player() != null) {
            var modifications = context.player()
                    .getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .getAllModifications();
            return governorMultiplierFromInstalled(modifications);
        }
        if (context.body() instanceof com.arsenalgraft.entity.BodyHostEntity host) {
            return governorMultiplierFromInstalled(host.modificationInventory().getAllModifications());
        }
        return governorMultiplier(context.profiles());
    }

    static double governorMultiplierFromInstalled(
            @Nonnull Collection<com.arsenalgraft.api.InstalledModification> modifications) {
        List<AmplifierEntry> entries = new ArrayList<>();
        for (var mod : modifications) {
            if (!mod.isActive()) {
                continue;
            }
            var template = mod.getTemplate();
            if (template == null) {
                continue;
            }
            ModificationBodyProfile profile = template.getBodyProfile();
            if (profile.amplifies().isEmpty()) {
                continue;
            }
            String selfClass = profile.selfClass();
            int level = mod.getLevel();
            for (var amplification : profile.amplifies().entrySet()) {
                entries.add(new AmplifierEntry(amplification.getKey(), amplification.getValue(),
                        selfClass, level));
            }
        }
        return AmplifierSolver.solve(entries).getOrDefault(GOVERNOR_CATEGORY, 1.0D);
    }

    static double governorMultiplier(@Nonnull Collection<ModificationBodyProfile> profiles) {
        List<AmplifierEntry> entries = new ArrayList<>();
        for (ModificationBodyProfile profile : profiles) {
            if (profile.amplifies().isEmpty()) {
                continue;
            }
            String selfClass = profile.selfClass();
            for (var amplification : profile.amplifies().entrySet()) {
                entries.add(new AmplifierEntry(amplification.getKey(), amplification.getValue(),
                        selfClass, 1));
            }
        }
        return AmplifierSolver.solve(entries).getOrDefault(GOVERNOR_CATEGORY, 1.0D);
    }

    /**
     * 纯函数：复刻 {@code applyRuntimeGovernors} 的平直减压基数(契约门槛一致):
     * 每个 pressure 累加所有符合"listens 压力 + outputs 治理脉冲"门槛的 profile 的 governors。
     */
    static Map<BodyPressure, Double> runtimeReliefBase(@Nonnull Collection<ModificationBodyProfile> profiles) {
        Map<BodyPressure, Double> relief = new EnumMap<>(BodyPressure.class);
        for (ModificationBodyProfile profile : profiles) {
            for (var entry : profile.governors().entrySet()) {
                BodyPressure pressure = entry.getKey();
                if (!profile.listens().contains(pressure.signal())) {
                    continue;
                }
                Optional<BodySignal> governorSignal = governorSignal(pressure);
                if (governorSignal.isPresent() && !profile.outputs().contains(governorSignal.get())) {
                    continue;
                }
                relief.merge(pressure, (double) Math.max(0, entry.getValue()), Double::sum);
            }
        }
        return relief;
    }

    private static int relieve(BodySignalNetwork network, BodyPressure pressure,
                               BodySignalValue current, double delta) {
        if (delta <= 0.0D || current.strength() <= 0.0D) {
            return 0;
        }
        double amount = Math.min(current.strength(), delta);
        governorPulse(network, pressure, amount);
        double reduced = current.strength() - amount;
        if (reduced <= 0.0D) {
            network.clear(pressure.signal());
        } else if (pressure.signal().lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(pressure.signal(), reduced, current.source(), current.subject());
        } else {
            network.setState(pressure.signal(), reduced, current.source(), current.subject());
        }
        return 1;
    }

    private static void governorPulse(BodySignalNetwork network, BodyPressure pressure, double strength) {
        switch (pressure) {
            case HEAT -> network.pulse(BodySignal.COOLING, Math.max(0.1D, strength), SOURCE, null);
            case REJECTION -> network.pulse(BodySignal.SUPPRESSION, Math.max(0.1D, strength), SOURCE, null);
            case ARCANE_PRESSURE -> network.pulse(BodySignal.STABILIZING, Math.max(0.1D, strength), SOURCE, null);
            default -> { }
        }
    }

    private static Optional<BodySignal> governorSignal(BodyPressure pressure) {
        return switch (pressure) {
            case HEAT -> Optional.of(BodySignal.COOLING);
            case REJECTION -> Optional.of(BodySignal.SUPPRESSION);
            case ARCANE_PRESSURE -> Optional.of(BodySignal.STABILIZING);
            case NEURAL_OVERLOAD -> Optional.empty();
        };
    }
}
