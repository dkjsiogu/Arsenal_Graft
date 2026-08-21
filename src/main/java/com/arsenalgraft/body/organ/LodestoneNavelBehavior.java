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

/** SENSE：磁石脐只在危险区外(危险记忆弱)给身体加速,危险区内不帮——与罗盘心成对。 */
public final class LodestoneNavelBehavior implements OrganBehavior {

    private static final String SOURCE = "lodestone_navel";
    private static final ResourceLocation NAVEL_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "lodestone_navel");
    private static final double SAFE_ZONE_MAX_DANGER = 0.5D;
    private static final double SPEED_BOOST = 0.04D;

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

    /** 契约门槛：已装磁石脐本身(完整签名唯一,输出为空),共享 danger_memory 门槛会让恐惧回声误激活。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.SURVIVAL
                        && profile.role() == BodyOrganRole.SUPPORT
                        && profile.stage() == BodyStage.MID
                        && profile.listens().size() == 1
                        && profile.listens().contains(BodySignal.DANGER_MEMORY)
                        && profile.outputs().isEmpty());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        double danger = context.network().read(BodySignal.DANGER_MEMORY)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        if (danger >= SAFE_ZONE_MAX_DANGER) {
            removeSpeed(context.player());
            return;
        }
        applySpeed(context.player());
    }

    static boolean inSafeZone(double dangerMemory) {
        return dangerMemory < SAFE_ZONE_MAX_DANGER;
    }

    private static void applySpeed(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance == null) {
            return;
        }
        instance.removeModifier(NAVEL_MODIFIER_ID);
        instance.addTransientModifier(new AttributeModifier(
                NAVEL_MODIFIER_ID, SPEED_BOOST, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeSpeed(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance != null) {
            instance.removeModifier(NAVEL_MODIFIER_ID);
        }
    }
}
