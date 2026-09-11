package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.energy.AetherPhaseEngineOutput;

import javax.annotation.Nonnull;

/**
 * SENSE:以太相引擎把「当前输出功率」写进黑板,作为整条机械动力链的源头。
 *
 * <p>这是机械路线与魔法路线的分野。魔法侧只有一种可流通资源(魔能),法术直接扣它;
 * 机械侧的源头是<b>功率</b>,它本身不能直接驱动任何东西——必须先由 converter 类改造
 * 转成蒸汽 / 液压 / 电容等中间形态,中间形态才去驱动终端改造。</p>
 *
 * <p>{@link BodySignal#AETHER_POWER} 是 STATE 而非 DECAYING_STATE:它是<b>流量</b>不是储量。
 * 每 tick 覆盖写成当前输出,本 tick 没被转化器取走的部分下一 tick 直接被覆盖掉,存不下来。
 * 这就是「无限能量 ≠ 无限功率」——池子永不枯竭,但你每 tick 只能提这么多,
 * 提不走的不会攒着。</p>
 *
 * <p>输出功率随引擎等级增长(见 {@link AetherPhaseEngineOutput#outputFor}),这也是
 * {@code InstalledModification#getLevel} 的第一个真实玩法消费方:在此之前等级只被
 * {@code /arsenal upgrade} 写入,没有任何代码读它来改变行为。</p>
 */
public final class AetherPhaseEngineBehavior implements OrganBehavior {

    private static final String SOURCE = "aether_phase_engine";

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        // SENSE 是流水线的第一相位:功率必须先上黑板,HUB 相位的转化器才有东西可取。
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        // 比其他 SENSE 器官更早:它是整条链的源头,晚于任何消费者写入都会差一个 tick。
        return -100;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && engineLevel(context) > 0;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        int level = engineLevel(context);
        if (level <= 0) {
            return;
        }
        context.network().setState(BodySignal.AETHER_POWER,
                AetherPhaseEngineOutput.outputFor(level) * com.arsenalgraft.rift.conquest.WorldPartBenefits.engine(context.player()), SOURCE, null);
    }

    private static int engineLevel(@Nonnull BodyContext context) {
        return com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime.engineLevel(context.player());
    }
}
