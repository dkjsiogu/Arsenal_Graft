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
        var random = player.getRandom();
        var look = player.getLookAngle();
        double eyeY = player.getEyeY();
        // 准星前方一圈持续散出紫色魔法星屑——飞行状态的视觉锚点。
        ParticleOptions color = ParticleTypes.ELECTRIC_SPARK;
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            double side = Math.sin(angle) * 0.5;
            double vertical = Math.cos(angle) * 0.5;
            double x = player.getX() + look.x * 1.6
                    - look.z * side
                    + (random.nextDouble() - 0.5) * 0.2;
            double y = eyeY + vertical + (random.nextDouble() - 0.5) * 0.2;
            double z = player.getZ() + look.z * 1.6
                    + look.x * side
                    + (random.nextDouble() - 0.5) * 0.2;
            player.level().addParticle(color,
                    x, y, z,
                    random.nextDouble() * 0.04,
                    random.nextDouble() * 0.04,
                    random.nextDouble() * 0.04);
        }
    }

    private static void tickSprintTrail(LocalPlayer player) {
        if (!player.isSprinting()) {
            return;
        }
        var random = player.getRandom();
        var look = player.getLookAngle();
        double eyeY = player.getEyeY();
        // 疾走时在身前两翼持续飘出金色/紫电余烬，形成第一人称可见的速度轨迹。
        ParticleOptions color = ParticleTypes.ELECTRIC_SPARK;
        for (int i = 0; i < 6; i++) {
            int dir = i - 2;
            double side = dir * 0.45;
            double x = player.getX() + look.x * (1.0 + random.nextDouble() * 0.9)
                    - look.z * side
                    + (random.nextDouble() - 0.5) * 0.2;
            double y = player.getY() + 0.3 + random.nextDouble() * 0.5;
            double z = player.getZ() + look.z * (1.0 + random.nextDouble() * 0.9)
                    + look.x * side
                    + (random.nextDouble() - 0.5) * 0.2;
            player.level().addParticle(color,
                    x, y, z,
                    random.nextDouble() * 0.05,
                    random.nextDouble() * 0.06,
                    random.nextDouble() * 0.05);
        }
    }
}
