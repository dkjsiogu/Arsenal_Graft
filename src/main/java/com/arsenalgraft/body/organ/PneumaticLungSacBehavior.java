package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;

/** SENSE：气动肺囊在坠落时燃烧蓄能冲击把下落压成缓降滑翔，给 stored_impact 第二个消费者。 */
public final class PneumaticLungSacBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "pneumatic_lung_sac");

    private static final String SOURCE = "pneumatic_lung_sac";
    private static final double FALL_VELOCITY_THRESHOLD = -0.4D;
    private static final double RESERVE_THRESHOLD = 2.0D;
    private static final double COST_PER_GLIDE = 2.0D;
    private static final double GLIDE_SPEED = -0.15D;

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

    /** 契约门槛：已装肺囊本身(完整契约签名唯一),而不是任一器官监听 stored_impact——共享信号门槛会让机械臂等 13 个模板误激活滑翔。 */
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
        double reserve = network.read(BodySignal.STORED_IMPACT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        Vec3 motion = context.player().getDeltaMovement();
        double vertical = glide(motion.y(), reserve);
        if (vertical == motion.y()) {
            return;
        }
        context.player().setDeltaMovement(motion.x, vertical, motion.z);
        context.player().hurtMarked = true;
        double remaining = Math.max(0.0D, reserve - COST_PER_GLIDE);
        if (remaining <= 0.0D) {
            network.clear(BodySignal.STORED_IMPACT);
        } else {
            network.setDecayingState(BodySignal.STORED_IMPACT, remaining, SOURCE, null);
        }
    }

    /** 纯函数：正在坠落且储备足够时返回缓降速度，否则原样返回。 */
    static double glide(double verticalVelocity, double storedImpact) {
        if (verticalVelocity < FALL_VELOCITY_THRESHOLD && storedImpact >= RESERVE_THRESHOLD) {
            return GLIDE_SPEED;
        }
        return verticalVelocity;
    }
}
