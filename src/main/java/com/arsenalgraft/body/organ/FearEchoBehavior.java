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

/** SENSE：恐惧回声借危险记忆变强,处于危险区时撑起护甲并把战斗姿态压向保守。 */
public final class FearEchoBehavior implements OrganBehavior {

    private static final String SOURCE = "fear_echo";
    private static final ResourceLocation ECHO_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "fear_echo");
    private static final double DANGER_THRESHOLD = 0.5D;
    private static final double ARMOR_BOOST = 3.0D;
    private static final double STANCE_MULTIPLIER = 0.8D;
    /** 地脉根网的「稳定锚定」门槛:同一数值,站在滋养地面上才算扎根。 */
    private static final double ANCHOR_THRESHOLD = 0.45D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        // CONSEQUENCE:在 CombatStanceSense(SENSE,priority 30)之后调制姿态,
        // 否则基础姿态推导会无条件覆盖本器官的保守压姿。
        return BodyTickPhase.CONSEQUENCE;
    }

    @Override
    public int priority() {
        return 23;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：已装恐惧回声本身(完整签名唯一,输出 combat_stance),共享 danger_memory 门槛会让磁石脐误激活。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.SURVIVAL
                        && profile.role() == BodyOrganRole.CONVERTER
                        && profile.stage() == BodyStage.MID
                        && profile.listens().size() == 2
                        && profile.listens().contains(BodySignal.DANGER_MEMORY)
                        && profile.listens().contains(BodySignal.ENVIRONMENT_ANCHOR)
                        && profile.outputs().size() == 1
                        && profile.outputs().contains(BodySignal.COMBAT_STANCE));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double danger = network.read(BodySignal.DANGER_MEMORY)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (danger < DANGER_THRESHOLD) {
            removeEcho(context.player());
            return;
        }
        applyEcho(context.player());
        double anchor = network.read(BodySignal.ENVIRONMENT_ANCHOR)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (isRooted(anchor)) {
            return;
        }
        double stance = network.read(BodySignal.COMBAT_STANCE)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        network.setState(BodySignal.COMBAT_STANCE, stance * STANCE_MULTIPLIER, SOURCE, null);
    }

    /** 地脉根网锚定到滋养地面(≥ {@value #ANCHOR_THRESHOLD})时身体站得稳,恐惧不再压姿态。 */
    static boolean isRooted(double environmentAnchor) {
        return environmentAnchor >= ANCHOR_THRESHOLD;
    }

    static boolean inDangerZone(double dangerMemory) {
        return dangerMemory >= DANGER_THRESHOLD;
    }

    static double cautiousStance(double stance) {
        return stance * STANCE_MULTIPLIER;
    }

    private static void applyEcho(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return;
        }
        instance.removeModifier(ECHO_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                ECHO_MODIFIER_ID, ARMOR_BOOST, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeEcho(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ARMOR);
        if (instance != null) {
            instance.removeModifier(ECHO_MODIFIER_ID);
        }
    }
}
