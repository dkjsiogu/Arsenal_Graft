package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 巨构镇守机制考题：高频脉冲猎手、谐振相位信标与区块环境异化场。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ConquestEncounterMechanics {

    public static final String AFFIX_KEY = "ConquestAffix";
    public static final String SHIELD_BROKEN_KEY = "ConquestPulseBrokenUntil";

    public static final int PULSE_SCAN_INTERVAL = 80;
    public static final int RESONANCE_PERIOD = 200;
    public static final int RESONANCE_OVERLOAD_START = 120;
    public static final int ANOMALY_ROTATE_TICKS = 300;
    public static final double PULSE_SPEED_THRESHOLD = 0.075D;
    public static final int HYPOXIC_DRAIN_PER_TICK = 6;
    private static final double MOTION_SMOOTHING = 0.8D;
    private static final double MAX_SAMPLED_STEP = 1.0D;

    private static final ResourceLocation GRAVITY_BOG_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "conquest_gravity_bog");

    private static final Map<UUID, MotionSample> MOTION = new ConcurrentHashMap<>();
    private static final Set<UUID> HYPOXIC = ConcurrentHashMap.newKeySet();

    private static final class MotionSample {
        Vec3 last;
        double speed;
    }

    public enum Affix {
        NONE,
        PULSE_HUNTER,
        RESONANCE_BEACON
    }

    public enum AnomalyKind {
        NONE,
        HYPOXIC_PRESSURE,
        GRAVITY_BOG
    }

    private ConquestEncounterMechanics() {}

    public static Affix assignAffix(int stage, int wave, int spawned) {
        if (stage < 2 || wave == 3) return Affix.NONE;
        if (spawned % 5 == 1) return Affix.PULSE_HUNTER;
        if (spawned % 5 == 3) return Affix.RESONANCE_BEACON;
        return Affix.NONE;
    }

    public static void tagMob(Mob mob, Affix affix, int stage) {
        if (affix == Affix.NONE) return;
        mob.getPersistentData().putString(AFFIX_KEY, affix.name());
        String key = affix == Affix.PULSE_HUNTER
                ? "entity.arsenalgraft.conquest_pulse_hunter"
                : "entity.arsenalgraft.conquest_resonance_beacon";
        mob.setCustomName(Component.translatable(key, stage));
        mob.setCustomNameVisible(true);
    }

    public static Affix readAffix(@Nullable Mob mob) {
        if (mob == null) return Affix.NONE;
        String raw = mob.getPersistentData().getString(AFFIX_KEY);
        if (raw.isEmpty()) return Affix.NONE;
        try {
            return Affix.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return Affix.NONE;
        }
    }

    /** 高频脉冲猎手判定：高速移动或高频挥击触发穿透扫描；静默潜伏或开启局部缓时场可规避。 */
    public static boolean pulseHunterHits(double horizontalSpeed, boolean recentlyAttacked,
                                          boolean silentStealth, boolean timeFieldActive) {
        if (silentStealth || timeFieldActive) return false;
        return horizontalSpeed > PULSE_SPEED_THRESHOLD || recentlyAttacked;
    }

    /** 谐振相位信标承伤倍率：常态 90% 减伤（0.10x），相位过载 4 秒窗口期暴露 2.50x 弱点。 */
    public static double resonanceDamageMultiplier(int ageTicks) {
        int phase = Math.floorMod(ageTicks, RESONANCE_PERIOD);
        return phase >= RESONANCE_OVERLOAD_START ? 2.50D : 0.10D;
    }

    public static boolean isResonanceOverloaded(int ageTicks) {
        return Math.floorMod(ageTicks, RESONANCE_PERIOD) >= RESONANCE_OVERLOAD_START;
    }

    public static AnomalyKind activeAnomaly(int stage, int elapsedTicks) {
        if (stage < 3 || elapsedTicks < 40) return AnomalyKind.NONE;
        int phase = (elapsedTicks / ANOMALY_ROTATE_TICKS) % 2;
        return phase == 0 ? AnomalyKind.HYPOXIC_PRESSURE : AnomalyKind.GRAVITY_BOG;
    }

    /** 水平速度的指数平滑：服务端玩家的 deltaMovement 不随移动包更新，只能按相邻 tick 的位置差估算。 */
    public static double smoothedSpeed(double previous, double displacement) {
        double step = Math.min(Math.max(0.0D, displacement), MAX_SAMPLED_STEP);
        return previous * MOTION_SMOOTHING + step * (1.0D - MOTION_SMOOTHING);
    }

    /** 缺氧场每 tick 的氧气：原版水外每 tick 回 4 点，扣得比回得多才会真正见底。 */
    public static int hypoxicAir(int air) {
        return Math.max(-20, air - HYPOXIC_DRAIN_PER_TICK);
    }

    public static boolean anomalyMitigated(AnomalyKind kind, Collection<String> installedPaths, Collection<String> tags) {
        if (kind == AnomalyKind.NONE) return true;
        if (kind == AnomalyKind.HYPOXIC_PRESSURE) {
            return installedPaths.contains("tidal_lung")
                    || installedPaths.contains("subdermal_pressure_membrane")
                    || installedPaths.contains("governor_amplifier")
                    || installedPaths.contains("chemical_liver_lobe")
                    || tags.contains("sustain")
                    || tags.contains("respiration");
        }
        return installedPaths.contains("speed_boost")
                || installedPaths.contains("pneumatic_lung_sac")
                || installedPaths.contains("wing_membrane_scapula")
                || installedPaths.contains("momentum_burn_gland")
                || installedPaths.contains("arcane_sprint")
                || tags.contains("mobility");
    }

    public static void tickBattle(ConquestBattle battle, Collection<Mob> units) {
        int elapsed = battle.elapsed();
        var participants = battle.participants();
        if (participants.isEmpty()) return;

        for (ServerPlayer player : participants) {
            sampleMotion(player);
            if (HYPOXIC.contains(player.getUUID())) {
                player.setAirSupply(hypoxicAir(player.getAirSupply()));
            }
        }

        for (Mob mob : units) {
            if (!mob.isAlive()) continue;
            Affix affix = readAffix(mob);
            if (affix == Affix.PULSE_HUNTER) {
                int mod = elapsed % PULSE_SCAN_INTERVAL;
                if (mod == PULSE_SCAN_INTERVAL - 20) {
                    telegraphPulseHunter(battle, mob, participants);
                } else if (mod == 0) {
                    runPulseHunterScan(battle, mob, participants);
                }
            } else if (affix == Affix.RESONANCE_BEACON && elapsed % 20 == 0) {
                runResonanceBeaconTick(battle, mob, units, participants);
            }
        }

        AnomalyKind anomaly = activeAnomaly(battle.stage(), elapsed);
        if (elapsed % 20 == 0) {
            if (anomaly != AnomalyKind.NONE && (elapsed % ANOMALY_ROTATE_TICKS) < 20) {
                String key = anomaly == AnomalyKind.HYPOXIC_PRESSURE
                        ? "message.arsenalgraft.conquest.anomaly_hypoxic"
                        : "message.arsenalgraft.conquest.anomaly_gravity";
                for (ServerPlayer player : participants) {
                    player.displayClientMessage(Component.translatable(key), true);
                }
            }
            for (ServerPlayer player : participants) {
                applyAnomalyToPlayer(battle, player, anomaly);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayerAnomaly(player);
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearPlayerAnomaly(player);
    }

    public static void clearBattleEffects(Collection<ServerPlayer> participants) {
        for (ServerPlayer player : participants) {
            clearPlayerAnomaly(player);
        }
    }

    private static void sampleMotion(ServerPlayer player) {
        MotionSample sample = MOTION.computeIfAbsent(player.getUUID(), id -> new MotionSample());
        Vec3 now = player.position();
        double displacement = sample.last == null ? 0.0D : Math.hypot(now.x - sample.last.x, now.z - sample.last.z);
        sample.speed = smoothedSpeed(sample.speed, displacement);
        sample.last = now;
    }

    private static double horizontalSpeed(ServerPlayer player) {
        MotionSample sample = MOTION.get(player.getUUID());
        return sample == null ? 0.0D : sample.speed;
    }

    private static void clearPlayerAnomaly(ServerPlayer player) {
        HYPOXIC.remove(player.getUUID());
        MOTION.remove(player.getUUID());
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(GRAVITY_BOG_ID);
    }

    private static void telegraphPulseHunter(ConquestBattle battle, Mob hunter, Collection<ServerPlayer> participants) {
        battle.level().playSound(null, hunter.blockPosition(), SoundEvents.WARDEN_TENDRIL_CLICKS,
                SoundSource.HOSTILE, 0.9F, 1.5F);
        for (ServerPlayer player : participants) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_telegraph"), true);
        }
    }

    public static float adjustIncomingDamageOnMob(Mob victim, float amount) {
        Affix affix = readAffix(victim);
        if (affix == Affix.RESONANCE_BEACON) {
            return (float) (amount * resonanceDamageMultiplier(victim.tickCount));
        }
        if (affix == Affix.PULSE_HUNTER) {
            long brokenUntil = victim.getPersistentData().getLong(SHIELD_BROKEN_KEY);
            if (victim.level().getGameTime() <= brokenUntil) {
                return amount * 1.50F;
            }
        }
        return amount;
    }

    private static void runPulseHunterScan(ConquestBattle battle, Mob hunter, Collection<ServerPlayer> participants) {
        battle.level().playSound(null, hunter.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE,
                SoundSource.HOSTILE, 0.85F, 1.45F);
        for (ServerPlayer player : participants) {
            double horizontalSpeed = horizontalSpeed(player);
            boolean recentAttack = !PlayerBodySignalRuntime.network(player).pulses(BodySignal.ATTACK_REQUEST).isEmpty()
                    || player.swinging;
            boolean silentStealth = hasStealthOrgan(player) && (player.isShiftKeyDown() || horizontalSpeed < PULSE_SPEED_THRESHOLD);
            boolean inTimeField = AetherPhaseTimeFieldRuntime.hasActiveFieldFor(player);
            if (pulseHunterHits(horizontalSpeed, recentAttack, silentStealth, inTimeField)) {
                float pulseDmg = battle.budget().rawHit(false, battle.difficulty()) * 0.65F;
                player.hurt(battle.level().damageSources().sonicBoom(hunter), pulseDmg);
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_hit"), true);
            } else if (inTimeField || hunter.distanceToSqr(player) <= 49.0D) {
                hunter.getPersistentData().putLong(SHIELD_BROKEN_KEY, battle.level().getGameTime() + 60L);
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.pulse_evaded"), true);
            }
        }
    }

    private static void runResonanceBeaconTick(ConquestBattle battle, Mob beacon,
                                               Collection<Mob> allies, Collection<ServerPlayer> participants) {
        boolean overloaded = isResonanceOverloaded(beacon.tickCount);
        beacon.setGlowingTag(overloaded);
        beacon.setCustomName(Component.translatable(overloaded
                ? "entity.arsenalgraft.conquest_resonance_beacon_overload"
                : "entity.arsenalgraft.conquest_resonance_beacon_shield", battle.stage()));
        if (!overloaded) {
            for (Mob ally : allies) {
                if (ally.isAlive() && ally != beacon && ally.getHealth() < ally.getMaxHealth()) {
                    ally.heal(ally.getMaxHealth() * 0.025F);
                }
            }
        } else if (Math.floorMod(beacon.tickCount, RESONANCE_PERIOD) < RESONANCE_OVERLOAD_START + 20) {
            battle.level().playSound(null, beacon.blockPosition(), SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.HOSTILE, 1.0F, 1.6F);
            for (ServerPlayer player : participants) {
                player.displayClientMessage(Component.translatable("message.arsenalgraft.conquest.beacon_overload"), true);
            }
        }
    }

    private static void applyAnomalyToPlayer(ConquestBattle battle, ServerPlayer player, AnomalyKind anomaly) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(GRAVITY_BOG_ID);
        HYPOXIC.remove(player.getUUID());
        if (anomaly == AnomalyKind.NONE) return;

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Set<String> paths = new LinkedHashSet<>();
        Set<String> tags = new LinkedHashSet<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            paths.add(mod.getTemplateId().getPath());
            ModificationTemplate template = mod.getTemplate();
            if (template != null) tags.addAll(template.getTags());
        }
        if (anomalyMitigated(anomaly, paths, tags)) return;

        if (anomaly == AnomalyKind.HYPOXIC_PRESSURE) {
            HYPOXIC.add(player.getUUID());
            if (player.getAirSupply() <= 0) {
                player.hurt(battle.level().damageSources().drown(),
                        Math.max(2.0F, battle.budget().rawHit(false, battle.difficulty()) * 0.15F));
            }
        } else if (anomaly == AnomalyKind.GRAVITY_BOG && speed != null) {
            speed.addTransientModifier(new AttributeModifier(GRAVITY_BOG_ID, -0.45D,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static boolean hasStealthOrgan(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            String path = mod.getTemplateId().getPath();
            if (path.equals("silent_veil") || path.equals("earth_vein_drill_spine")) {
                return true;
            }
        }
        return false;
    }
}
