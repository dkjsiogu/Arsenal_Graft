package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.entity.WildAnomalyEntity;
import com.arsenalgraft.entity.WildAnomalySpec;
import com.arsenalgraft.item.SealedGraftPodItem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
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
    private static final double MAX_ENDER_TELEPORT_NODE_DIST_SQR = 12.0D * 12.0D;

    private ConquestEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void nativeTeleport(EntityTeleportEvent.EnderEntity event) {
        Entity entity = event.getEntity();
        if (!entity.getTags().contains(ConquestBattle.ENTITY_TAG)) return;
        ConquestBattle battle = ConquestRuntime.battleForUnit(entity.getUUID());
        if (battle == null && entity.getPersistentData().hasUUID("ConquestBattle")) {
            battle = ConquestRuntime.battleById(entity.getPersistentData().getUUID("ConquestBattle"));
        }
        if (battle == null || battle.level().isRaining() || entity.isInWaterOrRain()) {
            event.setCanceled(true);
            return;
        }
        Vec3 target = event.getTarget();
        CoreLayout layout = battle.core().layout();
        if (!layout.bounds().contains(target) || !withinCombatNodeRadius(layout, battle.fronts(), target)) {
            event.setCanceled(true);
        }
    }

    private static boolean withinCombatNodeRadius(CoreLayout layout, int[] fronts, Vec3 target) {
        if (nearNode(layout.node(0), target)) return true;
        for (int front : fronts) {
            if (nearNode(layout.node(front), target)) return true;
        }
        return false;
    }

    private static boolean nearNode(BlockPos node, Vec3 target) {
        double dx = target.x - (node.getX() + 0.5D);
        double dz = target.z - (node.getZ() + 0.5D);
        double dy = target.y - node.getY();
        return dx * dx + dz * dz <= MAX_ENDER_TELEPORT_NODE_DIST_SQR && dy >= -1.0D && dy <= 6.0D;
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

    /** 外维度反制精英（下界熔核钳蟹/末地虚空棱镜鳐）统一掉落 Lv2 反制器官培养舱。 */
    public static int counterPodLevel(WildAnomalySpec spec) {
        return (spec == WildAnomalySpec.PYROCLAST_CRAB || spec == WildAnomalySpec.PHASE_RAY) ? 2 : 1;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void drops(LivingDropsEvent event) {
        if (!event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) return;
        if (event.getEntity() instanceof WildAnomalyEntity anomaly
                && anomaly.level() instanceof ServerLevel serverLevel
                && serverLevel.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)
                && anomaly.isCounterElite()
                && anomaly.counterModule() != WildAnomalyEntity.CounterModule.NONE) {
            java.util.UUID killerId = resolvePlayerKillerId(event.getSource(), anomaly);
            boolean playerCredit = event.isRecentlyHit() || killerId != null;
            if (playerCredit) {
                boolean allowed = true;
                if (anomaly.getPersistentData().getBoolean("ConquestCounterHunter")) {
                    ResourceLocation dim = ResourceLocation.tryParse(
                            anomaly.getPersistentData().getString("ConquestCounterDim"));
                    if (dim == null) dim = serverLevel.dimension().location();
                    int stage = anomaly.getPersistentData().getInt("ConquestCounterStage");
                    allowed = killerId != null && ConquestSavedData.get(serverLevel.getServer())
                            .claimConquestCounterPod(killerId, dim, stage);
                }
                ResourceLocation counterId = WildAnomalyEntity.counterOrganTemplate(anomaly.counterModule());
                if (allowed && counterId != null && ModificationRegistry.getTemplate(counterId) != null) {
                    ItemEntity pod = new ItemEntity(serverLevel,
                            anomaly.getX(), anomaly.getY() + 0.5D, anomaly.getZ(),
                            SealedGraftPodItem.create(counterId, counterPodLevel(anomaly.anomalySpec())));
                    pod.setDefaultPickUpDelay();
                    serverLevel.addFreshEntity(pod);
                }
            }
        } else if (event.getEntity().getPersistentData().getBoolean(ConquestBattle.APEX_TAG)
                && event.getEntity().level() instanceof ServerLevel serverLevel
                && serverLevel.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            Entity apex = event.getEntity();
            java.util.UUID killerId = resolvePlayerKillerId(event.getSource(), apex);
            if ((event.isRecentlyHit() || killerId != null) && killerId != null) {
                ConquestBattle battle = ConquestRuntime.battleForUnit(apex.getUUID());
                if (battle == null && apex.getPersistentData().hasUUID("ConquestBattle")) {
                    battle = ConquestRuntime.battleById(apex.getPersistentData().getUUID("ConquestBattle"));
                }
                ResourceLocation dim = battle != null ? battle.core().dimension() : serverLevel.dimension().location();
                int stage = battle != null ? battle.stage() : Math.max(1, ConquestSavedData.get(serverLevel.getServer()).dimension(dim).stage());
                ConquestSavedData data = ConquestSavedData.get(serverLevel.getServer());
                if (data.claimSovereignReward(killerId, dim, stage)) {
                    ItemEntity chip = new ItemEntity(serverLevel, apex.getX(), apex.getY() + 0.6D, apex.getZ(),
                            new net.minecraft.world.item.ItemStack(ArsenalGraft.GRAFT_RESONANT.get()));
                    chip.setDefaultPickUpDelay();
                    serverLevel.addFreshEntity(chip);
                    ResourceLocation echoShardId = ResourceLocation.withDefaultNamespace("echo_shard");
                    if (dim.equals(net.minecraft.world.level.Level.OVERWORLD.location())
                            && stage >= 4 && !data.dimension(dim).isSeeded(echoShardId)) {
                        ItemEntity shard = new ItemEntity(serverLevel, apex.getX(), apex.getY() + 0.6D, apex.getZ(),
                                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ECHO_SHARD));
                        shard.setDefaultPickUpDelay();
                        serverLevel.addFreshEntity(shard);
                        data.seedSample(dim, echoShardId);
                    }
                }
            }
        }
        event.setCanceled(true);
    }

    private static java.util.UUID resolvePlayerKillerId(DamageSource source, Entity victim) {
        if (source != null) {
            Entity attacker = source.getEntity();
            if (attacker instanceof Player player) return player.getUUID();
            java.util.UUID resolved = ConquestPvP.attacker(attacker);
            if (resolved != null) return resolved;
        }
        if (victim instanceof net.minecraft.world.entity.LivingEntity living && living.getKillCredit() instanceof Player credit) {
            return credit.getUUID();
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void experience(LivingExperienceDropEvent event) {
        if (event.getEntity().getTags().contains(ConquestBattle.ENTITY_TAG)) event.setCanceled(true);
    }
}
