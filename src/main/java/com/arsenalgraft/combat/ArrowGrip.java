package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.mixin.ProjectileAccessor;
import com.arsenalgraft.network.ArrowGripPacket.Action;
import com.arsenalgraft.network.HeldArrowPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 空强化臂接取原版普通箭。整段过程只有一支真实箭，携带中不结算命中或拾取。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ArrowGrip {
    public static final ResourceLocation ARM = ResourceLocation.parse("arsenalgraft:reinforced_arm");
    public static final ResourceLocation WHISKERS = ResourceLocation.parse("arsenalgraft:copper_whisker_array");
    public static final double REACH = 2.5;
    private static final Map<UUID, Grip> REACHING = new HashMap<>();
    private static final Map<Arrow, Grip> HELD = new HashMap<>();
    private static final class Grip {
        final ServerPlayer player;
        int renewed;
        Arrow arrow;
        double speed;
        Grip(ServerPlayer player) { this.player = player; }
    }

    static { PlayerCleanupRegistry.register("ArrowGrip", ArrowGrip::cancel); }
    private ArrowGrip() {}

    public static boolean freeArm(Player player) {
        if (!player.isAlive() || player.isSpectator() || player.isUsingItem()
                || !player.getMainHandItem().isEmpty() || WeaponUtils.isWeapon(player.getOffhandItem())) return false;
        for (var mod : player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()) {
            if (mod.isActive() && ARM.equals(mod.getTemplateId())
                    && mod.getComponent("inventory") instanceof InventoryComponent hand && hand.isEmpty()) return true;
        }
        return false;
    }

    public static void input(ServerPlayer player, Action action) {
        var id = player.getUUID();
        if (action == Action.DROP || !freeArm(player) || player.containerMenu != player.inventoryMenu) {
            cancel(id);
            return;
        }
        if (action == Action.RELEASE) {
            Grip grip = REACHING.remove(id);
            if (grip != null) release(grip, grip.player == player && player.tickCount - grip.renewed < 30);
            return;
        }
        Grip grip = REACHING.computeIfAbsent(id, key -> new Grip(player));
        grip.renewed = player.tickCount;
    }

    public static boolean holding(ServerPlayer player) {
        Grip grip = REACHING.get(player.getUUID());
        return grip != null && grip.arrow != null;
    }

    /** 在飞行方向上检查下一步，掠过侧脸的快箭不能穿过手臂的检测窗。 */
    public static boolean approaching(AABB body, Vec3 look, Vec3 pos, Vec3 velocity, double reach) {
        double speed = velocity.length();
        if (!Double.isFinite(speed) || speed < 0.12 || speed > 6 || look.lengthSqr() < 0.99) return false;
        Vec3 offset = pos.subtract(body.getCenter());
        double distance = offset.length();
        if (distance > reach + speed || distance < 0.05 || look.dot(offset) < distance * 0.5
                || offset.dot(velocity) >= 0) return false;
        double closest = Math.min(1, -offset.dot(velocity) / (speed * speed));
        if (offset.add(velocity.scale(closest)).lengthSqr() > reach * reach) return false;
        var hitBox = body.inflate(0.28);
        return hitBox.contains(pos) || hitBox.clip(pos, pos.add(velocity.scale((distance + 1) / speed))).isPresent();
    }

    public static boolean incoming(Player player, Arrow arrow, double reach) {
        if (arrow.getType() != net.minecraft.world.entity.EntityType.ARROW || !arrow.isAlive() || arrow.isNoPhysics()
                || !arrow.getPickupItemStackOrigin().is(Items.ARROW) || arrow.getPierceLevel() > 0) return false;
        var owner = arrow.getOwner();
        if (owner == player || owner != null && owner.isAlliedTo(player)
                || owner instanceof Player other && !player.canHarmPlayer(other)) return false;
        return approaching(player.getBoundingBox(), player.getLookAngle(), arrow.position(), arrow.getDeltaMovement(), reach)
                && clear(player, arrow.position(), player.getEyePosition());
    }

    private static boolean clear(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** 伸手的情况下为主动拦截留出机会，未瞄准的来箭仍由原有护盾处理。 */
    static boolean reserved(ServerPlayer player, Projectile projectile) {
        if (!(projectile instanceof Arrow arrow)) return false;
        if (HELD.containsKey(arrow)) return true;
        Grip grip = REACHING.get(player.getUUID());
        return grip != null && grip.arrow == null && incoming(player, arrow, 10);
    }

    public static Vec3 palm(Player player) {
        Vec3 look = player.getLookAngle();
        var right = Vec3.directionFromRotation(0, player.getYRot() + 90);
        return player.getEyePosition().add(look.scale(0.91)).add(right.scale(0.38)).add(0, -0.26, 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var grip = REACHING.get(player.getUUID());
        if (grip == null) return;
        if (grip.player != player || player.tickCount - grip.renewed >= 30 || !freeArm(player)
                || player.containerMenu != player.inventoryMenu) {
            cancel(player.getUUID());
            return;
        }
        if (grip.arrow == null) {
            var arrows = player.serverLevel().getEntitiesOfClass(Arrow.class, player.getBoundingBox().inflate(REACH + 6),
                    a -> !HELD.containsKey(a) && incoming(player, a, REACH));
            Arrow first = null;
            double soonest = Double.MAX_VALUE;
            for (var candidate : arrows) {
                double time = candidate.distanceToSqr(player.getBoundingBox().getCenter())
                        / candidate.getDeltaMovement().lengthSqr();
                if (time < soonest) {
                    soonest = time;
                    first = candidate;
                }
            }
            if (first == null) return;
            grip.arrow = first;
            grip.speed = first.getDeltaMovement().length();
            HELD.put(first, grip);
            first.setDeltaMovement(Vec3.ZERO);
            first.hurtMarked = true;
            first.hasImpulse = true;
            player.playNotifySound(SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.85F, 1.4F);
            player.serverLevel().sendParticles(ParticleTypes.CRIT,
                    first.getX(), first.getY(), first.getZ(), 8, 0.18, 0.18, 0.18, 0.12);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.grip.caught"), true);
            com.arsenalgraft.network.BodySignalEventPacket.send(player,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.ARROW_CATCH, 1.0F);
            share(grip, true);
        }
        var arrow = grip.arrow;
        if (arrow.isRemoved() || arrow.level() != player.level()) {
            cancel(player.getUUID());
            return;
        }
        Vec3 hand = palm(player);
        arrow.setPos(clear(player, player.getEyePosition(), hand) ? hand : player.getEyePosition());
        if (player.tickCount % 6 == 0) player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK,
                arrow.getX(), arrow.getY(), arrow.getZ(), 1, 0.015, 0.015, 0.015, 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stopHeldArrow(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Arrow arrow && !arrow.level().isClientSide && HELD.containsKey(arrow)) {
            event.setCanceled(true);
        }
    }

    private static void share(Grip grip, boolean held) {
        if (grip.player.connection == null || !grip.player.connection.isAcceptingMessages()) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(grip.player,
                new HeldArrowPacket(grip.player.getId(), grip.arrow.getId(), held));
    }

    private static void cancel(UUID id) {
        var grip = REACHING.remove(id);
        if (grip != null) release(grip, false);
    }

    private static void release(Grip grip, boolean fire) {
        Arrow arrow = grip.arrow;
        if (arrow == null) return;
        HELD.remove(arrow);
        share(grip, false);
        if (arrow.isRemoved()) return;
        var player = grip.player;
        if (fire && player.level() == arrow.level()) {
            var aim = player.getLookAngle();
            // 和原版射箭一样从眼前出发，不能从伸过玻璃的手掌穿墙发射。
            arrow.setPos(player.getEyePosition().add(0, -0.1, 0));
            var pickup = arrow.pickup;
            arrow.setOwner(player);
            arrow.pickup = pickup;
            ((ProjectileAccessor) arrow).arsenalgraft$setLeftOwner(false);
            arrow.shoot(aim.x, aim.y, aim.z, (float) grip.speed, 0);
            player.playNotifySound(SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.6F, 1.15F);
            player.playNotifySound(SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.45F, 1.5F);
            for (int step = 1; step <= 3; step++) {
                Vec3 pt = arrow.position().add(aim.scale(step * 0.45));
                player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        pt.x, pt.y, pt.z, 3, 0.06, 0.06, 0.06, 0.04);
            }
            player.serverLevel().sendParticles(ParticleTypes.CRIT,
                    arrow.getX(), arrow.getY(), arrow.getZ(), 6, 0.12, 0.12, 0.12, 0.18);
            com.arsenalgraft.network.BodySignalEventPacket.send(player,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.ARROW_REDIRECT, 1.0F);
            com.arsenalgraft.progression.ArsenalProgression.recordArrowGripRedirect(player);
        } else {
            arrow.setDeltaMovement(0, -0.08, 0);
        }
        arrow.hasImpulse = true;
        arrow.hurtMarked = true;
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (event.getEntity() instanceof ServerPlayer player) cancel(player.getUUID());
        if (event.getEntity() instanceof Arrow arrow && HELD.containsKey(arrow)) {
            cancel(HELD.get(arrow).player.getUUID());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        REACHING.clear();
        HELD.clear();
    }
}
