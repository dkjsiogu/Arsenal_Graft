package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** SENSE：试炼肾上腺把连续受击/高威胁积累成试炼节奏,节奏高时进入连战强化并抬高战斗姿态。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class TrialAdrenalBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "trial_adrenal");

    private static final String SOURCE = "trial_adrenal";
    private static final ResourceLocation ADRENAL_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "trial_adrenal");
    private static final double HIT_GAIN = 1.0D;
    private static final double THREAT_GAIN = 0.2D;
    private static final double RHYTHM_CAP = 5.0D;
    private static final double RHYTHM_DECAY = 0.05D;
    private static final double RHYTHM_ENGAGED = 3.0D;
    private static final double DAMAGE_BOOST = 2.0D;
    private static final double STANCE_RAISE = 0.2D;

    private static final Map<UUID, Double> RHYTHM = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        // CONSEQUENCE:在 CombatStanceSense(SENSE,priority 30)之后调制姿态,
        // 否则基础姿态推导会无条件覆盖本器官的抬姿。
        return BodyTickPhase.CONSEQUENCE;
    }

    @Override
    public int priority() {
        return 22;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        if (player == null) return false;
        if (matchesContract(context.profiles()) || RHYTHM.containsKey(player.getUUID())) return true;
        AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
        return (attack != null && attack.hasModifier(ADRENAL_MODIFIER_ID))
                || context.network().read(BodySignal.COMBAT_STANCE).filter(value -> SOURCE.equals(value.source())).isPresent();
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
        UUID playerId = context.player().getUUID();
        if (!matchesContract(context.profiles())) {
            RHYTHM.remove(playerId);
            removeBoost(context.player());
            network.read(BodySignal.COMBAT_STANCE)
                    .filter(value -> SOURCE.equals(value.source()))
                    .ifPresent(ignored -> network.clear(BodySignal.COMBAT_STANCE));
            return;
        }
        double hits = network.pulses(BodySignal.INCOMING_ATTACK).stream()
                .mapToDouble(value -> Math.max(0.0D, value.strength()))
                .sum();
        double threat = network.read(BodySignal.THREAT_SCORE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        double rhythm = stepRhythm(RHYTHM.getOrDefault(playerId, 0.0D), hits, threat);
        if (rhythm <= 0.0D) {
            RHYTHM.remove(playerId);
            removeBoost(context.player());
            return;
        }
        RHYTHM.put(playerId, rhythm);
        if (rhythm < RHYTHM_ENGAGED) {
            removeBoost(context.player());
            return;
        }
        applyBoost(context.player());
        double stance = network.read(BodySignal.COMBAT_STANCE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        network.setState(BodySignal.COMBAT_STANCE, Math.min(1.0D, stance + STANCE_RAISE), SOURCE, null);
    }

    static double stepRhythm(double rhythm, double hitStrength, double threat) {
        double gained = Math.min(RHYTHM_CAP, rhythm + hitStrength * HIT_GAIN + threat * THREAT_GAIN);
        return Math.max(0.0D, gained - RHYTHM_DECAY);
    }

    static boolean isEngaged(double rhythm) {
        return rhythm >= RHYTHM_ENGAGED;
    }

    private static void applyBoost(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        instance.removeModifier(ADRENAL_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                ADRENAL_MODIFIER_ID, DAMAGE_BOOST, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeBoost(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance != null) {
            instance.removeModifier(ADRENAL_MODIFIER_ID);
        }
    }

    /** 玩家登出/重生时清掉其试炼节奏。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("TrialAdrenalBehavior", TrialAdrenalBehavior::cleanupPlayer);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        RHYTHM.clear();
    }

    public static void cleanupPlayer(UUID playerId) {
        RHYTHM.remove(playerId);
    }
}
