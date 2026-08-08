package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;

/** CONSEQUENCE：压力超限对玩家施加属性惩罚,硬档锁技能。惩罚是副作用,不写回信号网络。 */
public final class PressurePenaltyBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.CONSEQUENCE;
    }

    @Override
    public int priority() {
        return 0;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        // 每 tick 运行以清除已消失压力留下的旧修饰符;宿主侧 player=null 自动跳过。
        return context.player() != null;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        PlayerBodySignalRuntime.applyPressurePenalties(context.player(), context.network());
        PlayerBodySignalRuntime.tickPressureOverload(context.player(), context.network());
    }
}
