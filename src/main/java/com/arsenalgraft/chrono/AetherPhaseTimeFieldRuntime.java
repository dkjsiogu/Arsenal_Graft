package com.arsenalgraft.chrono;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 以太相时间缓滞领域——服务器权威的"越靠近玩家一切越慢"运行时。
 *
 * <p>设计:
 * <ul>
 *   <li>安装 {@code aether_phase_time_field} 的玩家成为领域中心;</li>
 *   <li>领域所有者自己不受减速;其他玩家、生物、弹射物、掉落物、方块实体都按距离减速;</li>
 *   <li>服务端每 tick 刷新状态,提供 Mixin 查询入口。</li>
 * </ul>
 * </p>
 */
public final class AetherPhaseTimeFieldRuntime {

    public static final ResourceLocation TIME_FIELD_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aether_phase_time_field");

    /** 能量来源:以太相引擎。当前引擎无限供能,所以时间场不扣能量。 */
    public static final ResourceLocation AETHER_ENGINE_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aether_phase_engine");

    public static final double DEFAULT_RADIUS = 8.0;
    public static final double DEFAULT_STRENGTH = 0.05;

    /** 时间场维持消耗(每 tick)。当前引擎无限,consume 不实际扣池;后续经济接管后作为真实消耗。 */
    public static final double MAINTENANCE_COST_PER_TICK = 0.5;

    private static final ConcurrentMap<UUID, FieldState> FIELD_STATES = new ConcurrentHashMap<>();

    private AetherPhaseTimeFieldRuntime() {}

    /** 每 tick 刷新在线玩家的领域状态。 */
    public static void tickAll(ServerLevel level) {
        List<ServerPlayer> players = level.getServer().getPlayerList().getPlayers();
        Set<UUID> online = ConcurrentHashMap.newKeySet();
        for (ServerPlayer player : players) {
            online.add(player.getUUID());
            if (player.level() != level) {
                continue;
            }
            boolean active = hasTimeField(player);
            if (active) {
                // 显式请求能量:无限引擎下 consume 返回请求量且不扣池,后续经济接管后自动变真实消耗。
                com.arsenalgraft.energy.AetherPhaseEnergy.consume(player, MAINTENANCE_COST_PER_TICK);
                FieldState state = FIELD_STATES.computeIfAbsent(player.getUUID(), uuid -> new FieldState());
                state.center = player.position();
                state.dimensionKey = level.dimension().location().toString();
                state.ownerUuid = player.getUUID();
                // 每 tick 广播领域状态(10 tick 一次足够,这里用 tick 号节流)。
                if (player.tickCount % 10 == 0) {
                    com.arsenalgraft.network.SyncAetherPhaseFieldPacket.broadcast(player);
                }
            } else {
                FIELD_STATES.remove(player.getUUID());
            }
        }
        // 清除掉线玩家的残留状态。
        FIELD_STATES.keySet().removeIf(uuid -> !online.contains(uuid));
    }

    /** 玩家是否安装并激活时间缓滞改造,且拥有以太相引擎作为能量来源。 */
    public static boolean hasTimeField(Player player) {
        if (player == null) {
            return false;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean hasField = false;
        boolean hasEngine = false;
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            if (TIME_FIELD_TEMPLATE.equals(mod.getTemplateId())) {
                hasField = true;
            } else if (AETHER_ENGINE_TEMPLATE.equals(mod.getTemplateId())) {
                hasEngine = true;
            }
        }
        return hasField && hasEngine;
    }

    /** 查询实体当前时间倍率 (0,1]。领域所有者返回 1.0。 */
    public static double timeScaleFor(Entity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return 1.0;
        }
        FieldState best = nearestField(entity.level(), entity.getX(), entity.getY(), entity.getZ());
        if (best == null) {
            return 1.0;
        }
        if (entity instanceof Player && entity.getUUID().equals(best.ownerUuid)) {
            return 1.0;
        }
        return best.field.scaleAt(best.center.x, best.center.y, best.center.z,
                entity.getX(), entity.getY(), entity.getZ());
    }

    /** 查询方块实体当前时间倍率。 */
    public static double timeScaleFor(BlockEntity blockEntity) {
        if (blockEntity == null || blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide) {
            return 1.0;
        }
        double x = blockEntity.getBlockPos().getX() + 0.5;
        double y = blockEntity.getBlockPos().getY() + 0.5;
        double z = blockEntity.getBlockPos().getZ() + 0.5;
        FieldState best = nearestField(blockEntity.getLevel(), x, y, z);
        if (best == null) {
            return 1.0;
        }
        return best.field.scaleAt(best.center.x, best.center.y, best.center.z, x, y, z);
    }

    /** 查询世界坐标的时间倍率(服务端/工具用)。 */
    public static double timeScaleAt(Level level, double x, double y, double z) {
        if (level.isClientSide) {
            return 1.0;
        }
        FieldState best = nearestField(level, x, y, z);
        return best == null ? 1.0 : best.field.scaleAt(best.center.x, best.center.y, best.center.z, x, y, z);
    }

    /** Mixin 用:当前实体本 tick 是否应被跳过(确定性伪随机采样)。 */
    public static boolean shouldSuppressEntityTick(Entity entity) {
        double scale = timeScaleFor(entity);
        if (scale >= 1.0) {
            return false;
        }
        long seed = entity.getId() * 1009L + entity.level().getGameTime();
        return deterministicSample(seed, 10_000L) > scale;
    }

    /** Mixin 用:当前方块实体本 tick 是否应被跳过。 */
    public static boolean shouldSuppressBlockEntityTick(BlockEntity blockEntity) {
        double scale = timeScaleFor(blockEntity);
        if (scale >= 1.0) {
            return false;
        }
        long seed = blockEntity.getBlockPos().asLong() * 31L
                + (blockEntity.getLevel() != null ? blockEntity.getLevel().getGameTime() : 0);
        return deterministicSample(seed, 10_000L) > scale;
    }

    /** Mixin 用:实体移动/攻击等速率缩放。 */
    public static double motionScaleFor(Entity entity) {
        return Math.max(0.01, timeScaleFor(entity));
    }

    /** 获取某个实体到最近领域中心的距离(方块);不在领域内返回无穷大。 */
    public static double distanceToNearestField(Entity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return Double.MAX_VALUE;
        }
        FieldState best = nearestField(entity.level(), entity.getX(), entity.getY(), entity.getZ());
        if (best == null) {
            return Double.MAX_VALUE;
        }
        return entity.position().distanceTo(best.center);
    }

    /** 客户端渲染用:某实体是否在时间场内(客户端由同步状态驱动,见后续包)。 */
    public static boolean isInFieldClient(Entity entity) {
        return false; // 占位:后续由客户端同步状态实现;服务端不用这个。
    }

    private static FieldState nearestField(Level level, double x, double y, double z) {
        String dimension = level.dimension().location().toString();
        FieldState best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (FieldState state : FIELD_STATES.values()) {
            if (!dimension.equals(state.dimensionKey)) {
                continue;
            }
            double dx = state.center.x - x;
            double dy = state.center.y - y;
            double dz = state.center.z - z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = state;
            }
        }
        return best;
    }

    private static double deterministicSample(long seed, long modulus) {
        return Math.floorMod(seed, modulus) / (double) modulus;
    }

    private static final class FieldState {
        Vec3 center = Vec3.ZERO;
        String dimensionKey = "";
        UUID ownerUuid = null;
        final AetherPhaseTimeField field = new AetherPhaseTimeField(DEFAULT_RADIUS, DEFAULT_STRENGTH);
    }
}