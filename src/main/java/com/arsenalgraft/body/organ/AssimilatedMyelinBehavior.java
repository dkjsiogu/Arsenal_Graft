package com.arsenalgraft.body.organ;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import javax.annotation.Nonnull;
import java.util.Collection;

/** SENSE：髓鞘凝缩把空着的内腔格凝成攻速加成——装得越少动作越干脆,只奖励省略不惩罚。 */
public final class AssimilatedMyelinBehavior implements OrganBehavior {

    private static final ResourceLocation MYELIN_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "assimilated_myelin");
    private static final double SPEED_PER_EMPTY_SLOT = 0.10D;
    /** 内腔容量:读运行时槽位容量表(INTERNAL=10),与 SlotCapacity/模拟器同源。 */
    private static final int INTERNAL_CAPACITY =
            com.arsenalgraft.body.SlotCapacity.baseCapacity(com.arsenalgraft.api.SlotType.INTERNAL);

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 19;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：完整签名唯一匹配髓鞘凝缩(hybrid/late/support 听 combat_stance 无输出)。
     *  宽松的"听战斗姿态+有结构负载"会命中铜灯记忆肺与铁线框架,让没装髓鞘的构筑白拿攻速。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.HYBRID
                        && profile.stage() == BodyStage.LATE
                        && profile.role() == BodyOrganRole.SUPPORT
                        && profile.listens().size() == 1
                        && profile.listens().contains(BodySignal.COMBAT_STANCE)
                        && profile.outputs().isEmpty());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        int internalCount = countInternalOrgans(player);
        double speed = speedFor(internalCount);
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_SPEED);
        if (instance == null) {
            return;
        }
        instance.removeModifier(MYELIN_MODIFIER_ID);
        if (speed > 0.0D) {
            instance.addTransientModifier(new AttributeModifier(
                    MYELIN_MODIFIER_ID, speed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    static double speedFor(int internalCount) {
        return Math.max(0.0D, SPEED_PER_EMPTY_SLOT * (INTERNAL_CAPACITY - internalCount));
    }

    static int countInternalOrgans(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        int count = 0;
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template != null && template.getSlotType() == SlotType.INTERNAL) {
                count++;
            }
        }
        return count;
    }
}
