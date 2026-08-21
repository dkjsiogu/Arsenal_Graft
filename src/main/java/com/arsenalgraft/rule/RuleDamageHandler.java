package com.arsenalgraft.rule;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.MonsterRuleBuilds;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/**
 * {@code damage_taken} / {@code damage_dealt} 两个挂载点的入口。
 *
 * <p>这是伤害类型第一次真正进入身体协议。在此之前 {@code DamageSource} 全项目只被读了 3 处
 * (判弹射物、判 PLAYER_ATTACK、造伤害源),{@code BodyEvent} 完全不携带伤害源,
 * 所以"对火焰伤害 +X%""对不死生物增伤""无视护甲"这类经典词条根本无从表达。</p>
 *
 * <p>顺序:优先级 NORMAL,排在 {@code BodyDefenseSignalHandler}(HIGH)之后,
 * 所以规则看到的是**招架之后**的剩余伤害——招架是身体的既有反应,规则是在其之上的加工。</p>
 *
 * <p>同一次伤害可能触发两个挂载点:承伤方跑 {@code damage_taken},攻击方跑 {@code damage_dealt}。
 * 两边各自用自己的身体上下文求值,所以"我受火焰伤害时…"和"我打出火焰伤害时…"是两条独立规则。</p>
 *
 * <p>规则投递的追加伤害会<b>重新进入</b>本入口:它能被其他改造的 {@code scale_damage} 增幅、
 * 能触发其他改造的伤害挂载点;防自激交给 {@link RuleDamageChain}(发射者去重 + 事件预算)。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class RuleDamageHandler {

    private static final RuleTrigger TAKEN = RuleTrigger.damage(RuleTrigger.DamageDirection.TAKEN);
    private static final RuleTrigger DEALT = RuleTrigger.damage(RuleTrigger.DamageDirection.DEALT);

    private RuleDamageHandler() {
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (event.getAmount() <= 0.0F || victim.level().isClientSide()) {
            return;
        }
        // 规则投递的伤害会以嵌套 hurt() 的形式回到这里。外层事件创建伤害链,
        // 内层事件复用同一链:发射者去重 + 预算上限保证不会自激(见 RuleDamageChain)。
        RuleDamageChain chain = RuleDamageChain.active();
        boolean root = chain == null;
        if (root) {
            chain = RuleDamageChain.enter();
        }
        try {
            if (!chain.ruleLayerAllowed()) {
                return;
            }

            RuleDamage damage = new RuleDamage(event.getSource(), victim, event.getAmount());
            boolean changed = false;

            // 承伤侧。
            changed |= fire(bodyContextOf(victim), damage, TAKEN);
            // 攻击侧:同一次伤害,用攻击者自己的身体上下文再跑一遍。
            Entity attacker = damage.attacker();
            if (attacker != victim) {
                changed |= fire(bodyContextOf(attacker), damage, DEALT);
            }

            if (changed) {
                event.setAmount(damage.amount());
            }
        } finally {
            if (root) {
                RuleDamageChain.exit();
            }
        }
    }

    /**
     * 用某具身体的上下文跑一遍伤害规则。
     *
     * @return 是否有规则命中(命中才写回伤害量,避免无谓地覆盖别的 mod 的修改)。
     */
    private static boolean fire(@Nullable BodyContext body, @Nonnull RuleDamage damage,
                                @Nonnull RuleTrigger trigger) {
        if (body == null) {
            return false;
        }
        List<BodyRule> rules = InstalledRules.forContext(body);
        if (rules.isEmpty()) {
            return false;
        }
        return RuleEngine.run(new BodyRuleContext(body, null, damage), rules, trigger) > 0;
    }

    /**
     * 玩家 / 非玩家宿主 / 带构筑的原版怪物都是"身体",两边跑同一套规则。
     * 其它实体没有身体,返回 null。
     */
    @Nullable
    private static BodyContext bodyContextOf(@Nullable Entity entity) {
        if (entity instanceof ServerPlayer player) {
            return BodyTickPipeline.contextFor(player);
        }
        if (entity instanceof BodyHostEntity host) {
            return BodyTickPipeline.contextForHost(host.signalNetwork(),
                    host.modificationInventory().activeProfiles(),
                    host.bodyHostProfile(), host, host.level().getGameTime());
        }
        if (entity instanceof Monster monster) {
            // 怪物侧简单构筑:按事件构造的无状态身体上下文(见 MonsterRuleBuilds)。
            return MonsterRuleBuilds.contextFor(monster);
        }
        return null;
    }
}
