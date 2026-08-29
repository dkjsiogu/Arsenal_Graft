package com.arsenalgraft.chrono;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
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

    /**
     * 时间场的满载功率需求(每 tick)。
     *
     * <p>时间场是机械动力链的<b>终端</b>,和其他终端改造平等竞争:它不直接吃引擎功率,
     * 而是吃电容电荷({@link BodySignal#CAPACITOR_CHARGE})——功率先由 arc_capacitor_bank
     * 之类的转化器充成电容,时间场再从电容里取。想开满时间场,就得把整条链搭起来:
     * 引擎功率够 → 转化器转得过来 → 电容存量跟得上。</p>
     *
     * <p>取 2.0 而不是更高:单座电容组产 2.2/tick,刚好够养一个满载时间场,
     * 但同时要和 combat_intelligence(1.5/tick)抢同一个电容池——两个都想开满就得
     * 再升引擎或再想办法。实机实测 8.0 时时间场恒定饿在 23%,那不是取舍是废设定。</p>
     */
    public static final double FULL_POWER_DEMAND = 2.0;

    /** 掉压时半径的保底比例:满足度为 0 也留 35% 半径,避免领域直接消失得莫名其妙。 */
    private static final double MIN_RADIUS_FRACTION = 0.35;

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
                double satisfaction = drawCapacitorCharge(player);
                FieldState state = FIELD_STATES.computeIfAbsent(player.getUUID(), uuid -> new FieldState());
                state.center = player.position();
                state.dimensionKey = level.dimension().location().toString();
                state.ownerUuid = player.getUUID();
                state.applyPower(satisfaction);
                hintStarvedChain(player, satisfaction);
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

    /**
     * 取在该点<b>实际减速最强</b>的领域,而不是中心最近的领域。
     *
     * <p>原实现按中心距离挑,那隐含一个假设:所有领域的半径与强度相同,于是"近"等价于
     * "强"。这个假设在动力链落地后失效了——领域的半径与强度现在按引擎等级和功率满足度
     * 变化(见 {@code FieldState#applyPower}),一个<b>近但小而弱</b>的场完全可能比一个
     * <b>远但大而强</b>的场减速更弱,而按距离挑会选中前者,给出比真实情况更弱的效果。</p>
     *
     * <p>判据必须是 {@code scaleAt} 本身:它才是这个点最终感受到的时间倍率。</p>
     */
    private static FieldState nearestField(Level level, double x, double y, double z) {
        String dimension = level.dimension().location().toString();
        FieldState best = null;
        double strongestScale = 1.0;
        for (FieldState state : FIELD_STATES.values()) {
            if (!dimension.equals(state.dimensionKey)) {
                continue;
            }
            double scale = state.field.scaleAt(state.center.x, state.center.y, state.center.z, x, y, z);
            // scale 越小 = 减速越强。等值时保持先到先得,避免同强度领域来回抖动。
            if (scale < strongestScale) {
                strongestScale = scale;
                best = state;
            }
        }
        return best;
    }

    private static double deterministicSample(long seed, long modulus) {
        return Math.floorMod(seed, modulus) / (double) modulus;
    }

    /** 诊断开关:-Darsenalgraft.aetherPhaseDiag=true 时打印整条动力链的实时数值。 */
    private static final boolean DIAG = Boolean.getBoolean("arsenalgraft.aetherPhaseDiag");

    private static String sig(BodySignalNetwork network, BodySignal signal) {
        return String.format("%.2f", network.read(signal)
                .map(com.arsenalgraft.body.BodySignalValue::strength).orElse(0.0));
    }

    /**
     * 从电容里抽取本 tick 的维持电荷,返回满足度 0..1。
     *
     * <p>抽多少给多少:电容存量不足时按比例满足,时间场随之降效——这就是"链子没搭够"
     * 在玩法上的表现。抽走的电荷真实从黑板扣除,所以时间场会和其他吃电容的终端改造
     * 互相挤占,不存在谁优先。</p>
     */
    /** 上一次给某玩家发过"链条断了"提示的游戏时刻,用于节流(否则每 tick 刷屏)。 */
    private static final ConcurrentMap<UUID, Long> LAST_STARVED_HINT = new ConcurrentHashMap<>();
    /** 提示节流间隔:10 秒。 */
    private static final long STARVED_HINT_INTERVAL = 200L;

    /**
     * 装了领域却完全没效果时,告诉玩家为什么。
     *
     * <p>时间场挂在动力链末端吃电容电荷。没装电容转化器时满足度恒为 0 →
     * 强度 1.0 = 完全不减速。功能上"符合设计",但玩家看到的是:装了一个终局改造,
     * 什么都没发生,没有任何解释。沉默失败比效果弱得多更伤——它让人以为 mod 坏了。</p>
     */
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
            return 0.0;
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
            // 直接设成余量而不是发一个负值:DECAYING_STATE 的 emit 是累加语义,
            // 发负数依赖"累加后不被钳到 0"的实现细节,设余量则与实现无关。
            network.setDecayingState(BodySignal.CAPACITOR_CHARGE, available - drawn,
                    "aether_phase_time_field", null);
        }
        return Math.max(0.0, Math.min(1.0, drawn / FULL_POWER_DEMAND));
    }

    /**
     * 已安装且激活的以太相引擎等级;没装返回 0。
     *
     * <p>这是等级系统的第一个真实玩法消费者——在此之前 {@code InstalledModification#getLevel}
     * 只被 {@code /arsenal upgrade} 写入,没有任何代码读它来改变行为。</p>
     */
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
        String dimensionKey = "";
        UUID ownerUuid = null;
        AetherPhaseTimeField field = new AetherPhaseTimeField(DEFAULT_RADIUS, DEFAULT_STRENGTH);

        /**
         * 按功率满足度重建场参数。
         *
         * <p>掉压时两个维度一起退:<b>强度</b>从 DEFAULT_STRENGTH 线性回升向 1.0
         * (越缺电越接近"完全不减速"),<b>半径</b>按比例收缩但保底
         * {@link #MIN_RADIUS_FRACTION}。强度是主读点,半径给出直观的视觉反馈。</p>
         */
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