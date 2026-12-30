package com.arsenalgraft.rule;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.network.BodySignalEventPacket;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * 规则求值:把一批规则按挂载点过滤,逐条判定条件,命中就依次施加效果。
 *
 * <p>失败隔离与 {@code BodyEventDispatcher.runGuarded} 同一个原则:规则跑在原版事件处理器
 * (伤害/破坏/右键)内部,一条坏规则不能带崩其它规则或原版动作。出错记日志并跳过该条,
 * 日志带 {@link BodyRule#describe()} 的定位串。</p>
 */
public final class RuleEngine {

    private RuleEngine() {
    }

    /**
     * 跑一批规则。
     *
     * @param context 运行时上下文(可带在飞事件)。
     * @param rules   候选规则(通常是玩家全部已装改造的规则)。
     * @param trigger 本次的挂载点;只有挂载点相同的规则会被考虑。
     * @return 实际命中并施加了效果的规则条数。
     */
    public static int run(@Nonnull BodyRuleContext context,
                          @Nonnull List<BodyRule> rules,
                          @Nonnull RuleTrigger trigger) {
        int fired = 0;
        boolean counterBroadcasted = false;
        for (BodyRule rule : rules) {
            if (!rule.trigger().equals(trigger)) {
                continue;
            }
            if (runOne(context, rule)) {
                fired++;
                if (!counterBroadcasted && context.damage() != null && isCounterGraftRule(rule)) {
                    counterBroadcasted = broadcastCounterTrigger(context.player());
                }
            }
        }
        return fired;
    }

    public static boolean isCounterGraftRule(@Nonnull BodyRule rule) {
        ModificationTemplate template = ModificationRegistry.getTemplate(rule.source());
        return template != null && template.getTags().contains("counter_graft");
    }

    private static boolean broadcastCounterTrigger(ServerPlayer player) {
        if (player == null || player.connection == null) {
            return false;
        }
        BodySignalEventPacket.broadcast(player, BodySignalEventPacket.EventKind.COUNTER_TRIGGER, 1.0F);
        return true;
    }

    /**
     * 判定并施加单条规则。
     *
     * <p><b>失败语义</b>:效果是一串操作,常见形态是"先 consume 储备,再 emit 产出";中途抛错
     * 会留下半状态(花了储备却没产出)。所以施加前取一份黑板快照,任一效果抛错就整条回滚,
     * 并在日志里指出是第几个效果炸的。</p>
     *
     * <p>回滚只覆盖黑板。**已投递的伤害、已挂上的属性修饰符不可撤销**——写规则时应把这类
     * 不可逆效果放在效果列表末尾。</p>
     *
     * @return true 表示条件命中且效果已全部施加。
     */
    public static boolean runOne(@Nonnull BodyRuleContext context, @Nonnull BodyRule rule) {
        // 伤害链去重:这条规则在本链里已经发射过伤害,直接跳过——它自己的产出不会再喂回自己。
        if (context.isDamageRuleExhausted(rule)) {
            return false;
        }
        // 条件求值(含 cooldown_gate)与效果执行都必须绑定当前规则，防止多条规则共享 global 冷却键。
        BodyRule previous = context.currentRule();
        context.setCurrentRule(rule);
        try {
            try {
                if (!rule.condition().test(context)) {
                    return false;
                }
            } catch (Exception e) {
                ArsenalGraft.LOGGER.error("[rule] 规则 {} 条件求值失败,已跳过", rule.describe(), e);
                return false;
            }

            List<RuleEffect> effects = rule.effects();
            // 单效果规则不需要快照:要么成功要么失败,失败时没有"先花储备再产出"的中间态。
            // 多效果规则才有"consume 后 emit 中断"的半状态,需要快照回滚。快照要拷贝黑板 map,
            // 延迟到确实需要时再取,避免每 tick 每条规则都做几次小分配。
            BodySignalNetwork.Snapshot snapshot = effects.size() > 1 ? context.network().snapshot() : null;
            for (int i = 0; i < effects.size(); i++) {
                try {
                    effects.get(i).apply(context);
                } catch (Exception e) {
                    if (snapshot != null) {
                        context.network().restore(snapshot);
                    }
                    ArsenalGraft.LOGGER.error(
                            "[rule] 规则 {} 的第 {} 个效果失败,黑板已回滚(伤害/属性等不可逆效果无法撤销)",
                            rule.describe(), i, e);
                    return false;
                }
            }
            return true;
        } finally {
            context.setCurrentRule(previous);
        }
    }
}
