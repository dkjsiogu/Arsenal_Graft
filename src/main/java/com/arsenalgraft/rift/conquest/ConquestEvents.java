package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** 挑战实体与维度产权使用实际服务端生死事件。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestEvents {
    private ConquestEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void nativeTeleport(EntityTeleportEvent.EnderEntity event) {
        // 原版受伤瞬移不属于 Goal，会把末影人送到巨构下方并使当前波无法结束。
        if (event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) event.setCanceled(true);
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
