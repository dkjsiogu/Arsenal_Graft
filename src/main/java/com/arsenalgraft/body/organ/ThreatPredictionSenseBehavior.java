package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.combat.BodyThreatPredictionHandler;

import javax.annotation.Nonnull;

/** SENSE：有来袭传感器契约时扫描弹射物/近战并预判招架。 */
public final class ThreatPredictionSenseBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null
                && (PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.INCOMING_PROJECTILE)
                || PlayerBodySignalRuntime.hasActiveSignalOutput(context.profiles(), BodySignal.INCOMING_ATTACK));
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodyThreatPredictionHandler.scanPlayer(context.player(), context.profiles(), context.network());
    }
}
