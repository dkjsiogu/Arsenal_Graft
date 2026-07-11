package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;

/** SENSE：把安装负荷的溢出压力刷进黑板（对所有玩家每 tick 一次，宿主容量取所选协议）。 */
public final class InstalledLoadSenseBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return true;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        PlayerBodySignalRuntime.refreshInstalledLoad(context.network(), context.profiles(), context.host());
    }
}
