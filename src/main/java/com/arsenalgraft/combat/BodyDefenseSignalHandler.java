package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventDispatcher;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.skill.SkillShieldState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Bridges incoming damage onto the DEFEND body-event bus. The event's magnitude is the incoming
 * damage; the shield parry modifier writes the absorbed amount into the event bonus, which this
 * handler subtracts from the real damage. Removing the shield contract removes the parry — the bus
 * is load-bearing.
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class BodyDefenseSignalHandler {
    private BodyDefenseSignalHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0.0F) {
            return;
        }

        DamageSource source = event.getSource();
        boolean projectile = source.getDirectEntity() instanceof Projectile;
        Entity threat = threatEntity(source);
        PlayerBodySignalRuntime.refreshInstalledLoad(player);

        BodyContext context = BodyTickPipeline.contextFor(player);
        BodyEvent defend = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY, BodyRoute.GENERAL,
                event.getAmount(), threat != null ? PlayerBodySignalRuntime.subject(threat) : null);
        if (projectile) {
            defend.addFlag(BodyEventFlag.PROJECTILE);
        }
        BodyEventDispatcher.dispatch(context, defend);

        double absorbed = defend.bonus();
        if (absorbed <= 0.0) {
            PlayerBodySignalRuntime.logSnapshot(player,
                    projectile ? "incoming_projectile" : "incoming_attack");
        } else {
            event.setAmount(Math.max(0.0F, event.getAmount() - (float) absorbed));
            if (projectile) {
                event.setInvulnerabilityTicks(4);
            }
            PlayerBodySignalRuntime.logSnapshot(player,
                    projectile ? "shield_projectile_parry" : "shield_attack_parry");
            // 格挡成功 → 战斗浮字(服务端事件)。
            com.arsenalgraft.network.BodySignalEventPacket.send(player,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.PARRY, (float) absorbed);
        }

        // 护盾技能是独立的真实减伤层:在身体事件招架之后,再从剩余伤害里扣吸收预算。
        float skillShieldAbsorbed = SkillShieldState.absorb(player.getUUID(), event.getAmount());
        if (skillShieldAbsorbed > 0.0F) {
            event.setAmount(Math.max(0.0F, event.getAmount() - skillShieldAbsorbed));
        }
    }

    private static Entity threatEntity(DamageSource source) {
        return source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
    }
}
