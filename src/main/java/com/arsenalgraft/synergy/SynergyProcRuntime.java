package com.arsenalgraft.synergy;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.network.ArcaneStatePacket;
import com.arsenalgraft.network.WorldVfxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 8 项实战型跨路线“器官共振”反应引擎（Synergy Reactive Procs）。
 *
 * <p>让器官协同不再停留在被动数值加成，而是在真实战斗、浮空/透视联动、护壳震碎、回声重放与低血危急瞬间
 * 触发低频高辨识度的 1-Effect 空间反馈与战术收益，全部内置内置冷却（ICD）避免数值失控或特效刷屏。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class SynergyProcRuntime {
    public static final String VOID_KINETIC = "void_kinetic_resonance";
    public static final String BIO_ELECTRIC = "bio_electric_conduit";
    public static final String HEMO_HYDRAULIC = "hemo_hydraulic_surge";
    public static final String THERMAL_OVERCLOCK = "thermal_overclock";
    public static final String AERIAL_PREDATOR = "aerial_predator";
    public static final String STASIS_BASTION = "stasis_bastion";
    public static final String VENOM_SIPHON = "venom_siphon_catalyst";
    public static final String ECHO_CASCADE = "echo_cascade";

    private static final Map<UUID, Map<String, Long>> ICD = new ConcurrentHashMap<>();

    static {
        PlayerCleanupRegistry.register("SynergyProcRuntime", ICD::remove);
    }

    private SynergyProcRuntime() {}

    public static boolean hasSynergy(ServerPlayer player, String synergyPath) {
        if (player == null || synergyPath == null) return false;
        Set<String> active = SynergyBehavior.activeSynergyIds(player);
        return active.contains(synergyPath);
    }

    private static boolean ready(ServerPlayer player, String procKey, long icdTicks) {
        long now = player.serverLevel().getGameTime();
        Map<String, Long> map = ICD.computeIfAbsent(player.getUUID(), ignored -> new ConcurrentHashMap<>());
        long until = map.getOrDefault(procKey, 0L);
        if (now < until) return false;
        map.put(procKey, now + icdTicks);
        return true;
    }

    /** 攻击前置倍率：虚空动能共振（浮空/透视目标 +35% 破空碎裂）、空中掠食者（滞空猛击 +30%）。 */
    @SubscribeEvent
    public static void onLivingDamagePre(LivingDamageEvent.Pre event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        LivingEntity target = event.getEntity();
        if (target == player || !target.isAlive()) return;
        Set<String> active = SynergyBehavior.activeSynergyIds(player);
        if (active.isEmpty()) return;

        float amount = event.getNewDamage();
        boolean boosted = false;

        // 1. 虚空动能共振：命中浮空(反重力)或透视(声纳)目标额外 +35% 碎裂伤 + 紫色收缩光环
        if (active.contains(VOID_KINETIC)
                && (target.hasEffect(MobEffects.LEVITATION) || target.hasEffect(MobEffects.GLOWING))) {
            amount *= 1.35F;
            boosted = true;
            if (ready(player, VOID_KINETIC, 20L)) {
                WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        0, 1, 0, 2.4F, 0.9F, 0xB6A0FF, 2, 12);
                player.serverLevel().playSound(null, target.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                        SoundSource.PLAYERS, 0.65F, 1.45F);
            }
        }

        // 2. 空中掠食者：离地滞空攻击 +30% 俯冲重击并赋 1.25 秒羽落缓冲
        if (active.contains(AERIAL_PREDATOR) && !player.onGround() && !player.isInWater()) {
            amount *= 1.30F;
            boosted = true;
            if (ready(player, AERIAL_PREDATOR, 35L)) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 25, 0, true, false));
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT,
                        SoundSource.PLAYERS, 0.70F, 1.20F);
            }
        }

        if (boosted) {
            event.setNewDamage(amount);
        }
    }

    /** 攻击后置反馈：热压超频（高温点燃强击退）、毒血催化（毒/虚弱目标吸血并延毒）。 */
    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        LivingEntity target = event.getEntity();
        if (target == player || !target.isAlive() || event.getNewDamage() < 0.5F) return;
        Set<String> active = SynergyBehavior.activeSynergyIds(player);
        if (active.isEmpty()) return;

        // 3. 热压超频：HEAT >= 8 时点燃目标 3 秒并叠加冲击击退
        if (active.contains(THERMAL_OVERCLOCK)) {
            double heat = PlayerBodySignalRuntime.network(player)
                    .read(BodySignal.HEAT).map(v -> v.strength()).orElse(0.0D);
            if (heat >= 8.0D && ready(player, THERMAL_OVERCLOCK, 25L)) {
                target.igniteForSeconds(3.0F);
                Vec3 push = target.position().subtract(player.position());
                if (push.lengthSqr() > 1e-4) {
                    Vec3 dir = push.normalize();
                    target.setDeltaMovement(target.getDeltaMovement().add(dir.x * 0.45D, 0.16D, dir.z * 0.45D));
                    target.hurtMarked = true;
                }
                player.serverLevel().playSound(null, target.blockPosition(), SoundEvents.FIRECHARGE_USE,
                        SoundSource.PLAYERS, 0.45F, 1.35F);
            }
        }

        // 4. 毒血催化：命中中毒/虚弱目标回血 1.5 并延长状态 2 秒
        if (active.contains(VENOM_SIPHON)
                && (target.hasEffect(MobEffects.POISON) || target.hasEffect(MobEffects.WEAKNESS))
                && ready(player, VENOM_SIPHON, 30L)) {
            player.heal(1.5F);
            MobEffectInstance poison = target.getEffect(MobEffects.POISON);
            if (poison != null) {
                target.addEffect(new MobEffectInstance(MobEffects.POISON,
                        Math.min(200, poison.getDuration() + 40), poison.getAmplifier(), true, true));
            }
            WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                    target.getX(), target.getY() + 0.6, target.getZ(),
                    0, 1, 0, 1.6F, 0.75F, 0x80D36B, 0, 10);
        }
    }

    /** 5. 血泵液压涌流：低血（<=60%）施放躯体反射弧时自动喷发血汽震波击退周围并急救回血 3 HP（8 秒 ICD）。 */
    public static void onProtocolCast(ServerPlayer player) {
        if (player == null || !hasSynergy(player, HEMO_HYDRAULIC)) return;
        if (player.getHealth() > player.getMaxHealth() * 0.60F) return;
        if (!ready(player, HEMO_HYDRAULIC, 160L)) return;

        ServerLevel level = player.serverLevel();
        player.heal(3.0F);
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.STEAM_BLAST,
                player.getX(), player.getY() + 0.9, player.getZ(),
                0, 1, 0, 4.2F, 1.0F, 0xE05248, 0, 12);
        level.playSound(null, player.blockPosition(), SoundEvents.PISTON_EXTEND,
                SoundSource.PLAYERS, 0.85F, 0.95F);
        for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(player.position(), player.position()).inflate(4.5D),
                e -> e != player && e.isAlive())) {
            Vec3 away = mob.position().subtract(player.position());
            Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : player.getLookAngle();
            mob.setDeltaMovement(dir.x * 1.15D, 0.35D, dir.z * 1.15D);
            mob.hurtMarked = true;
        }
    }

    /** 6. 生物电导脉络：链式电弧或单次命中 >=2 目标时返还 12 魔能并削减所有自定义反射弧 0.5 秒冷却。 */
    public static void onMultiTargetOrChainArc(ServerPlayer player, int hitCount) {
        if (player == null || hitCount < 2 || !hasSynergy(player, BIO_ELECTRIC)) return;
        if (!ready(player, BIO_ELECTRIC, 30L)) return;
        ArcaneEnergy.restore(player, 12.0D);
        ActiveSkills.reduceProtocolCooldowns(player, 10);
        PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, 0.45F, 1.55F);
    }

    /** 7. 静滞堡垒：静滞护壳震碎时授予 6 秒吸收盾并返还 15 魔能。 */
    public static void onStasisShellShatter(ServerPlayer player, Vec3 center) {
        if (player == null || !hasSynergy(player, STASIS_BASTION)) return;
        if (!ready(player, STASIS_BASTION, 80L)) return;
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 120, 0, true, false));
        ArcaneEnergy.restore(player, 15.0D);
        player.serverLevel().playSound(null, BlockPos.containing(center), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.65F, 1.35F);
    }

    /** 8. 回声级联：回声重放二次引爆时，若具备回声级联共振，则返还该反射弧 15% 冷却并放大回声规模。 */
    public static float onEchoReplayScaleAndRefund(ServerPlayer player, String protocolId) {
        if (player == null || !hasSynergy(player, ECHO_CASCADE)) return 1.0F;
        if (protocolId != null && !protocolId.isEmpty() && ready(player, ECHO_CASCADE, 40L)) {
            int cur = ActiveSkills.protocolCooldown(player, protocolId);
            if (cur > 10) {
                ActiveSkills.setProtocolCooldown(player, protocolId, Math.max(1, Math.round(cur * 0.85F)));
                PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
            }
        }
        return 1.25F;
    }

    public static void clearAll() {
        ICD.clear();
    }
}
