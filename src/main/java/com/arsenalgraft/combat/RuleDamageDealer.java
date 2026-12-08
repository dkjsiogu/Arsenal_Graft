package com.arsenalgraft.combat;

import com.arsenalgraft.mixin.LivingEntityAccessor;
import com.arsenalgraft.rule.BodyRuleContext;
import com.arsenalgraft.rule.RuleDamageChain;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 规则语言投递带类型伤害的唯一入口。
 *
 * <p>两件事让它必须独立成一个 helper 而不是写在效果里:</p>
 * <ol>
 *   <li><b>无敌帧</b>——在一次伤害事件内部再调 {@code target.hurt} 会被 {@code invulnerableTime} 吃掉。
 *       项目里已有解法 {@link VanillaSecondaryAttackExecutor.ConcurrentDamageWindow}(机械臂同 tick 连击
 *       就靠它),这里复用同一套,而不是另造一个绕过无敌帧的土办法。</li>
 *   <li><b>有限重入</b>——{@code convert_damage} / {@code armor_pierce} / {@code damage} 会在伤害处理器
 *       内部再发一次伤害,而那次伤害会重新进入规则管线。防自激交给 {@link RuleDamageChain}:
 *       每条规则在一次根伤害链里最多发射一次(发射者去重),整条链还有事件预算与深度上限。</li>
 * </ol>
 */
public final class RuleDamageDealer {

    private RuleDamageDealer() {
    }

    /**
     * 对 {@code target} 造成一次指定类型的伤害,穿过无敌帧。
     *
     * @param attacker 归属实体(可空 = 环境伤害);有归属才计击杀/仇恨/looting。
     * @param target   承伤者。
     * @param type     伤害类型键。
     * @param amount   伤害量;≤0 直接返回 false。
     * @return 是否真的造成了伤害。
     */
    public static boolean deal(@Nullable Entity attacker, @Nonnull LivingEntity target,
                               @Nonnull ResourceKey<DamageType> type, float amount) {
        return deal(attacker, target, type, amount, null);
    }

    /** 使用自身冷却的独立兵器保留目标原有的近战免伤窗口，受击动画仍正常播放。 */
    public static boolean dealWithOwnCooldown(@Nullable Entity attacker, @Nonnull LivingEntity target,
                                              @Nonnull ResourceKey<DamageType> type, float amount) {
        int immunity = target.invulnerableTime;
        LivingEntityAccessor access = (LivingEntityAccessor) target;
        float lastHurt = access.arsenalgraft$getLastHurt();
        try {
            return deal(attacker, target, type, amount);
        } finally {
            target.invulnerableTime = immunity;
            access.arsenalgraft$setLastHurt(lastHurt);
        }
    }

    /**
     * 同上,并声明这次伤害是"哪条规则发射的"。
     *
     * <p>发射键({@code owner|source#index})在 {@code hurt} 之前写入当前 {@link RuleDamageChain},
     * 嵌套伤害事件进规则层时,同一条规则会被跳过——它的产出不会再喂回它自己;
     * 其他规则的增幅与触发不受影响。</p>
     *
     * @param emissionRuleKey 发射规则键,来自 {@code BodyRuleContext#currentDamageRuleKey()};可空。
     */
    public static boolean deal(@Nullable Entity attacker, @Nonnull LivingEntity target,
                               @Nonnull ResourceKey<DamageType> type, float amount,
                               @Nullable String emissionRuleKey) {
        if (amount <= 0.0F || !target.isAlive() || target.level().isClientSide()) {
            return false;
        }
        RuleDamageChain chain = RuleDamageChain.active();
        boolean root = chain == null;
        if (root) {
            chain = RuleDamageChain.enter();
        }
        if (emissionRuleKey != null) {
            chain.markEmitted(emissionRuleKey);
        }
        chain.pushDamage();
        try {
            DamageSource source = ArsenalDamageTypes.of(target.level(), type, attacker);
            try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow window =
                         VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
                if (!root && BodyRuleContext.hasIncomingDamage(target)) window.preserveImmunity();
                window.openHit();
                boolean accepted = target.hurt(source, amount);
                window.captureHitResult();
                return accepted && window.didHit();
            }
        } finally {
            chain.popDamage();
            if (root) {
                RuleDamageChain.exit();
            }
        }
    }
}
