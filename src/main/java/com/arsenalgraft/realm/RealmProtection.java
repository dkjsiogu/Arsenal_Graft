package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.entity.RealmGateEntity;
import com.arsenalgraft.rift.conquest.ConquestPvP;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** 私人世界的访客只参观；建设权覆盖方块、容器、实体和受控攻击的真实服务端入口。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class RealmProtection {
    private RealmProtection() {}

    public static boolean mayBuild(Player player) {
        if (!(player.level() instanceof ServerLevel level)) return true;
        var record = RealmSavedData.get(level.getServer()).get(level.dimension().location());
        return record == null || record.mayBuild(player.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void rightBlock(PlayerInteractEvent.RightClickBlock event) { interact(event); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void rightItem(PlayerInteractEvent.RightClickItem event) { interact(event); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void leftBlock(PlayerInteractEvent.LeftClickBlock event) {
        interact(event);
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof ServerPlayer player
                && level.getServer().isUnderSpawnProtection(level, event.getPos(), player)) {
            RealmFeedback.send(player, "message.arsenalgraft.spawn_protected", true);
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void entity(PlayerInteractEvent.EntityInteract event) { interact(event); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void entityPart(PlayerInteractEvent.EntityInteractSpecific event) { interact(event); }

    private static void interact(PlayerInteractEvent event) {
        if (event instanceof ICancellableEvent cancellable && event.getLevel() instanceof ServerLevel level) {
            net.minecraft.core.BlockPos target = event.getPos();
            boolean locked = RealmConstruction.locked(level, target);
            if (event instanceof PlayerInteractEvent.RightClickBlock hit)
                locked |= RealmConstruction.locked(level, target.relative(hit.getFace()));
            if (event instanceof PlayerInteractEvent.RightClickItem
                    && event.getEntity().pick(6, 0, true) instanceof net.minecraft.world.phys.BlockHitResult hit)
                locked |= RealmConstruction.locked(level, hit.getBlockPos()) || RealmConstruction.locked(level, hit.getBlockPos().relative(hit.getDirection()));
            if (locked) {
                cancellable.setCanceled(true);
                if (event.getEntity() instanceof ServerPlayer player
                        && (event instanceof PlayerInteractEvent.RightClickBlock || event instanceof PlayerInteractEvent.RightClickItem))
                    player.containerMenu.sendAllDataToRemote();
                RealmFeedback.send(event.getEntity(), "realm.arsenalgraft.work_protected", true); return;
            }
        }
        if (mayBuild(event.getEntity()) || !(event instanceof ICancellableEvent cancellable)) return;
        if (event instanceof PlayerInteractEvent.EntityInteract hit && hit.getTarget() instanceof RealmGateEntity
                || event instanceof PlayerInteractEvent.EntityInteractSpecific precise && precise.getTarget() instanceof RealmGateEntity
                || event instanceof PlayerInteractEvent.RightClickItem && event.getItemStack().has(DataComponents.FOOD)) return;
        cancellable.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player
                && (event instanceof PlayerInteractEvent.RightClickBlock || event instanceof PlayerInteractEvent.RightClickItem))
            player.containerMenu.sendAllDataToRemote();
        RealmFeedback.send(event.getEntity(), "realm.arsenalgraft.visit_only", true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void breaking(BlockEvent.BreakEvent event) {
        if (!mayBuild(event.getPlayer())) {
            event.setCanceled(true);
            RealmFeedback.send(event.getPlayer(), "realm.arsenalgraft.visit_only", true);
        } else if (event.getLevel() instanceof ServerLevel level && RealmConstruction.locked(level, event.getPos())) {
            event.setCanceled(true);
            RealmFeedback.send(event.getPlayer(), "realm.arsenalgraft.work_protected", true);
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player && !mayBuild(player)) {
            event.setCanceled(true);
            RealmFeedback.send(player, "realm.arsenalgraft.visit_only", true);
        } else if (event.getLevel() instanceof ServerLevel level && RealmConstruction.locked(level, event.getPos())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof Player player) {
                RealmFeedback.send(player, "realm.arsenalgraft.work_protected", true);
            }
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void trampling(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof Player player && !mayBuild(player)) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attacking(AttackEntityEvent event) {
        if (!mayBuild(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void damage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var record = RealmSavedData.get(level.getServer()).get(level.dimension().location());
        var actor = ConquestPvP.attacker(event.getSource().getEntity());
        if (record != null && actor != null && !record.mayBuild(actor)) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void explosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var record = RealmSavedData.get(level.getServer()).get(level.dimension().location());
        var actor = ConquestPvP.attacker(event.getExplosion().getIndirectSourceEntity());
        event.getAffectedBlocks().removeIf(pos -> RealmConstruction.locked(level, pos));
        if (record != null && actor != null && !record.mayBuild(actor)) {
            event.getAffectedBlocks().clear(); event.getAffectedEntities().clear();
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void piston(net.neoforged.neoforge.event.level.PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var resolver = event.getStructureHelper();
        if (RealmConstruction.locked(level, event.getPos()) || RealmConstruction.locked(level, event.getFaceOffsetPos())) {
            event.setCanceled(true); return;
        }
        if (resolver != null && resolver.resolve() && (resolver.getToDestroy().stream().anyMatch(pos -> RealmConstruction.locked(level, pos))
                || resolver.getToPush().stream().anyMatch(pos -> RealmConstruction.locked(level, pos)
                || RealmConstruction.locked(level, pos.relative(event.getDirection()))))) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void dropped(LivingDropsEvent event) {
        if (event.getEntity() instanceof Player && event.getEntity().level() instanceof ServerLevel level
                && RealmSavedData.get(level.getServer()).get(level.dimension().location()) != null)
            event.getDrops().forEach(item -> item.getPersistentData().putUUID("RealmDroppedBy", event.getEntity().getUUID()));
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void pickup(ItemEntityPickupEvent.Pre event) {
        if (mayBuild(event.getPlayer())) return;
        var item = event.getItemEntity(); var data = item.getPersistentData();
        if (item.getOwner() == event.getPlayer() || data.hasUUID("RealmDroppedBy")
                && data.getUUID("RealmDroppedBy").equals(event.getPlayer().getUUID())) return;
        event.setCanPickup(TriState.FALSE);
    }
}
