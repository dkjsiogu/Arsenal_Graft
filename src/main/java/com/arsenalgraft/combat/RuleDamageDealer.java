package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 规则语言投递带类型伤害的唯一入口。
 *
 * <p>两件事让它必须独立成一个 helper 而不是写在效果里:</p>
 * <ol>
 *   <li><b>无敌帧</b>——在一次伤害事件内部再调 {@code target.hurt} 会被 {@code invulnerableTime} 吃掉。
 *       项目里已有解法 {@link VanillaSecondaryAttackExecutor.ConcurrentDamageWindow}(机械臂同 tick 连击
 *       就靠它),这里复用同一套,而不是另造一个绕过无敌帧的土办法。</li>
 *   <li><b>重入</b>——{@code convert_damage} / {@code armor_pierce} 会在伤害处理器内部再发一次伤害,
 *       而那次伤害又会触发处理器。这里用每实体的重入标记切断环路:规则发出的伤害不再触发规则。</li>
 * </ol>
 */
public final class RuleDamageDealer {

    /** 正在被规则伤害的实体;期间不再对它跑伤害挂载点,避免自激。 */
    private static final Set<UUID> IN_FLIGHT = new HashSet<>();

    private RuleDamageDealer() {
    }

    /** 该实体当前是否正在承受规则发出的伤害(伤害挂载点据此跳过,防止无限递归)。 */
    public static boolean isReentrant(@Nonnull LivingEntity entity) {
        return IN_FLIGHT.contains(entity.getUUID());
    }

    /**
     * 对 {@code target} 造成一次指定类型的伤害,穿过无敌帧,并且不会再次触发规则伤害挂载点。
     *
     * @param attacker 归属实体(可空 = 环境伤害);有归属才计击杀/仇恨/looting。
     * @param target   承伤者。
     * @param type     伤害类型键。
     * @param amount   伤害量;≤0 直接返回 false。
     * @return 是否真的造成了伤害。
     */
    public static boolean deal(@Nullable Entity attacker, @Nonnull LivingEntity target,
                               @Nonnull ResourceKey<DamageType> type, float amount) {
        if (amount <= 0.0F || !target.isAlive() || target.level().isClientSide()) {
            return false;
        }
        UUID targetId = target.getUUID();
        if (!IN_FLIGHT.add(targetId)) {
            // 已在规则伤害中:说明规则链自己套了环,直接拒绝而不是越陷越深。
            ArsenalGraft.LOGGER.warn("[rule] 对 {} 的规则伤害发生重入,已阻断", target.getName().getString());
            return false;
        }
        try {
            DamageSource source = ArsenalDamageTypes.of(target.level(), type, attacker);
            try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow window =
                         VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
                window.openHit();
                boolean accepted = target.hurt(source, amount);
                window.captureHitResult();
                return accepted && window.didHit();
            }
        } finally {
            IN_FLIGHT.remove(targetId);
        }
    }
}
