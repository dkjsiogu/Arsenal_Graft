package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;
import java.util.Collection;

/** SENSE：血泵心室把受击转成血液储备并自动回血，储备自然衰减。 */
public final class BloodReserveBehavior implements OrganBehavior {

    private static final String SOURCE = "blood_pump";
    private static final double STORE_PER_HIT = 1.0D;
    private static final double HEAL_PER_TICK = 0.4D;
    private static final double RESERVE_CAP = 10.0D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 声明输出 blood_reserve。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.BLOOD_RESERVE);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double reserve = network.read(BodySignal.BLOOD_RESERVE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        reserve = Math.min(RESERVE_CAP, reserve + pulseHits(network) * STORE_PER_HIT);
        double healed = 0.0D;
        if (context.player().getHealth() < context.player().getMaxHealth() && reserve > 0.0D) {
            healed = Math.min(HEAL_PER_TICK, reserve);
            context.player().heal((float) healed * com.arsenalgraft.rift.conquest.WorldPartBenefits.fixedHealing(context.player()));
            reserve -= healed;
        }
        if (reserve <= 0.0D) {
            network.clear(BodySignal.BLOOD_RESERVE);
            return;
        }
        network.setDecayingState(BodySignal.BLOOD_RESERVE, reserve, SOURCE, null);
    }

    private static double pulseHits(BodySignalNetwork network) {
        double total = 0.0D;
        for (BodySignalValue pulse : network.pulses(BodySignal.INCOMING_ATTACK)) {
            total += Math.max(0.0D, pulse.strength());
        }
        return total;
    }
}
