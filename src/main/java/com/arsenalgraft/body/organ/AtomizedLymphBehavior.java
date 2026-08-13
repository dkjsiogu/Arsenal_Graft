package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** SENSE：雾化淋巴把负面效果暂存成淋巴缓冲,再按 tick 抽缓冲结算成伤害,缓冲自然衰减兜底。 */
public final class AtomizedLymphBehavior implements OrganBehavior {

    private static final String SOURCE = "atomized_lymph";
    private static final double SETTLE_PER_TICK = 0.5D;

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 23;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.LYMPH_BUFFER);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        double buffer = network.read(BodySignal.LYMPH_BUFFER)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
        buffer += storeNegativeEffects(context.player());
        if (buffer > 0.0D) {
            double settled = settleStep(buffer);
            context.player().hurt(context.player().damageSources().magic(), (float) settled);
            buffer -= settled;
        }
        if (buffer <= 0.0D) {
            network.clear(BodySignal.LYMPH_BUFFER);
            return;
        }
        network.setDecayingState(BodySignal.LYMPH_BUFFER, buffer, SOURCE, null);
    }

    static double storeNegativeEffects(ServerPlayer player) {
        double stored = 0.0D;
        List<MobEffectInstance> effects = new ArrayList<>(player.getActiveEffects());
        for (MobEffectInstance effect : effects) {
            double amount = storedStrength(effect);
            if (amount <= 0.0D) {
                continue;
            }
            stored += amount;
            player.removeEffect(effect.getEffect());
        }
        return stored;
    }

    static double storedStrength(MobEffectInstance effect) {
        return effect.getEffect().value().isBeneficial() ? 0.0D : effect.getAmplifier() + 1.0D;
    }

    static double settleStep(double buffer) {
        return Math.min(SETTLE_PER_TICK, Math.max(0.0D, buffer));
    }
}
