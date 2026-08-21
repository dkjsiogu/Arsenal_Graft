package com.arsenalgraft.body.organ;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;

/**
 * 魔能疾走:消耗魔能提升移动速度。每 tick 消耗 0.2 魔能,速度提升 40%。
 * 只有安装了 arcane_sprint 模板的玩家才有加速能力。
 */
public final class ArcaneSprintBehavior implements OrganBehavior {

    private static final double ENERGY_PER_TICK = 0.2;
    private static final double SPEED_BOOST = 0.4;
    private static final ResourceLocation SPRINT_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "arcane_sprint");

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 40;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        return player != null && hasSprint(player);
    }

    private static boolean hasSprint(ServerPlayer player) {
        if (player == null) return false;
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getTemplate() != null && mod.getTemplate().getId().equals(SPRINT_ID)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        Player player = context.player();
        if (player == null || player.level().isClientSide) return;

        boolean sprinting = player.isSprinting();
        if (!sprinting) return;

        double currentEnergy = ArcaneEnergy.current(player);
        if (currentEnergy >= ENERGY_PER_TICK) {
            ArcaneEnergy.consume(player, ENERGY_PER_TICK);
            AttributeInstance moveAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (moveAttr != null) {
                double base = moveAttr.getBaseValue();
                double target = base * (1.0 + SPEED_BOOST);
                double current = moveAttr.getValue();
                if (current < target) {
                    moveAttr.setBaseValue(Math.min(target, current + 0.005));
                }
            }
        } else {
            AttributeInstance moveAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (moveAttr != null) {
                double base = moveAttr.getBaseValue();
                double current = moveAttr.getValue();
                if (current > base) {
                    moveAttr.setBaseValue(Math.max(base, current - 0.01));
                }
            }
        }
    }
}