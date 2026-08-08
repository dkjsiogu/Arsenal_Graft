package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;

/**
 * SENSE：玩家侧战斗姿态生产者。
 *
 * <p>从玩家真实的战斗状态推导 {@code combat_stance}：已锁目标 → 守势姿态；侦测到来袭
 * 弹射物/近战 → 高姿态；否则回落到休眠姿态。契约门槛是任一激活 profile 声明输出该信号
 * （neural_interface / variable_neural_stack）。此前玩家侧无任何写入源，铜灯记忆肺的姿态
 * 锁存因此在玩家身上永远只读到 0——sleep/cruise 之外的状态对玩家是死区。</p>
 */
public final class CombatStanceSenseBehavior implements OrganBehavior {

    private static final String SOURCE = "player_combat_state";
    private static final double IDLE_STANCE = 0.1D;
    private static final double THREATENED_STANCE = 0.9D;
    private static final double GUARD_STANCE = 0.7D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 30;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛:任一激活 profile 声明输出 combat_stance。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.COMBAT_STANCE);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        context.network().setState(BodySignal.COMBAT_STANCE, resolveStance(context.network()), SOURCE, null);
    }

    /** 由网络推导姿态并写入;供测试与 tick 复用。 */
    static void record(@Nonnull BodySignalNetwork network) {
        network.setState(BodySignal.COMBAT_STANCE, resolveStance(network), SOURCE, null);
    }

    static double resolveStance(@Nonnull BodySignalNetwork network) {
        if (hasIncomingThreat(network)) {
            return THREATENED_STANCE;
        }
        Optional<BodySignalValue> targetLock = network.read(BodySignal.TARGET_LOCK);
        if (targetLock.isPresent()) {
            double threat = network.read(BodySignal.THREAT_SCORE)
                    .map(BodySignalValue::strength)
                    .orElse(0.0D);
            // 已锁目标:按威胁度从守势抬到逼近高姿态,给铜灯留出 guard 区(≥0.7)。
            return Math.max(GUARD_STANCE, Math.min(1.0D, GUARD_STANCE + threat * 0.3D));
        }
        return IDLE_STANCE;
    }

    private static boolean hasIncomingThreat(@Nonnull BodySignalNetwork network) {
        return !network.pulses(BodySignal.INCOMING_PROJECTILE).isEmpty()
                || !network.pulses(BodySignal.INCOMING_ATTACK).isEmpty();
    }
}
