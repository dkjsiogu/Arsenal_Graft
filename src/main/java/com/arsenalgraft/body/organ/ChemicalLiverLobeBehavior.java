package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;

/** SENSE：化学肝叶把淋巴缓冲加工成稳定与冷却脉冲,并留下少量排异沉积。 */
public final class ChemicalLiverLobeBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "chemical_liver_lobe");

    private static final String SOURCE = "chemical_liver_lobe";
    private static final double PROCESS_PER_TICK = 0.5D;
    private static final double REJECTION_PER_PROCESS = 0.05D;
    private static final double REJECTION_CAP = 3.0D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 24;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    @Nonnull
    @Override
    public ResourceLocation behaviorId() {
        return BEHAVIOR_ID;
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return ModificationBodyProfile.hasBehavior(profiles, BEHAVIOR_ID);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        Optional<BodySignalValue> bufferValue = network.read(BodySignal.LYMPH_BUFFER);
        if (bufferValue.isEmpty() || bufferValue.get().strength() <= 0.0D) {
            return;
        }
        double processed = processStep(bufferValue.get().strength());
        network.pulse(BodySignal.STABILIZING, Math.max(0.1D, processed), SOURCE, null);
        network.pulse(BodySignal.COOLING, Math.max(0.1D, processed), SOURCE, null);
        double rejection = network.read(BodySignal.REJECTION)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        network.setState(BodySignal.REJECTION, raisedRejection(rejection), SOURCE, null);
        double remaining = Math.max(0.0D, bufferValue.get().strength() - processed);
        if (remaining <= 0.0D) {
            network.clear(BodySignal.LYMPH_BUFFER);
            return;
        }
        network.setDecayingState(BodySignal.LYMPH_BUFFER, remaining, SOURCE, null);
    }

    static double processStep(double buffer) {
        return Math.min(PROCESS_PER_TICK, Math.max(0.0D, buffer));
    }

    static double raisedRejection(double rejection) {
        return Math.min(REJECTION_CAP, rejection + REJECTION_PER_PROCESS);
    }
}
