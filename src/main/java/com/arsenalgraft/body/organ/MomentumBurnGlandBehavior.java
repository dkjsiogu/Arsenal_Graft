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

/**
 * SENSE：燃储腺在疾跑时把蓄能冲击烧成移动速度乘区——跑得越快燃得越猛。
 * 蓄能经济被机动放大器撑起来之后,净收益转正,极速可以从短促爆发变成无限疾奔。
 */
public final class MomentumBurnGlandBehavior implements OrganBehavior {

    private static final String SOURCE = "momentum_burn_gland";
    private static final ResourceLocation BURN_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "momentum_burn_gland");
    private static final double MIN_RESERVE = 1.0D;
    private static final double BURN_SCALE = 0.15D;
    private static final double SPEED_BOOST_CAP = 0.6D;
    private static final double COST_PER_TICK = 0.35D;
    private static final double HEAT_PER_TICK = 0.1D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 22;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：完整签名唯一匹配燃储腺(mechanical/mid/converter 听 stored_impact 输出 heat)。
     *  宽松的"听蓄能+产热"会命中机械臂/六臂/战斗芯片等 5 个模板,让没装燃储腺的构筑白得燃速。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.MECHANICAL
                        && profile.stage() == BodyStage.MID
                        && profile.role() == BodyOrganRole.CONVERTER
                        && profile.listens().size() == 1
                        && profile.listens().contains(BodySignal.STORED_IMPACT)
                        && profile.outputs().size() == 1
                        && profile.outputs().contains(BodySignal.HEAT));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double reserve = network.read(BodySignal.STORED_IMPACT)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        ServerPlayer player = context.player();
        if (!player.isSprinting()) {
            removeBoost(player);
            return;
        }
        double boost = boostFor(reserve);
        if (boost <= 0.0D) {
            removeBoost(player);
            return;
        }
        applyBoost(player, boost);
        double remaining = Math.max(0.0D, reserve - COST_PER_TICK);
        if (remaining <= 0.0D) {
            network.clear(BodySignal.STORED_IMPACT);
        } else {
            network.setDecayingState(BodySignal.STORED_IMPACT, remaining, SOURCE, null);
        }
        network.addDecayingState(BodySignal.HEAT, HEAT_PER_TICK, SOURCE, null);
    }

    /** 纯函数：蓄能 → 移动速度乘区增量(ADD_MULTIPLIED_BASE),封顶 +60%。 */
    static double boostFor(double storedImpact) {
        if (storedImpact < MIN_RESERVE) {
            return 0.0D;
        }
        return Math.min(SPEED_BOOST_CAP, storedImpact * BURN_SCALE);
    }

    private static void applyBoost(ServerPlayer player, double boost) {
        AttributeInstance instance = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance == null) {
            return;
        }
        instance.removeModifier(BURN_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                BURN_MODIFIER_ID, boost, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    private static void removeBoost(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance != null) {
            instance.removeModifier(BURN_MODIFIER_ID);
        }
    }
}
