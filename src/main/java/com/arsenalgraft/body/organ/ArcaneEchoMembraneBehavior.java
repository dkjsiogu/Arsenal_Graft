package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** SENSE：奥术回响膜把高奥术压力烧成施法印记增幅并降回阈值下，体现压力自动兑现。 */
public final class ArcaneEchoMembraneBehavior implements OrganBehavior {

    private static final String SOURCE = "arcane_echo_membrane";
    private static final double PRESSURE_THRESHOLD = 2.0D;
    private static final double BOOST_PER_TICK = 0.5D;
    private static final double AMPLIFY_CAP = 2.0D;
    private static final double PRESSURE_SPEND_PER_TICK = 1.0D;

    private static final Map<UUID, Double> AMPLIFICATION = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 22;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：已装回响膜本身(完整契约签名唯一),共享信号门槛会让 overlimit_echo 等误激活。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return profiles.stream().anyMatch(profile ->
                profile.route() == BodyRoute.MAGIC
                        && profile.role() == BodyOrganRole.CONVERTER
                        && profile.stage() == BodyStage.MID
                        && profile.listens().size() == 2
                        && profile.listens().contains(BodySignal.ARCANE_PRESSURE)
                        && profile.listens().contains(BodySignal.SPELL_SIGNATURE)
                        && profile.outputs().isEmpty());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        UUID playerId = context.player().getUUID();
        Optional<BodySignalValue> pressureValue = network.read(BodySignal.ARCANE_PRESSURE);
        Optional<BodySignalValue> signatureValue = network.read(BodySignal.SPELL_SIGNATURE);
        if (pressureValue.isEmpty() || signatureValue.isEmpty()
                || !shouldAmplify(pressureValue.get().strength())
                || signatureValue.get().strength() <= 0.0D) {
            AMPLIFICATION.remove(playerId);
            return;
        }
        double added = amplifyStep(AMPLIFICATION.getOrDefault(playerId, 0.0D));
        if (added <= 0.0D) {
            return;
        }
        AMPLIFICATION.put(playerId, AMPLIFICATION.getOrDefault(playerId, 0.0D) + added);
        network.setState(BodySignal.SPELL_SIGNATURE, signatureValue.get().strength() + added,
                SOURCE, signatureValue.get().subject());
        double reduced = spendPressure(pressureValue.get().strength());
        if (reduced <= 0.0D) {
            network.clear(BodySignal.ARCANE_PRESSURE);
        } else {
            network.setDecayingState(BodySignal.ARCANE_PRESSURE, reduced,
                    pressureValue.get().source(), pressureValue.get().subject());
        }
    }

    /** 纯函数：奥术压力过阈值才兑现。 */
    static boolean shouldAmplify(double arcanePressure) {
        return arcanePressure >= PRESSURE_THRESHOLD;
    }

    /** 纯函数：本 tick 印记增幅量，封顶 +2。 */
    static double amplifyStep(double amplificationSoFar) {
        return Math.max(0.0D, Math.min(BOOST_PER_TICK, AMPLIFY_CAP - amplificationSoFar));
    }

    /** 纯函数：兑现后把压力消耗回阈值下。 */
    static double spendPressure(double arcanePressure) {
        return Math.max(0.0D, arcanePressure - PRESSURE_SPEND_PER_TICK);
    }

    /** 玩家登出/重生时清掉其回响增幅记录。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("ArcaneEchoMembraneBehavior", ArcaneEchoMembraneBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        AMPLIFICATION.remove(playerId);
    }
}
