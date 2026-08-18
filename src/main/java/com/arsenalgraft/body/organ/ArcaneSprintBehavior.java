package com.arsenalgraft.body.organ;

import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;

/**
 * 魔能疾走:消耗魔能提升移动速度。每 tick 消耗 0.2 魔能,速度提升 40%。
 * 魔能耗尽时速度恢复。
 */
public final class ArcaneSprintBehavior implements OrganBehavior {

    private static final double ENERGY_PER_TICK = 0.2;
    private static final double SPEED_BOOST = 0.4; // 40%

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
        return context.player() != null;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        Player player = context.player();
        if (player == null || player.level().isClientSide) return;

        // 检查玩家是否在移动(有速度且按键)
        boolean sprinting = player.isSprinting();
        if (!sprinting) return;

        double currentEnergy = ArcaneEnergy.current(player);
        if (currentEnergy >= ENERGY_PER_TICK) {
            ArcaneEnergy.consume(player, ENERGY_PER_TICK);
            // 速度提升由属性修改器实现
            AttributeInstance moveAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (moveAttr != null) {
                double base = moveAttr.getBaseValue();
                double target = base * (1.0 + SPEED_BOOST);
                double current = moveAttr.getValue();
                // 平滑过渡
                if (current < target) {
                    moveAttr.setBaseValue(Math.min(target, current + 0.005));
                }
            }
        } else {
            // 魔能耗尽,恢复速度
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