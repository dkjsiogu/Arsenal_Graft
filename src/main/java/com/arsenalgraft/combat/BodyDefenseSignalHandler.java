package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class BodyDefenseSignalHandler {
    private static final double MELEE_PARRY_RATIO = 0.4;
    private static final double MAX_MELEE_PARRY = 4.0;

    private BodyDefenseSignalHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0.0F) {
            return;
        }

        DamageSource source = event.getSource();
        boolean projectile = source.getDirectEntity() instanceof Projectile;
        BodySignal incomingSignal = projectile ? BodySignal.INCOMING_PROJECTILE : BodySignal.INCOMING_ATTACK;
        Entity threat = threatEntity(source);
        double incomingStrength = PlayerBodySignalRuntime.recordIncomingThreat(player, incomingSignal,
                event.getAmount(), threat);

        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        double absorptionBudget = absorptionBudget(incomingStrength, projectile);
        double absorbed = PlayerBodySignalRuntime.recordReactiveParry(player, incomingSignal, absorptionBudget, threat);
        if (absorbed <= 0.0) {
            PlayerBodySignalRuntime.logSnapshot(player,
                    projectile ? "incoming_projectile" : "incoming_attack");
            return;
        }

        PlayerBodySignalRuntime.storeAbsorbedImpact(player);
        event.setAmount(Math.max(0.0F, event.getAmount() - (float) absorbed));
        if (projectile) {
            event.setInvulnerabilityTicks(4);
        }
        PlayerBodySignalRuntime.logSnapshot(player,
                projectile ? "shield_projectile_parry" : "shield_attack_parry");
    }

    private static Entity threatEntity(DamageSource source) {
        return source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
    }

    private static double absorptionBudget(double incomingStrength, boolean projectile) {
        if (projectile) {
            return incomingStrength;
        }
        return Math.min(MAX_MELEE_PARRY, incomingStrength * MELEE_PARRY_RATIO);
    }
}
