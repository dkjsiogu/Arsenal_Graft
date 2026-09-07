package com.arsenalgraft.body.organ;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;

/** 魔能疾走的具名临时加速；停止、停用、卸载和耗尽均不改变基础速度。 */
public final class ArcaneSprintBehavior implements OrganBehavior {
    private static final double ENERGY_PER_TICK = 0.2;
    private static final ResourceLocation SPRINT_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "arcane_sprint");
    static final ResourceLocation SPEED_SOURCE = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "arcane_sprint_speed");

    @Nonnull
    @Override
    public BodyTickPhase phase() { return BodyTickPhase.SENSE; }

    @Override
    public int priority() { return 40; }

    @Override
    public boolean matches(@Nonnull BodyContext context) { return context.player() != null; }

    @Override
    public void tick(@Nonnull BodyContext context) {
        Player player = context.player();
        if (player == null || player.level().isClientSide) return;
        refreshSpeed(player);
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.hasModifier(SPEED_SOURCE)) ArcaneEnergy.consume(player, ENERGY_PER_TICK);
    }

    /** 根据当前身体和输入刷新速度，供 tick 和安装状态同步共用。 */
    public static void refreshSpeed(Player player) {
        if (player.level().isClientSide) return;
        boolean active = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().stream()
                .anyMatch(mod -> mod.isActive() && SPRINT_ID.equals(mod.getTemplateId()));
        updateBoost(player.getAttribute(Attributes.MOVEMENT_SPEED),
                canSprint(active, player.isAlive(), player.isSprinting(), ArcaneEnergy.current(player)));
    }

    /** 登出只清理本模组授予的临时速度。 */
    public static void releaseSpeed(Player player) {
        updateBoost(player.getAttribute(Attributes.MOVEMENT_SPEED), false);
    }

    static boolean canSprint(boolean active, boolean alive, boolean sprinting, double energy) {
        return active && alive && sprinting && energy >= ENERGY_PER_TICK;
    }

    static void updateBoost(AttributeInstance speed, boolean enabled) {
        if (speed == null) return;
        if (enabled && !speed.hasModifier(SPEED_SOURCE)) {
            speed.addTransientModifier(new AttributeModifier(SPEED_SOURCE, 0.4, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        } else if (!enabled) {
            speed.removeModifier(SPEED_SOURCE);
        }
    }
}
