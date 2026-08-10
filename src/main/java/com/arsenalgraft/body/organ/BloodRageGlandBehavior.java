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

/** SENSE：血怒腺在低血且血泵没攒下储备时，受击脉冲触发短时攻击强化，给 blood_reserve 第二个消费者。 */
public final class BloodRageGlandBehavior implements OrganBehavior {

    private static final ResourceLocation RAGE_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "blood_rage");
    private static final double RAGE_AMOUNT = 2.0D;
    private static final long RAGE_DURATION_TICKS = 60L;
    private static final double LOW_HEALTH_RATIO = 0.3D;
    private static final double RESERVE_THRESHOLD = 1.0D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 21;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 同时监听 blood_reserve 与 incoming_attack。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.listens().contains(BodySignal.BLOOD_RESERVE)
                        && profile.listens().contains(BodySignal.INCOMING_ATTACK));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double hpRatio = context.player().getHealth() / context.player().getMaxHealth();
        double reserve = network.read(BodySignal.BLOOD_RESERVE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double hit = network.pulses(BodySignal.INCOMING_ATTACK).stream()
                .mapToDouble(value -> Math.max(0.0D, value.strength()))
                .sum();
        if (shouldRage(hpRatio, reserve, hit)) {
            applyRage(context.player());
        } else {
            removeRage(context.player());
        }
    }

    /** 纯函数：低血且血泵没攒下储备时，受击触发血怒。 */
    static boolean shouldRage(double healthRatio, double reserve, double incomingAttackStrength) {
        return healthRatio < LOW_HEALTH_RATIO
                && reserve < RESERVE_THRESHOLD
                && incomingAttackStrength > 0.0D;
    }

    private static void applyRage(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        instance.removeModifier(RAGE_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                RAGE_MODIFIER_ID, RAGE_AMOUNT, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeRage(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance != null) {
            instance.removeModifier(RAGE_MODIFIER_ID);
        }
    }
}
