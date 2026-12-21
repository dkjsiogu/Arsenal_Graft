package com.arsenalgraft.chrono;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 以太相时间缓滞领域——服务器权威的"越靠近玩家一切越慢"运行时。
 */
public final class AetherPhaseTimeFieldRuntime {

    public static final ResourceLocation TIME_FIELD_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aether_phase_time_field");

    /** 动力源资格；仅安装引擎即可提供中期基础缓时场，搭配电容组扩展至满载 12 格领域。 */
    public static final ResourceLocation AETHER_ENGINE_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "aether_phase_engine");

    public static final double DEFAULT_RADIUS = 12.0;
    public static final double DEFAULT_STRENGTH = 0.05;

    /** 满载电容功率需求（每 tick）：与单座电弧电容组完美咬合，推进领域至 12 格满半径。 */
    public static final double FULL_POWER_DEMAND = 2.0;

    /** 仅凭以太相引擎直驱时的基础满足度（对应约 8.5 格实用半径与明显中心凝滞感）。 */
    public static final double BASELINE_ENGINE_SATISFACTION = 0.55;

    /** 掉压时半径的保底比例。 */
    private static final double MIN_RADIUS_FRACTION = 0.35;

    private static final ConcurrentMap<UUID, FieldState> FIELD_STATES = new ConcurrentHashMap<>();

    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<List<FieldState>>> CELLS = new HashMap<>();

    private AetherPhaseTimeFieldRuntime() {}

    public static boolean hasActiveFieldFor(ServerPlayer player) {
        return player != null && FIELD_STATES.containsKey(player.getUUID());
    }

    /** 每 tick 刷新在线玩家的领域状态。 */
    public static void tickAll(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            boolean active = hasTimeField(player);
            if (active) {
                double satisfaction = drawCapacitorCharge(player);
                updateField(player.getUUID(), level.dimension(), player.position(), satisfaction);
                hintStarvedChain(player, satisfaction);
                if (player.tickCount % 10 == 0) {
                    com.arsenalgraft.network.SyncAetherPhaseFieldPacket.broadcast(player);
                }
            } else {
                remove(player.getUUID());
            }
        }
    }

    static void updateField(UUID owner, ResourceKey<Level> dimension, Vec3 center, double satisfaction) {
        FieldState state = FIELD_STATES.computeIfAbsent(owner, FieldState::new);
        state.center = center;
        state.applyPower(satisfaction);
        state.indexAt(dimension);
    }

    static void remove(UUID owner) {
        FieldState state = FIELD_STATES.remove(owner);
        if (state != null) state.unindex();
        LAST_STARVED_HINT.remove(owner);
    }

    static void clear() {
        FIELD_STATES.clear();
        CELLS.clear();
        LAST_STARVED_HINT.clear();
    }

    /** 玩家当前生效的场参数(已按功率满足度降效);没有领域时返回 null。 */
    public static AetherPhaseTimeField effectiveField(Player player) {
        FieldState state = player == null ? null : FIELD_STATES.get(player.getUUID());
        return state == null ? null : state.field;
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
        return timeScaleAt(entity.level().dimension(), entity.getX(), entity.getY(), entity.getZ(), entity.getUUID());
    }

    /** 查询方块实体当前时间倍率。 */
    public static double timeScaleFor(BlockEntity blockEntity) {
        if (blockEntity == null || blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide) {
            return 1.0;
        }
        double x = blockEntity.getBlockPos().getX() + 0.5;
        double y = blockEntity.getBlockPos().getY() + 0.5;
        double z = blockEntity.getBlockPos().getZ() + 0.5;
        return timeScaleAt(blockEntity.getLevel().dimension(), x, y, z, null);
    }

    /** 查询世界坐标的时间倍率(服务端/工具用)。 */
    public static double timeScaleAt(Level level, double x, double y, double z) {
        if (level.isClientSide) {
            return 1.0;
        }
        return timeScaleAt(level.dimension(), x, y, z, null);
    }

    static double timeScaleAt(ResourceKey<Level> dimension, double x, double y, double z, UUID excludedOwner) {
        FieldState best = strongestField(dimension, x, y, z, excludedOwner);
        return best == null ? 1.0 : best.field.scaleAt(best.center.x, best.center.y, best.center.z, x, y, z);
    }

    /** Mixin 用:当前实体本 tick 是否应被跳过(确定性伪随机采样)。 */
    public static boolean shouldSuppressEntityTick(Entity entity) {
        double scale = timeScaleFor(entity);
        if (scale >= 1.0) {
            return false;
        }
        return AetherPhaseTimeField.shouldSuppressTick(entity.getId() * 1009L,
                entity.level().getGameTime(), scale);
    }

    /** Mixin 用:当前方块实体本 tick 是否应被跳过。 */
    public static boolean shouldSuppressBlockEntityTick(BlockEntity blockEntity) {
        double scale = timeScaleFor(blockEntity);
        if (scale >= 1.0) {
            return false;
        }
        return AetherPhaseTimeField.shouldSuppressTick(blockEntity.getBlockPos().asLong(),
                blockEntity.getLevel().getGameTime(), scale);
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
        FieldState best = strongestField(entity.level().dimension(), entity.getX(), entity.getY(), entity.getZ(), null);
        if (best == null) {
            return Double.MAX_VALUE;
        }
        return entity.position().distanceTo(best.center);
    }

    private static FieldState strongestField(ResourceKey<Level> dimension, double x, double y, double z, UUID excludedOwner) {
        if (FIELD_STATES.isEmpty()) return null;
        var cells = CELLS.get(dimension);
        if (cells == null) return null;
        List<FieldState> candidates = cells.get(ChunkPos.asLong(SectionPos.blockToSectionCoord(x),
                SectionPos.blockToSectionCoord(z)));
        if (candidates == null) return null;
        FieldState best = null;
        double strongestScale = 1.0;
        for (int i = 0; i < candidates.size(); i++) {
            FieldState state = candidates.get(i);
            if (state.ownerUuid.equals(excludedOwner)) {
                continue;
            }
            double scale = state.field.scaleAt(state.center.x, state.center.y, state.center.z, x, y, z);
            if (scale < strongestScale) {
                strongestScale = scale;
                best = state;
            }
        }
        return best;
    }

    private static final boolean DIAG = Boolean.getBoolean("arsenalgraft.aetherPhaseDiag");

    private static String sig(BodySignalNetwork network, BodySignal signal) {
        return String.format("%.2f", network.read(signal)
                .map(com.arsenalgraft.body.BodySignalValue::strength).orElse(0.0));
    }

    private static final ConcurrentMap<UUID, Long> LAST_STARVED_HINT = new ConcurrentHashMap<>();
    private static final long STARVED_HINT_INTERVAL = 200L;

    private static void hintStarvedChain(ServerPlayer player, double satisfaction) {
        if (satisfaction > 0.001) {
            LAST_STARVED_HINT.remove(player.getUUID());
            return;
        }
        long now = player.level().getGameTime();
        Long last = LAST_STARVED_HINT.get(player.getUUID());
        if (last != null && now - last < STARVED_HINT_INTERVAL) {
            return;
        }
        LAST_STARVED_HINT.put(player.getUUID(), now);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                "message.arsenalgraft.time_field_starved"), true);
    }

    private static double drawCapacitorCharge(ServerPlayer player) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        if (network == null) {
            return engineLevel(player) > 0 ? BASELINE_ENGINE_SATISFACTION : 0.0;
        }
        if (DIAG && player.tickCount % 40 == 0) {
            com.arsenalgraft.ArsenalGraft.LOGGER.info(
                    "[aetherChain] engineLv={} power={} steam={} hydraulic={} capacitor={} heat={}",
                    engineLevel(player), sig(network, BodySignal.AETHER_POWER),
                    sig(network, BodySignal.STEAM_CHARGE), sig(network, BodySignal.HYDRAULIC_PRESSURE),
                    sig(network, BodySignal.CAPACITOR_CHARGE), sig(network, BodySignal.HEAT));
        }
        double available = network.read(BodySignal.CAPACITOR_CHARGE)
                .map(com.arsenalgraft.body.BodySignalValue::strength).orElse(0.0);
        double drawn = Math.max(0.0, Math.min(available, FULL_POWER_DEMAND));
        if (drawn > 0.0) {
            network.setDecayingState(BodySignal.CAPACITOR_CHARGE, available - drawn,
                    "aether_phase_time_field", null);
        }
        double capacitorFraction = Math.max(0.0, Math.min(1.0, drawn / FULL_POWER_DEMAND));
        double aetherPower = network.read(BodySignal.AETHER_POWER)
                .map(com.arsenalgraft.body.BodySignalValue::strength).orElse(0.0);
        boolean hasBaselineEngine = aetherPower > 0.0 || engineLevel(player) > 0;
        if (!hasBaselineEngine) {
            return capacitorFraction;
        }
        return Math.min(1.0, BASELINE_ENGINE_SATISFACTION + (1.0 - BASELINE_ENGINE_SATISFACTION) * capacitorFraction);
    }

    public static int engineLevel(Player player) {
        if (player == null) {
            return 0;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        int best = 0;
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive() && AETHER_ENGINE_TEMPLATE.equals(mod.getTemplateId())) {
                best = Math.max(best, Math.max(1, mod.getLevel()));
            }
        }
        return best;
    }

    private static final class FieldState {
        Vec3 center = Vec3.ZERO;
        ResourceKey<Level> dimension;
        int minX, maxX, minZ, maxZ;
        final UUID ownerUuid;

        FieldState(UUID ownerUuid) {
            this.ownerUuid = ownerUuid;
        }

        void indexAt(ResourceKey<Level> key) {
            int x0 = SectionPos.blockToSectionCoord(center.x - DEFAULT_RADIUS);
            int x1 = SectionPos.blockToSectionCoord(center.x + DEFAULT_RADIUS);
            int z0 = SectionPos.blockToSectionCoord(center.z - DEFAULT_RADIUS);
            int z1 = SectionPos.blockToSectionCoord(center.z + DEFAULT_RADIUS);
            if (dimension == key && minX == x0 && maxX == x1 && minZ == z0 && maxZ == z1) return;
            unindex();
            dimension = key;
            minX = x0;
            maxX = x1;
            minZ = z0;
            maxZ = z1;
            var cells = CELLS.computeIfAbsent(key, unused -> new Long2ObjectOpenHashMap<>());
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cells.computeIfAbsent(ChunkPos.asLong(x, z), unused -> new ArrayList<>()).add(this);
                }
            }
        }

        void unindex() {
            if (dimension == null) return;
            var cells = CELLS.get(dimension);
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    long cell = ChunkPos.asLong(x, z);
                    var fields = cells.get(cell);
                    fields.remove(this);
                    if (fields.isEmpty()) cells.remove(cell);
                }
            }
            if (cells.isEmpty()) CELLS.remove(dimension);
            dimension = null;
        }

        AetherPhaseTimeField field = new AetherPhaseTimeField(DEFAULT_RADIUS, DEFAULT_STRENGTH);

        void applyPower(double satisfaction) {
            double s = Math.max(0.0, Math.min(1.0, satisfaction));
            double strength = 1.0 - (1.0 - DEFAULT_STRENGTH) * s;
            double radius = DEFAULT_RADIUS * (MIN_RADIUS_FRACTION + (1.0 - MIN_RADIUS_FRACTION) * s);
            if (field.radius() != radius || field.strength() != strength) {
                field = new AetherPhaseTimeField(radius, strength);
            }
        }
    }
}
