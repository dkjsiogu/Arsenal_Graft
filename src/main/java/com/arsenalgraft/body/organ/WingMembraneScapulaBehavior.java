package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** SENSE：翼膜肩胛用蓄能冲击把坠落压成缓降滑翔,双击跳跃时向上扑腾一次,消耗 stored_impact。 */
public final class WingMembraneScapulaBehavior implements OrganBehavior {

    private static final String SOURCE = "wing_membrane_scapula";
    private static final double FALL_VELOCITY_THRESHOLD = -0.1D;
    private static final double RESERVE_THRESHOLD = 2.0D;
    private static final double COST_PER_MOTION = 1.0D;
    private static final double GLIDE_SPEED = -0.15D;
    private static final double FLAP_BOOST = 0.3D;

    private static final Map<UUID, Boolean> PREVIOUS_GROUNDED = new ConcurrentHashMap<>();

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

    /** 契约门槛：已装翼膜肩胛本身(完整签名唯一),共享信号门槛会让其它蓄能器官误激活。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.MECHANICAL
                        && profile.role() == BodyOrganRole.CONVERTER
                        && profile.stage() == BodyStage.MID
                        && profile.listens().size() == 2
                        && profile.listens().contains(BodySignal.STORED_IMPACT)
                        && profile.listens().contains(BodySignal.INCOMING_ATTACK)
                        && profile.outputs().isEmpty());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double reserve = network.read(BodySignal.STORED_IMPACT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (reserve < RESERVE_THRESHOLD) {
            return;
        }
        UUID playerId = context.player().getUUID();
        boolean hit = !network.pulses(BodySignal.INCOMING_ATTACK).isEmpty();
        // 服务端拿不到按键输入,用运动学:起跳瞬间(wasOnGround→air)或受击时给一次扑腾,之后下落持续滑翔。
        boolean groundedNow = context.player().onGround();
        boolean takeoff = (PREVIOUS_GROUNDED.getOrDefault(playerId, groundedNow) && !groundedNow) || hit;
        PREVIOUS_GROUNDED.put(playerId, groundedNow);
        Vec3 motion = context.player().getDeltaMovement();
        double vertical = motion.y();
        double spent = 0.0D;
        if (takeoff) {
            vertical += FLAP_BOOST;
            spent += COST_PER_MOTION;
        }
        if (vertical < GLIDE_SPEED && shouldGlide(vertical, reserve)) {
            vertical = GLIDE_SPEED;
            spent += COST_PER_MOTION;
        }
        if (spent <= 0.0D) {
            return;
        }
        context.player().setDeltaMovement(motion.x, vertical, motion.z);
        context.player().hurtMarked = true;
        double remaining = Math.max(0.0D, reserve - spent);
        if (remaining <= 0.0D) {
            network.clear(BodySignal.STORED_IMPACT);
        } else {
            network.setDecayingState(BodySignal.STORED_IMPACT, remaining, SOURCE, null);
        }
    }

    static boolean shouldGlide(double verticalVelocity, double storedImpact) {
        return verticalVelocity < GLIDE_SPEED && storedImpact >= RESERVE_THRESHOLD;
    }

    /** 玩家登出/重生时清掉其上次落地状态。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("WingMembraneScapulaBehavior", WingMembraneScapulaBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        PREVIOUS_GROUNDED.remove(playerId);
    }
}
