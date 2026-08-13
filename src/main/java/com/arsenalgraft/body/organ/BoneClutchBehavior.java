package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nonnull;
import java.util.Collection;

/** GOVERN：骨骼离合器在高热/神经过载时让攻击传动脱挡(攻击变慢但身体不崩)并发冷却脉冲。 */
public final class BoneClutchBehavior implements OrganBehavior {

    private static final String SOURCE = "bone_clutch";
    private static final ResourceLocation CLUTCH_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "bone_clutch");
    private static final double OVERLOAD_THRESHOLD = 3.0D;
    private static final double ATTACK_SPEED_PENALTY = -0.5D;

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

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.MECHANICAL
                        && profile.role() == BodyOrganRole.GOVERNOR
                        && profile.stage() == BodyStage.MID
                        && profile.listens().size() == 2
                        && profile.listens().contains(BodySignal.HEAT)
                        && profile.listens().contains(BodySignal.NEURAL_OVERLOAD)
                        && profile.outputs().size() == 1
                        && profile.outputs().contains(BodySignal.COOLING));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double heat = network.read(BodySignal.HEAT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double overload = network.read(BodySignal.NEURAL_OVERLOAD)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (shouldClutch(heat, overload)) {
            applyClutch(context.player());
            network.pulse(BodySignal.COOLING, clutchPulse(heat, overload), SOURCE, null);
        } else {
            removeClutch(context.player());
        }
    }

    static boolean shouldClutch(double heat, double neuralOverload) {
        return heat >= OVERLOAD_THRESHOLD || neuralOverload >= OVERLOAD_THRESHOLD;
    }

    static double clutchPulse(double heat, double neuralOverload) {
        double excess = Math.max(heat, neuralOverload) - OVERLOAD_THRESHOLD;
        return Math.max(0.1D, Math.min(2.0D, excess));
    }

    private static void applyClutch(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (instance == null) {
            return;
        }
        instance.removeModifier(CLUTCH_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                CLUTCH_MODIFIER_ID, ATTACK_SPEED_PENALTY, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeClutch(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (instance != null) {
            instance.removeModifier(CLUTCH_MODIFIER_ID);
        }
    }
}
