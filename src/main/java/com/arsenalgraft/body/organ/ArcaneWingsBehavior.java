package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;

/**
 * 魔能之翼:消耗魔能获取飞行能力。每 tick 消耗 0.5 魔能,魔能耗尽时自动降落。
 * 玩家的飞行状态由 mayfly 和 flying 控制,这里只负责消耗魔能。
 */
public final class ArcaneWingsBehavior implements OrganBehavior {

    private static final double ENERGY_PER_TICK = 0.5;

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
        return context.player() != null;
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

        // 站在地上时恢复魔能更快(回能已经在 ArcaneEnergy.tick 里处理)
    }
}