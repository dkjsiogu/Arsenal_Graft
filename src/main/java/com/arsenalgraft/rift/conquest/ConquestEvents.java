package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** 挑战实体与维度产权使用实际服务端生死事件。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestEvents {
    private ConquestEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void nativeTeleport(EntityTeleportEvent.EnderEntity event) {
        if (!event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) return;
        ConquestBattle battle = ConquestRuntime.battleForUnit(event.getEntity().getUUID());
        if (battle == null && event.getEntity().getPersistentData().hasUUID("ConquestBattle")) {
            battle = ConquestRuntime.battleById(event.getEntity().getPersistentData().getUUID("ConquestBattle"));
        }
        if (battle != null && battle.core().layout().challengeBounds().contains(event.getTarget())) return;
        event.setCanceled(true);
    }

    /** 最先执行：之后的格挡与规则作用在阶段预算上；按原始伤害比例换算，与全局承伤系数谁先执行都得到同一结果。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void battleDamage(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        Entity source = event.getSource().getEntity();
        if (source == null) return;
        ConquestBattle battle = ConquestRuntime.battleForUnit(source.getUUID());
        if (battle == null) {
            java.util.UUID owner = ConquestPvP.attacker(source);
            battle = owner == null ? null : ConquestRuntime.battleForUnit(owner);
        }
        if (battle == null || player.serverLevel() != battle.level() || !battle.party().contains(player.getUUID())
                || battle.heavyHit(player)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.SONIC_BOOM)) return;
        event.setAmount(battle.budget().budgetedAmount(event.getAmount(), event.getContainer().getOriginalDamage(),
                battle.difficulty()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void encounterDamageOnMob(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof net.minecraft.world.entity.Mob mob)) return;
        if (!mob.getTags().contains(ConquestBattle.ENTITY_TAG)) return;
        float adjusted = ConquestEncounterMechanics.adjustIncomingDamageOnMob(mob, event.getAmount());
        if (adjusted != event.getAmount()) {
            event.setAmount(adjusted);
        }
    }

    /** 玩家对任意生物的实际落伤喂给输出计量；打玩家不算。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void measureOutput(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.player.Player
                || !(event.getEntity().level() instanceof ServerLevel level)) return;
        java.util.UUID attacker = ConquestPvP.attacker(event.getSource().getEntity());
        ServerPlayer player = attacker == null ? null : level.getServer().getPlayerList().getPlayer(attacker);
        if (player != null) ConquestOutputMeter.record(player, event.getNewDamage());
    }

    @SubscribeEvent
    public static void forgetOutput(PlayerEvent.PlayerLoggedOutEvent event) {
        ConquestOutputMeter.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void friendlyFire(LivingIncomingDamageEvent event) {
        var attacker = event.getSource().getEntity();
        if (attacker == null || !event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)
                || !attacker.getTags().contains(ConquestBattle.ENTITY_TAG)) return;
        var victimData = event.getEntity().getPersistentData();
        var attackerData = attacker.getPersistentData();
        if (victimData.hasUUID("ConquestBattle") && attackerData.hasUUID("ConquestBattle")
                && victimData.getUUID("ConquestBattle").equals(attackerData.getUUID("ConquestBattle"))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void joining(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        var entity = event.getEntity();
        if (entity instanceof com.arsenalgraft.entity.BodyHostEntity host
                && ConquestSavedData.get(((ServerLevel) event.getLevel()).getServer()).retiredHosts.contains(host.getUUID())) {
            event.setCanceled(true);
            entity.discard();
            return;
        }
        if (entity.getTags().contains(ConquestBattle.ENTITY_TAG)) {
            var data = entity.getPersistentData();
            if (!data.hasUUID("ConquestBattle") || ConquestRuntime.battleById(data.getUUID("ConquestBattle")) == null) {
                event.setCanceled(true);
                entity.discard();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var battle = ConquestRuntime.battleForUnit(event.getEntity().getUUID());
        if (battle != null) battle.killed(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer victim) ConquestPvP.died(victim, event.getSource());
        if (event.getEntity() instanceof com.arsenalgraft.entity.BodyHostEntity host) ConquestHostRecovery.died(host);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void drops(LivingDropsEvent event) {
        if (event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void experience(LivingExperienceDropEvent event) {
        if (event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) event.setCanceled(true);
    }
}
