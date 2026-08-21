package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * SENSE：玩家侧振动感知生产者。
 *
 * <p>扫描附近敌对活体，把威胁密度写成 {@code vibration_map}。契约门槛是任一激活 profile
 * 声明输出该信号（bone_stethoscope_array）。此前玩家侧无任何写入源，bone_stethoscope 声明的
 * vibration_map 输出与 variable_neural_stack 的监听因此落空。</p>
 */
public final class VibrationSenseBehavior implements OrganBehavior {

    private static final String SOURCE = "player_vibration";
    static final double VIBRATION_SCAN_RANGE = 10.0D;
    private static final double MIN_VIBRATION = 0.1D;
    private static final double MAX_VIBRATION = 1.0D;
    private static final double STRENGTH_PER_THREAT = 0.2D;
    /** 敌对实体全量扫描的节流间隔(tick):STATE 信号无需每 tick 重扫,密集怪区多玩家时开销可观。 */
    private static final int SCAN_INTERVAL_TICKS = 10;
    private static final java.util.Map<java.util.UUID, Long> LAST_SCAN_TICK =
            new java.util.concurrent.ConcurrentHashMap<>();

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("VibrationSenseBehavior", VibrationSenseBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(java.util.UUID playerId) {
        LAST_SCAN_TICK.remove(playerId);
    }

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 15;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛:任一激活 profile 声明输出 vibration_map。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.VIBRATION_MAP);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        long gameTime = context.gameTime();
        Long last = LAST_SCAN_TICK.get(player.getUUID());
        if (last != null && gameTime - last < SCAN_INTERVAL_TICKS) {
            return;
        }
        LAST_SCAN_TICK.put(player.getUUID(), gameTime);
        record(context.network(), vibrationStrength(player));
    }

    static void record(@Nonnull BodySignalNetwork network, double strength) {
        if (strength <= 0.0D) {
            network.clear(BodySignal.VIBRATION_MAP);
            return;
        }
        network.setState(BodySignal.VIBRATION_MAP, strength, SOURCE, null);
    }

    /** 以玩家为圆心扫描敌对活体,把各敌对距离转成威胁强度。 */
    static double vibrationStrength(@Nonnull ServerPlayer player) {
        AABB searchBox = player.getBoundingBox().inflate(VIBRATION_SCAN_RANGE);
        List<Double> threats = new ArrayList<>();
        for (LivingEntity entity : player.serverLevel().getEntitiesOfClass(LivingEntity.class, searchBox,
                candidate -> isHostileTo(player, candidate))) {
            threats.add((double) player.distanceTo(entity));
        }
        return aggregateThreats(threats);
    }

    /** 敌对距离→振动强度:越近叠加越多,强度夹在 0.1..1.0。 */
    static double aggregateThreats(@Nonnull List<Double> distances) {
        double accumulated = 0.0D;
        for (Double distance : distances) {
            double d = Math.max(0.0D, distance);
            if (d <= 0.001D) {
                accumulated += STRENGTH_PER_THREAT;
                continue;
            }
            double falloff = 1.0D - d / VIBRATION_SCAN_RANGE;
            accumulated += STRENGTH_PER_THREAT * Math.max(0.0D, falloff);
        }
        if (accumulated <= 0.0D) {
            return 0.0D;
        }
        return Math.max(MIN_VIBRATION, Math.min(MAX_VIBRATION, accumulated));
    }

    private static boolean isHostileTo(@Nonnull ServerPlayer player, @Nonnull LivingEntity entity) {
        if (!entity.isAlive() || entity.isRemoved() || entity == player || entity.isAlliedTo(player)) {
            return false;
        }
        if (entity instanceof Enemy) {
            return true;
        }
        return entity instanceof Monster || entity instanceof Mob mob && mob.getTarget() == player;
    }
}
