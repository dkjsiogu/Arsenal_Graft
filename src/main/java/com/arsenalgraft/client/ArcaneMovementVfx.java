package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;

/** 魔能移动的世界内粒子特效：虚空之翼飞行 + 魔能疾走尾迹。 */
public final class ArcaneMovementVfx {

    private static final ResourceLocation VOID_WINGS =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_wings");
    private static final ResourceLocation ARCANE_SPRINT =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_sprint");

    private ArcaneMovementVfx() {
    }

    public static void tick(LocalPlayer player) {
        if (player == null || player.level() == null) {
            return;
        }
        if (hasActive(player, VOID_WINGS)) {
            tickFlightTrail(player);
        }
        if (hasActive(player, ARCANE_SPRINT)) {
            tickSprintTrail(player);
        }
    }

    private static boolean hasActive(LocalPlayer player, ResourceLocation templateId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive() && templateId.equals(mod.getTemplateId())) {
                return true;
            }
        }
        return false;
    }

    private static void tickFlightTrail(LocalPlayer player) {
        if (!player.getAbilities().flying) {
            return;
        }
        // 每 2 tick 在身后双翼末端留下 2 颗极克制的星屑，不挡第一人称视野
        if ((player.tickCount & 1) != 0) {
            return;
        }
        var random = player.getRandom();
        var look = player.getLookAngle();
        double backX = -look.x * 0.75;
        double backZ = -look.z * 0.75;
        double rightX = -look.z;
        double rightZ = look.x;
        for (int side = -1; side <= 1; side += 2) {
            double x = player.getX() + backX + rightX * (side * 0.95) + (random.nextDouble() - 0.5) * 0.18;
            double y = player.getY() + 1.15 + (random.nextDouble() - 0.5) * 0.16;
            double z = player.getZ() + backZ + rightZ * (side * 0.95) + (random.nextDouble() - 0.5) * 0.18;
            player.level().addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, -0.01, 0.0);
        }
    }

    private static void tickSprintTrail(LocalPlayer player) {
        if (!player.isSprinting() || (player.tickCount & 1) != 0) {
            return;
        }
        var random = player.getRandom();
        var look = player.getLookAngle();
        // 疾走仅在足后留下稀疏余烬，彻底消除眼前粒子污染
        for (int side = -1; side <= 1; side += 2) {
            double x = player.getX() - look.x * 0.65 - look.z * (side * 0.35) + (random.nextDouble() - 0.5) * 0.12;
            double y = player.getY() + 0.18 + random.nextDouble() * 0.25;
            double z = player.getZ() - look.z * 0.65 + look.x * (side * 0.35) + (random.nextDouble() - 0.5) * 0.12;
            player.level().addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0, 0.02, 0.0);
        }
    }
}
