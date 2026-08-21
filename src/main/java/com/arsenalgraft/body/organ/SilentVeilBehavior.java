package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 静默者:站桩蓄能器——「静默即力量」的蓄能半边。
 *
 * <p>规则语言表达不了"静止"这个判定:move 总线的采样器(MoveEventBehavior)只在大幅移动
 * (幅度 ≥0.2,直线步行都够不着)时才派发事件,而且 tick 规则里的 {@code has_event} 恒为
 * false(规则桥用 null 事件构造上下文)。所以"没有移动"只能由本类自己采样、自己判定。</p>
 *
 * <p>本类在 SENSE 相位采样玩家**三维**位移(忽略转身——站着转头不算移动,潜行 ~1.3 m/s
 * 也不算),然后:</p>
 * <ul>
 *   <li>位移 &lt; {@value #MOVE_THRESHOLD}(≈2 m/s)→ 静默:每 tick 向 {@code stored_impact}
 *       蓄能 {@value #STILL_GAIN}(source {@code silent_veil}),封顶 {@value #MAX_STORED};</li>
 *   <li>位移 ≥ {@value #MOVE_THRESHOLD}(步行)→ 破静:每 tick 抽干 {@value #DRAIN_BASE};</li>
 *   <li>位移 ≥ {@value #SHATTER_THRESHOLD}(冲刺/跳跃/坠落)→ 破面纱:每 tick 抽
 *       {@value #SHATTER_FLAT} 或当前蓄能的 {@value #SHATTER_FRACTION} 比例,取更大。</li>
 * </ul>
 *
 * <p>蓄能由 {@code silent_veil.json} 模板的数据规则换算成护甲;同时 {@code stored_impact}
 * 是既有的机械臂连击燃料,所以静止攒下的蓄能要么当盾、要么在出手的瞬间当刃——与惯性飞轮
 * (移动蓄能)共用同一储库,但两边互相抵消(飞轮移动加能、静默者移动抽能),构成互斥的
 * 移动流 / 站桩流构筑身份。</p>
 *
 * <p><b>注册位置</b>(本类**未注册**,由主代理接线):在 {@code BodyOrgans.bootstrap()}
 * 里 {@code BodyOrganRegistry.register(new SilentVeilBehavior())},SENSE 相位、
 * priority 30——排在 MoveEventBehavior(20,即 move 总线派发)之后、规则桥(100)之前,
 * 保证蓄能先落黑板、护甲规则再读。</p>
 */
public final class SilentVeilBehavior implements OrganBehavior {

    /** 每 tick 蓄能量(源 {@code silent_veil});扣掉 stored_impact 每 tick 0.25 的衰减后净 +0.30/tick。 */
    public static final double STILL_GAIN = 0.55D;
    /** 静默者自己蓄能的封顶;护甲规则另有 8 点的总量封顶兜底。 */
    public static final double MAX_STORED = 14.0D;
    /** 每 tick 三维位移(格)低于此值算"静止"(≈2 m/s;潜行 1.3 m/s 仍静默,步行 4.3 m/s 破静)。 */
    public static final double MOVE_THRESHOLD = 0.10D;
    /** 每 tick 位移达到此值算"破面纱"(冲刺 5.6 m/s / 跳跃 / 坠落),重抽蓄能。 */
    public static final double SHATTER_THRESHOLD = 0.24D;
    /** 破静后每 tick 抽干量(步行从满蓄能到清零约 0.7 秒)。 */
    public static final double DRAIN_BASE = 1.0D;
    /** 破面纱后的固定抽干量。 */
    public static final double SHATTER_FLAT = 4.0D;
    /** 破面纱时再按当前蓄能的比例抽干(与固定量取更大)。 */
    public static final double SHATTER_FRACTION = 0.4D;
    /** 写黑板时用的源标记,与惯性飞轮的 {@code inertial_flywheel} 区分。 */
    public static final String SOURCE = "silent_veil";

    private static final ConcurrentMap<UUID, MotionSnapshot> SNAPSHOTS = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        // 在 MoveEventBehavior(20)之后,保证读过本 tick 的位移;在规则桥(100)之前,
        // 保证蓄能先落黑板、模板的护甲规则再读。
        return 30;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门控:同一个已装器官同时监听 incoming_attack / incoming_projectile 并输出 stored_impact。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.INCOMING_ATTACK)
                    && profile.listens().contains(BodySignal.INCOMING_PROJECTILE)
                    && profile.outputs().contains(BodySignal.STORED_IMPACT)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        if (player == null) {
            return;
        }
        double disp = displacementSince(player);
        double current = context.network().read(BodySignal.STORED_IMPACT)
                .map(BodySignalValue::strength).orElse(0.0D);
        double next = nextStored(current, disp);
        write(context.network(), next);
    }

    /** 玩家登出/重生时清掉位移历史,避免快照泄漏(经 PlayerCleanupRegistry 派发)。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("SilentVeilBehavior", SilentVeilBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(@Nonnull UUID playerId) {
        SNAPSHOTS.remove(playerId);
    }

    // ==================== 纯函数(可单测,不依赖 Minecraft 实体) ====================

    /** 三维位移:两点间欧氏距离。 */
    public static double displacement(double dx, double dy, double dz) {
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 该位移是否算"静默"(低于破静阈值)。 */
    public static boolean isStill(double displacement) {
        return displacement < MOVE_THRESHOLD;
    }

    /** 该位移是否算"破面纱"(冲刺/跳跃/坠落级)。 */
    public static boolean isShattering(double displacement) {
        return displacement >= SHATTER_THRESHOLD;
    }

    /**
     * 一步蓄能结算:静止 → 蓄能封顶累加;破静 → 抽干;破面纱 → 重抽。
     * 纯函数,读入当前蓄能与本 tick 位移,返回下一 tick 的蓄能值。
     */
    public static double nextStored(double current, double displacement) {
        if (displacement < MOVE_THRESHOLD) {
            return Math.min(MAX_STORED, Math.max(0.0D, current) + STILL_GAIN);
        }
        double drain = displacement < SHATTER_THRESHOLD
                ? DRAIN_BASE
                : Math.max(SHATTER_FLAT, Math.max(0.0D, current) * SHATTER_FRACTION);
        return Math.max(0.0D, current - drain);
    }

    // ==================== 黑板写入 ====================

    /** 蓄能增长用累加写(与飞轮/招架入库共存);抽干保留原持有者的 source/subject(与 BuiltinEffects.consume 同口径)。 */
    static void write(@Nonnull BodySignalNetwork network, double next) {
        BodySignalValue existing = network.read(BodySignal.STORED_IMPACT).orElse(null);
        if (next <= 0.0D) {
            if (existing != null) {
                network.clear(BodySignal.STORED_IMPACT);
            }
            return;
        }
        if (existing == null) {
            network.setDecayingState(BodySignal.STORED_IMPACT, next, SOURCE, null);
            return;
        }
        if (next >= existing.strength()) {
            network.addDecayingState(BodySignal.STORED_IMPACT, next - existing.strength(), SOURCE, null);
            return;
        }
        network.setDecayingState(BodySignal.STORED_IMPACT, next, existing.source(), existing.subject());
    }

    // ==================== 位移采样 ====================

    /** 采样一次三维位移:本 tick 与上一 tick 的坐标差;首 tick 或换维度读作 0(视为静止)。 */
    private static double displacementSince(@Nonnull ServerPlayer player) {
        MotionSnapshot current = MotionSnapshot.capture(player);
        MotionSnapshot previous = SNAPSHOTS.put(player.getUUID(), current);
        if (previous == null || !previous.dimension.equals(current.dimension)) {
            return 0.0D;
        }
        double dx = current.x - previous.x;
        double dy = current.y - previous.y;
        double dz = current.z - previous.z;
        return displacement(dx, dy, dz);
    }

    private record MotionSnapshot(ResourceLocation dimension, double x, double y, double z) {
        static MotionSnapshot capture(@Nonnull ServerPlayer player) {
            return new MotionSnapshot(player.level().dimension().location(),
                    player.getX(), player.getY(), player.getZ());
        }
    }
}
