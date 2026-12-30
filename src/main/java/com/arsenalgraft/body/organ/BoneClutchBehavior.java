package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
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

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "bone_clutch");

    private static final String SOURCE = "bone_clutch";
    public static final ResourceLocation CLUTCH_MODIFIER_ID =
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
        ServerPlayer player = context.player();
        if (player == null) {
            return false;
        }
        // 契约失配但仍残留减速修饰符时也放行一次 tick，确保彻底回收 -0.5 惩罚。
        return matchesContract(context.profiles()) || hasClutchModifier(player);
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
        ServerPlayer player = context.player();
        if (player == null) {
            return;
        }
        if (!matchesContract(context.profiles())) {
            removeClutch(player);
            return;
        }
        BodySignalNetwork network = context.network();
        double heat = network.read(BodySignal.HEAT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double overload = network.read(BodySignal.NEURAL_OVERLOAD)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (shouldClutch(heat, overload)) {
            applyClutch(player);
            network.pulse(BodySignal.COOLING, clutchPulse(heat, overload), SOURCE, null);
        } else {
            removeClutch(player);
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

    private static boolean hasClutchModifier(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        return instance != null && instance.hasModifier(CLUTCH_MODIFIER_ID);
    }

    public static void removeClutch(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (instance != null) {
            instance.removeModifier(CLUTCH_MODIFIER_ID);
        }
    }
}
