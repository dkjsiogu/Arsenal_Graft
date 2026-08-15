package com.arsenalgraft.integration.spell;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.CombatAmplifiers;
import com.arsenalgraft.rule.BuildIndex;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 铁魔法伤害 × 改造放大器联动。
 *
 * <p>Iron's 在 {@code SpellDamageEvent} 里给出可改写的法术伤害量;本类用反射注册监听
 * (主模组不硬依赖 Iron's),把施法玩家构筑在 CAST 总线上的放大器乘区
 * ({@code amp_multiplier} 同款 {@link CombatAmplifiers})乘进这次法术伤害。</p>
 *
 * <p>这是攻击放大器之外的第二条"指数律进真实伤害"路径:机械走 ImpactOverdrive,
 * 法术走 SpellDamageEvent,两边吃同一个求解器。与机械侧同样的兑现曲线——基础伤害先按
 * 乘区放大,再按乘区当量追加伤害,最后单发封顶:完全体(×16384)单发约 296 万,
 * 承伤折半与护甲后落地约 130 万,4-5 发分胜负,和机械侧 26 秒 TTK 对齐。</p>
 */
public final class SpellDamageAmplifier {

    private static final String EVENT_CLASS = "io.redspace.ironsspellbooks.api.events.SpellDamageEvent";

    /** 每单位乘区当量追加伤害:满乘区 16384 时追加约 286 万(指数律的兑现率)。 */
    private static final double DAMAGE_PER_MAGNITUDE = 175.0D;
    /** 单发法术伤害上界:完全体 = 基础×16384 + 16383×175 ≈ 296 万(承伤折半/护甲后约 130 万)。 */
    private static final double MAX_SPELL_DAMAGE = 3_200_000.0D;

    private static volatile boolean registered = false;

    private SpellDamageAmplifier() {
    }

    public static synchronized void registerIfPresent() {
        if (registered) {
            return;
        }
        registered = true;
        try {
            Class<?> eventClass = Class.forName(EVENT_CLASS);
            Method getAmount = eventClass.getMethod("getAmount");
            Method setAmount = eventClass.getMethod("setAmount", float.class);
            Method getSource = eventClass.getMethod("getSpellDamageSource");
            Method getTarget = LivingEventTargets.getTargetMethod();

            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                    (Class) eventClass, (java.util.function.Consumer) (java.util.function.Consumer<Object>) event -> {
                if (!eventClass.isInstance(event)) {
                    return;
                }
                try {
                    LivingEntity target = (LivingEntity) getTarget.invoke(event);
                    Object spellSource = getSource.invoke(event);
                    Entity attacker = (Entity) DamageSource.class.getMethod("getEntity")
                            .invoke(spellSource);
                    if (!(attacker instanceof ServerPlayer player) || player.level().isClientSide()) {
                        return;
                    }
                    var body = BodyTickPipeline.contextFor(player);
                    double multiplier = CombatAmplifiers.multiplierFor(
                            new BuildIndex(body.profiles(), List.of()), "cast", "magic");
                    if (multiplier <= 1.0D) {
                        return;
                    }
                    float amount = (float) getAmount.invoke(event);
                    float amplified = (float) Math.min(MAX_SPELL_DAMAGE,
                            amount * multiplier + (multiplier - 1.0D) * DAMAGE_PER_MAGNITUDE);
                    setAmount.invoke(event, amplified);
                } catch (ReflectiveOperationException e) {
                    ArsenalGraft.LOGGER.warn("[ironLink] 法术伤害放大器跳过本次事件: {}", e.toString());
                }
            });
            ArsenalGraft.LOGGER.info("[ironLink] SpellDamageEvent 放大器已注册:法术伤害吃 CAST 乘区");
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.warn("[ironLink] SpellDamageEvent 放大器不可用: {}", e.toString());
        }
    }

    /** LivingEvent.getEntity 是继承来的,反射类名不直接可见,单独缓存。 */
    private static final class LivingEventTargets {
        private static Method targetMethod;

        static synchronized Method getTargetMethod() throws ReflectiveOperationException {
            if (targetMethod == null) {
                targetMethod = Class.forName("net.neoforged.neoforge.event.entity.living.LivingEvent")
                        .getMethod("getEntity");
            }
            return targetMethod;
        }
    }
}
