package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArrowGrip;
import com.arsenalgraft.network.ArrowGripPacket;
import com.arsenalgraft.network.HeldArrowPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/** 主手和副手都空着时才响应使用键。门、箱子、交互实体保留原操作。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArrowGripClient {
    private static final Map<Integer, Integer> HOLDERS = new HashMap<>();
    private static boolean reaching, previousUse;
    private static int lastRefresh;
    private static int recoilTick = Integer.MIN_VALUE;

    private ArrowGripClient() {}

    static void clear() {
        HOLDERS.clear();
        reaching = previousUse = false;
        recoilTick = Integer.MIN_VALUE;
    }

    public static boolean isReaching(Player player) {
        return player != null && player == Minecraft.getInstance().player && reaching;
    }

    public static boolean isHoldingArrow(Player player) {
        return player != null && HOLDERS.containsValue(player.getId());
    }

    public static float throwRecoilProgress(Player player, float partialTicks) {
        if (player == null || player != Minecraft.getInstance().player || recoilTick == Integer.MIN_VALUE) {
            return 0.0F;
        }
        float elapsed = player.tickCount + partialTicks - recoilTick;
        return elapsed < 0.0F || elapsed >= 6.0F
                ? 0.0F
                : 1.0F - elapsed / 6.0F;
    }

    static void accept(HeldArrowPacket packet) {
        if (packet.held()) HOLDERS.put(packet.arrowId(), packet.playerId());
        else HOLDERS.remove(packet.arrowId());
    }

    public static void tick(Minecraft mc) {
        var player = mc.player;
        if (player == null || mc.level == null) return;
        boolean use = mc.options.keyUse.isDown();
        boolean drop = mc.options.keyDrop.isDown();
        if (reaching && (mc.screen != null || drop || !ArrowGrip.freeArm(player))) {
            send(ArrowGripPacket.Action.DROP);
            reaching = false;
        } else if (reaching && !use) {
            send(ArrowGripPacket.Action.RELEASE);
            recoilTick = player.tickCount;
            reaching = false;
        } else if (mc.screen == null && use && !previousUse && !drop && ArrowGrip.freeArm(player)
                && (mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS)) {
            reaching = true;
            lastRefresh = player.tickCount;
            send(ArrowGripPacket.Action.REACH);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.grip.ready"), true);
        } else if (reaching && player.tickCount - lastRefresh >= 10) {
            lastRefresh = player.tickCount;
            send(ArrowGripPacket.Action.REACH);
        }
        previousUse = use;
        if (mc.screen != null || player.tickCount % 3 != 0 || !ArrowGrip.freeArm(player)
                || !player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).hasActiveModification(ArrowGrip.WHISKERS)) return;
        if (HOLDERS.containsValue(player.getId())) {
            preview(player);
        } else {
            for (var arrow : mc.level.getEntitiesOfClass(Arrow.class, player.getBoundingBox().inflate(10),
                    a -> ArrowGrip.incoming(player, a, 10))) {
                Vec3 point = arrow.position();
                mc.level.addParticle(ParticleTypes.END_ROD, point.x, point.y, point.z, 0, 0, 0);
            }
        }
    }

    private static void send(ArrowGripPacket.Action action) {
        PacketDistributor.sendToServer(new ArrowGripPacket(action));
    }

    /** 触须只给出到第一个阻挡面的方向。瞄准线不会穿过实心方块。 */
    private static void preview(Player player) {
        Vec3 from = player.getEyePosition().add(0, -0.1, 0);
        Vec3 aim = player.getLookAngle();
        var hit = player.level().clip(new ClipContext(from, from.add(aim.scale(12)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        for (double i = 1.5; i < from.distanceTo(hit.getLocation()); i += 1.5) {
            Vec3 point = from.add(aim.scale(i));
            player.level().addParticle(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 0, 0, 0);
        }
    }

    @SubscribeEvent
    public static void blockOtherUses(InputEvent.InteractionKeyMappingTriggered event) {
        if (reaching && event.isUseItem()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void followArm(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Arrow arrow) || !arrow.level().isClientSide) return;
        Integer holder = HOLDERS.get(arrow.getId());
        if (holder != null && arrow.level().getEntity(holder) instanceof Player player) {
            arrow.setPos(ArrowGrip.palm(player));
            arrow.setDeltaMovement(Vec3.ZERO);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide) return;
        if (event.getEntity() instanceof Arrow arrow) HOLDERS.remove(arrow.getId());
        if (event.getEntity() instanceof Player player) HOLDERS.values().removeIf(id -> id == player.getId());
    }
}
