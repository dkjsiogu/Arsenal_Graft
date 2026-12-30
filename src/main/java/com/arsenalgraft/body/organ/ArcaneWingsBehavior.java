package com.arsenalgraft.body.organ;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.common.NeoForgeMod;

import javax.annotation.Nonnull;

/**
 * 魔能之翼:消耗魔能获取飞行能力。每 tick 消耗 0.5 魔能,魔能耗尽时自动降落。
 * 通过具名临时属性授予能力，不改写原版或其他模组的 mayfly。
 */
public final class ArcaneWingsBehavior implements OrganBehavior {

    private static final double ENERGY_PER_TICK = 0.5;
    private static final ResourceLocation VOID_WINGS_ID =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "void_wings");
    static final ResourceLocation FLIGHT_SOURCE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "void_wings_flight");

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
        // 卸载后仍需进入此行为，回收上一个 tick 授予的属性。
        return context.player() != null;
    }

    private static boolean hasVoidWings(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive() && VOID_WINGS_ID.equals(mod.getTemplateId())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        Player player = context.player();
        if (player == null || player.level().isClientSide) return;

        refreshFlight(player);
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        boolean inAuthorizedHome = player instanceof ServerPlayer sp
                && com.arsenalgraft.realm.HomeCreatorRuntime.isInAuthorizedHome(sp);
        if (!inAuthorizedHome && flight != null && flight.hasModifier(FLIGHT_SOURCE) && player.getAbilities().flying) {
            double spent = ArcaneEnergy.consume(player, ENERGY_PER_TICK);
            if (spent < ENERGY_PER_TICK) {
                releaseFlight(player);
            }
        }
    }

    /** 依据当前安装状态刷新权限；数据同步路径也调用它，使停用／卸载立即生效。 */
    public static void refreshFlight(Player player) {
        if (player.level().isClientSide) return;
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) return;
        boolean externalFlight = player.getAbilities().mayfly || hasOtherGrant(flight);
        boolean inAuthorizedHome = player instanceof ServerPlayer sp
                && com.arsenalgraft.realm.HomeCreatorRuntime.isInAuthorizedHome(sp);
        // 在授权 HOME 内（非创造/旁观）保持翼膜就绪但不扣能，避免离开 HOME 时因魔能门槛误坠。
        boolean grant = !player.isCreative() && !player.isSpectator()
                && (!externalFlight || inAuthorizedHome)
                && canGrant(hasVoidWings(player), player.isAlive(),
                inAuthorizedHome ? Math.max(10.0D, ArcaneEnergy.current(player)) : ArcaneEnergy.current(player),
                flight.hasModifier(FLIGHT_SOURCE));
        updateGrant(flight, grant);
        stopUnsupportedFlight(player);
    }

    /** 登出／死亡时仅回收自己的临时权限，不把飞行权限写进玩家存档。 */
    public static void releaseFlight(Player player) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight != null) updateGrant(flight, false);
        stopUnsupportedFlight(player);
    }

    static boolean canGrant(boolean active, boolean alive, double energy, boolean alreadyGranted) {
        return active && alive && energy >= (alreadyGranted ? ENERGY_PER_TICK : 10.0);
    }

    static void updateGrant(AttributeInstance flight, boolean grant) {
        if (grant && !flight.hasModifier(FLIGHT_SOURCE)) {
            flight.addTransientModifier(new AttributeModifier(FLIGHT_SOURCE, 1.0,
                    AttributeModifier.Operation.ADD_VALUE));
        } else if (!grant) {
            flight.removeModifier(FLIGHT_SOURCE);
        }
    }

    private static boolean hasOtherGrant(AttributeInstance flight) {
        return flight.getBaseValue() > 0 || flight.getModifiers().stream().anyMatch(modifier ->
                !modifier.id().equals(FLIGHT_SOURCE)
                        && modifier.operation() == AttributeModifier.Operation.ADD_VALUE
                        && modifier.amount() > 0);
    }

    private static void stopUnsupportedFlight(Player player) {
        if (!player.mayFly() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }
}
