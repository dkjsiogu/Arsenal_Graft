package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 髓血堡垒的 DEFEND 反应器(防御维终局质变):把最大生命与血储备转成格挡吸收。
 *
 * <p><b>血盾转化</b>(“血越多,每击挡得越多”——血件从加法变成乘法来源):每次受击把至多
 * {@value #BASTION_RATIO} 的最大生命转成临时格挡,写入事件 bonus,由
 * {@code BodyDefenseSignalHandler} 从真实伤害里扣回——走 DEFEND 总线,不写属性词条。</p>
 *
 * <p><b>血储备燃烧</b>:blood_pump_heart 的产出(blood_reserve)按 1:1 换吸收
 * (每击至多 {@value #BLOOD_BURN_RATIO} 最大生命)。储备既是血泵的回血来源也是这里的
 * 格挡资源——同一股信号被两个器官读成两种用途,组合从信号接驳中涌现。</p>
 *
 * <p><b>放大器乘区不在这里落地</b>:曾经是——本反应器手动把 {@code scaledBonus()} 的增益补回
 * bonus,而伤害 handler 读的是原始 bonus。后果是 DEFEND 放大器被**意外门控在"装了血盾堡垒"上**:
 * 单独装防御放大器完全不减伤。现在 {@code BodyDefenseSignalHandler} 直接读 {@code scaledBonus()},
 * 乘区对所有 DEFEND 构筑统一生效,本器官只管自己那份吸收。</p>
 *
 * <p><b>契约门控</b>:listens {@code blood_reserve} + outputs {@code impact_absorbed}
 * (与血泵“输出 blood_reserve”和盾臂“输出 parry_request+impact_absorbed”的契约不重叠),
 * 无此契约时本器官零效果。吸收只进事件 bonus,不产脉冲、不铸造任何资源——纯防御转换。</p>
 */
public final class BloodBastionReactor implements BodyEventOrgan {

    /** 每受击至多把多少比例的最大生命转成格挡。 */
    private static final double BASTION_RATIO = 0.08D;
    /** 血储备每受击至多再烧多少比例的最大生命(1:1 换吸收)。 */
    private static final double BLOOD_BURN_RATIO = 0.04D;

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.DEFEND;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.magnitude() > 0.0
                && context.player() != null
                && PlayerBodySignalRuntime.hasActiveSignalContract(context.profiles(),
                BodySignal.BLOOD_RESERVE, BodySignal.IMPACT_ABSORBED);
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        double maxHealth = context.player().getMaxHealth();

        // 1. 血盾转化:最大生命 → 格挡(独立承重层,不需要盾臂)。
        double bastion = Math.min(event.magnitude(), maxHealth * BASTION_RATIO);

        // 2. 血储备燃烧:读到的血按 1:1 换吸收,不超剩余受击量。
        double bloodBurn = burnBloodReserve(context.network(), maxHealth,
                Math.max(0.0, event.magnitude() - bastion));
        event.addBonus(bastion + bloodBurn);
        // 放大器乘区不在这里折算:伤害 handler 现在读 scaledBonus(),乘区对**所有** DEFEND
        // 构筑统一生效。此前这里手动折算,等于把防御放大器门控在"装了血盾堡垒"上。
    }

    /** 烧血储备换吸收;返回实际消耗量(储备清零时连同主体一并清掉)。 */
    private static double burnBloodReserve(BodySignalNetwork network, double maxHealth,
                                           double remainingIncoming) {
        if (remainingIncoming <= 0.0) {
            return 0.0;
        }
        Optional<BodySignalValue> reserve = network.read(BodySignal.BLOOD_RESERVE);
        if (reserve.isEmpty() || reserve.get().strength() <= 0.0) {
            return 0.0;
        }
        double burn = Math.min(Math.min(reserve.get().strength(), maxHealth * BLOOD_BURN_RATIO),
                remainingIncoming);
        if (burn <= 0.0) {
            return 0.0;
        }
        double left = reserve.get().strength() - burn;
        if (left <= 0.0) {
            network.clear(BodySignal.BLOOD_RESERVE);
        } else {
            network.setDecayingState(BodySignal.BLOOD_RESERVE, left,
                    reserve.get().source(), reserve.get().subject());
        }
        return burn;
    }
}
