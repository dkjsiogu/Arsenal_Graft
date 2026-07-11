package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;

/** GOVERN：调节器官按契约逐压力泄压并发出对应的调节脉冲。 */
public final class GovernorBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.GOVERN;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return !context.profiles().isEmpty();
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        int regulated = PlayerBodySignalRuntime.applyRuntimeGovernors(context.network(), context.profiles());
        if (regulated > 0 && context.player() != null) {
            PlayerBodySignalRuntime.logSnapshot(context.player(), "governor_runtime");
        }
    }
}
