package com.arsenalgraft.body;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.network.WorldVfxPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 临床手术台植入/拆卸仪式的服务端状态：排异信号注入与真实属性衰减期，不依赖原版药水壳。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ClinicalSurgeryRitual {

    public static final int POST_OP_DURATION_TICKS = 100;
    public static final double POST_OP_REJECTION_SPIKE = 4.5D;
    private static final double MAX_ATTACK_DAMPENING = -0.20D;
    private static final double MAX_SPEED_DAMPENING = -0.18D;

    private static final ResourceLocation POST_OP_ATTACK_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "post_op_attack_dampening");
    private static final ResourceLocation POST_OP_SPEED_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "post_op_speed_dampening");

    private static final Map<UUID, Integer> POST_OP_TICKS = new ConcurrentHashMap<>();

    private ClinicalSurgeryRitual() {}

    public static void trigger(ServerPlayer player, boolean implant) {
        PlayerBodySignalRuntime.network(player).setState(
                BodySignal.REJECTION, POST_OP_REJECTION_SPIKE, "clinical_surgery", null);
        POST_OP_TICKS.put(player.getUUID(), POST_OP_DURATION_TICKS);
        applyPostOpModifiers(player, 1.0D);
        BodySignalEventPacket.send(player,
                implant ? BodySignalEventPacket.EventKind.SURGERY_IMPLANT
                        : BodySignalEventPacket.EventKind.SURGERY_EXTRACT,
                POST_OP_DURATION_TICKS / 20.0F);
        if (player.level() instanceof ServerLevel serverLevel) {
            int colorRgb = implant ? 0x5CE6F5 : 0xFFAE38;
            WorldVfxPacket.broadcast(serverLevel, WorldVfxPacket.Kind.PULSE_RING,
                    player.getX(), player.getY() + 0.9D, player.getZ(),
                    0.0F, 1.0F, 0.0F, 2.4F, 1.0F, colorRgb, 1, 20);
            for (int i = 0; i < 16; i++) {
                double angle = i * (Math.PI * 2.0D / 16.0D);
                double radius = 0.85D;
                double height = 0.2D + (i / 16.0D) * 1.9D;
                serverLevel.sendParticles(ParticleTypes.END_ROD,
                        player.getX() + Math.cos(angle) * radius,
                        player.getY() + height,
                        player.getZ() + Math.sin(angle) * radius,
                        1, 0.02D, 0.04D, 0.02D, 0.01D);
            }
        }
    }

    public static double postOpDampeningFactor(int remainingTicks) {
        if (remainingTicks <= 0) return 0.0D;
        return Math.min(1.0D, remainingTicks / (double) POST_OP_DURATION_TICKS);
    }

    public static int remainingTicks(UUID playerId) {
        return POST_OP_TICKS.getOrDefault(playerId, 0);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Integer remaining = POST_OP_TICKS.get(player.getUUID());
        if (remaining == null) return;
        int next = remaining - 1;
        if (next <= 0) {
            POST_OP_TICKS.remove(player.getUUID());
            clearPostOpModifiers(player);
            clearClinicalRejection(player);
            return;
        }
        POST_OP_TICKS.put(player.getUUID(), next);
        if (next % 10 == 0) {
            double factor = postOpDampeningFactor(next);
            applyPostOpModifiers(player, factor);
            PlayerBodySignalRuntime.network(player).setState(
                    BodySignal.REJECTION, POST_OP_REJECTION_SPIKE * factor, "clinical_surgery", null);
        }
        // 前 2 秒留给植入成功/共振觉醒 ActionBar 喜报完整展示，仅在剩余 3/2/1 秒提示排异恢复。
        if (next == 60 || next == 40 || next == 20) {
            sendPostOpStatus(player, next);
        }
    }

    private static void sendPostOpStatus(ServerPlayer player, int remainingTicks) {
        int seconds = Math.max(1, (remainingTicks + 19) / 20);
        player.displayClientMessage(Component.translatable("message.arsenalgraft.surgery.post_op_status", seconds), true);
    }

    private static void clearClinicalRejection(ServerPlayer player) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        network.read(BodySignal.REJECTION).ifPresent(val -> {
            if ("clinical_surgery".equals(val.source())) {
                network.clear(BodySignal.REJECTION);
            }
        });
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            POST_OP_TICKS.remove(player.getUUID());
            clearPostOpModifiers(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            POST_OP_TICKS.remove(player.getUUID());
            clearPostOpModifiers(player);
        }
    }

    private static void applyPostOpModifiers(ServerPlayer player, double factor) {
        applyModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), POST_OP_ATTACK_ID, MAX_ATTACK_DAMPENING * factor);
        applyModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), POST_OP_SPEED_ID, MAX_SPEED_DAMPENING * factor);
    }

    private static void clearPostOpModifiers(ServerPlayer player) {
        AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) attack.removeModifier(POST_OP_ATTACK_ID);
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(POST_OP_SPEED_ID);
    }

    private static void applyModifier(AttributeInstance instance, ResourceLocation id, double amount) {
        if (instance == null) return;
        instance.removeModifier(id);
        if (Math.abs(amount) > 1e-4D) {
            instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }
}
