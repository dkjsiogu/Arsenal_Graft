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
 * {@code recordSpellSignatureEchoes}. Runs after the cast_pressure 共享规则 (higher priority)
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
        // 必须晚于写 spell_signature 的基础施法响应。那一步已迁成 cast_pressure.json 的共享规则,
        // 由规则桥在 priority 100 执行,所以这里得排到它之后——否则回响读到的是上一次的旧印记。
        return 110;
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
