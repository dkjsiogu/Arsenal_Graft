package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * 回声咽喉的事件半:施法成功(CAST 事件落地)时把法术签名吞下,交给
 * {@link EchoThroatBehavior} 的 tick 半延迟重放。
 *
 * <p>挂在 CAST / REACTOR,priority 115,排在回响腔(110)之后——它读的是回响腔回声后的
 * 签名,所以"回响腔喂大咽喉的记忆",两个回声器官叠加而非互斥。条件:事件幅度 &gt; 0
 * (施法真的成功)+ 契约唯一匹配 + 奥压低于呛喉阈值(被奥压淹没时喉咙记不住咒文)。</p>
 *
 * <p>与 tick 半分开成两个类是因为 {@code BodyEventOrgan.priority()} 与
 * {@code OrganBehavior.priority()} 签名冲突,一个类无法同时实现两个接口。</p>
 */
public final class EchoThroatCastReactor implements BodyEventOrgan {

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
        // 110 = EchoChamberCastReactor,115 保证吞入读到的是回响腔回声后的签名。
        return 115;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        if (event.magnitude() <= 0.0 || context.player() == null) {
            return false;
        }
        return EchoThroatBehavior.matchesContract(context.profiles())
                && EchoThroatBehavior.canGrip(context.network().read(BodySignal.ARCANE_PRESSURE)
                .map(BodySignalValue::strength).orElse(0.0D));
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        if (context.player() == null) {
            return;
        }
        BodySignalNetwork network = context.network();
        Optional<BodySignalValue> signature = network.read(BodySignal.SPELL_SIGNATURE);
        if (signature.isEmpty() || signature.get().strength() <= 0.0D) {
            return;
        }
        double payload = EchoThroatBehavior.swallowPayload(signature.get().strength());
        if (payload <= 0.0D) {
            return;
        }
        // 喉咙只记得最近一句咒文:新吞入替换旧待回响。
        EchoThroatBehavior.PENDING.put(context.player().getUUID(),
                new EchoThroatBehavior.Pending(payload,
                        context.gameTime() + EchoThroatBehavior.DELAY_TICKS, signature.get().subject()));
        EchoThroatBehavior.consumePressure(network, EchoThroatBehavior.GRIP_COST);
    }
}
