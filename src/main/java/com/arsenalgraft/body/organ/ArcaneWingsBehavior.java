package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;

/**
 * 魔能之翼:消耗魔能获取飞行能力。每 tick 消耗 0.5 魔能,魔能耗尽时自动降落。
 * 只有安装了 void_wings 模板的玩家才有飞行能力。
 */
public final class ArcaneWingsBehavior implements OrganBehavior {

    private static final double ENERGY_PER_TICK = 0.5;
    private static final ResourceLocation VOID_WINGS_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "void_wings");

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 50;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        return player != null && hasVoidWings(player);
    }

    private static boolean hasVoidWings(ServerPlayer player) {
        if (player == null) return false;
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getTemplate() != null && mod.getTemplate().getId().equals(VOID_WINGS_ID)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        Player player = context.player();
        if (player == null || player.level().isClientSide) return;

        if (!player.getAbilities().mayfly) {
            // 还未激活飞行:检查魔能是否足够启动
            if (ArcaneEnergy.current(player) >= 10) {
                player.getAbilities().mayfly = true;
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
            return;
        }

        // 飞行中:每 tick 消耗魔能
        if (player.getAbilities().flying) {
            double spent = ArcaneEnergy.consume(player, ENERGY_PER_TICK);
            if (spent < ENERGY_PER_TICK) {
                // 魔能耗尽,停止飞行
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
    }
}