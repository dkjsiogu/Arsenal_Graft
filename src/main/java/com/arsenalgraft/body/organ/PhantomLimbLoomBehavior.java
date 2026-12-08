package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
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

/** SENSE：幻肢织机在格挡脉冲出现时预编下一次攻击(短时更强)并安排一只手,本版不做动作队列。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class PhantomLimbLoomBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "phantom_limb_loom");

    private static final String SOURCE = "phantom_loom";
    private static final ResourceLocation LOOM_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "phantom_loom");
    private static final double PREARM_DAMAGE = 1.5D;
    private static final long PREARM_TICKS = 40L;

    private static final Map<UUID, Long> PREARM_EXPIRY = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 26;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        if (player == null) return false;
        if (matchesContract(context.profiles()) || PREARM_EXPIRY.containsKey(player.getUUID())) return true;
        AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
        return (attack != null && attack.hasModifier(LOOM_MODIFIER_ID))
                || context.network().read(BodySignal.FREE_LIMB).filter(value -> SOURCE.equals(value.source())).isPresent();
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
        boolean installed = matchesContract(context.profiles());
        if (installed && !network.pulses(BodySignal.PARRY_REQUEST).isEmpty()) {
            PREARM_EXPIRY.put(playerId, context.gameTime() + PREARM_TICKS);
        }
        long expiry = PREARM_EXPIRY.getOrDefault(playerId, -1L);
        if (!installed || expiry <= context.gameTime()) {
            PREARM_EXPIRY.remove(playerId);
            removePrearm(context.player());
            network.read(BodySignal.FREE_LIMB)
                    .filter(value -> SOURCE.equals(value.source()))
                    .ifPresent(ignored -> network.clear(BodySignal.FREE_LIMB));
            return;
        }
        applyPrearm(context.player());
        network.setState(BodySignal.FREE_LIMB, 1.0D, SOURCE, null);
    }

    static boolean isPrearmed(long gameTime, long expiry) {
        return expiry > gameTime;
    }

    private static void applyPrearm(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        instance.removeModifier(LOOM_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                LOOM_MODIFIER_ID, PREARM_DAMAGE, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removePrearm(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance != null) {
            instance.removeModifier(LOOM_MODIFIER_ID);
        }
    }

    /** 玩家登出/重生时清掉其预编窗口。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("PhantomLimbLoomBehavior", PhantomLimbLoomBehavior::cleanupPlayer);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PREARM_EXPIRY.clear();
    }

    public static void cleanupPlayer(UUID playerId) {
        PREARM_EXPIRY.remove(playerId);
    }
}
