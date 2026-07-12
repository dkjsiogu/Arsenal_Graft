package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/**
 * Echo Chamber's consequence of a resolved CAST: copies the just-written spell signature into a
 * {@code spell_echo} signature and adds matching arcane pressure. Reproduces
 * {@code recordSpellSignatureEchoes}. Runs after {@link ArcanePressureCastReactor} (higher priority)
 * so the base signature exists first. Contract-gated on the echo contract.
 */
public final class EchoChamberCastReactor implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.CAST;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public int priority() {
        return 10; // after the base cast reactor that sets spell_signature
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        // magnitude is the resolved cast count: a failed cast (0) must not echo the stale
        // SPELL_SIGNATURE state left by an earlier cast — it never decays.
        return event.magnitude() > 0.0
                && PlayerBodySignalRuntime.hasActiveSignalContract(context.profiles(),
                BodySignal.SPELL_SIGNATURE, BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        PlayerBodySignalRuntime.recordSpellSignatureEchoes(context.network(), context.profiles());
    }
}
