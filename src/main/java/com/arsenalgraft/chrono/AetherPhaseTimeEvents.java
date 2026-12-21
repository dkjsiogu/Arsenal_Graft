package com.arsenalgraft.chrono;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.conquest.ConquestPvP;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.UUID;

/** 时间缓滞场事件：实体跳刻减速、相对论时滞剪切物理增伤以及相位禁闪锁死。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class AetherPhaseTimeEvents {

    private static final String LAST_SHEAR_TICK_KEY = "ArsenalTimeShearTick";
    private static final int SHEAR_COOLDOWN_TICKS = 4;

    private AetherPhaseTimeEvents() {}

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) AetherPhaseTimeFieldRuntime.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        AetherPhaseTimeFieldRuntime.clear();
    }

    @SubscribeEvent
    public static void onEntityTickPre(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return;
        }
        if (entity instanceof LivingEntity living && living.isDeadOrDying()) {
            return;
        }
        if (AetherPhaseTimeFieldRuntime.shouldSuppressEntityTick(entity)) {
            event.setCanceled(true);
        }
    }

    /** 相位锁定：处于活跃缓时场内（timeScale < 0.95）的末影人/潜影贝等生物无法瞬移闪避。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEnderTeleport(EntityTeleportEvent.EnderEntity event) {
        Entity entity = event.getEntity();
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return;
        }
        double timeScale = AetherPhaseTimeFieldRuntime.timeScaleFor(entity);
        if (timeScale < 0.95D) {
            event.setCanceled(true);
            if (entity.level() instanceof ServerLevel serverLevel) {
                Vec3 center = entity.getBoundingBox().getCenter();
                serverLevel.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z,
                        8, 0.25, 0.45, 0.25, 0.02);
            }
        }
    }

    /** 相对论时滞剪切：玩家攻击处于时间缓滞场中的目标时，流速梯度转化为 (1 - timeScale) * 32 物理剪切伤害。 */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onLivingDamagePre(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || !(victim.level() instanceof ServerLevel serverLevel) || event.getNewDamage() <= 0.0F) {
            return;
        }
        ServerPlayer attacker = resolvePlayerAttacker(serverLevel, event.getSource().getEntity());
        if (attacker == null || attacker == victim) {
            return;
        }
        double timeScale = AetherPhaseTimeFieldRuntime.timeScaleFor(victim);
        if (timeScale >= 0.95D) {
            return;
        }
        long now = serverLevel.getGameTime();
        long lastShear = victim.getPersistentData().getLong(LAST_SHEAR_TICK_KEY);
        if (now - lastShear < SHEAR_COOLDOWN_TICKS) {
            return;
        }
        victim.getPersistentData().putLong(LAST_SHEAR_TICK_KEY, now);

        float shearDamage = (float) ((1.0D - timeScale) * 32.0D);
        if (shearDamage <= 0.0F) {
            return;
        }
        event.setNewDamage(event.getNewDamage() + shearDamage);

        Vec3 center = victim.getBoundingBox().getCenter();
        serverLevel.sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z,
                1, 0.1, 0.1, 0.1, 0.0);
        serverLevel.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z,
                10, 0.35, 0.45, 0.35, 0.06);
        serverLevel.playSound(null, victim.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.75F, 1.65F);
        serverLevel.playSound(null, victim.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                SoundSource.PLAYERS, 0.55F, 1.75F);
    }

    private static ServerPlayer resolvePlayerAttacker(ServerLevel level, Entity rawSource) {
        if (rawSource instanceof ServerPlayer direct) {
            return direct;
        }
        UUID ownerId = ConquestPvP.attacker(rawSource);
        return ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
    }
}
