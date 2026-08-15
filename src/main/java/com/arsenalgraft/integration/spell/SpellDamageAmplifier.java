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
 * 法术走 SpellDamageEvent,两边吃同一个求解器。</p>
 */
public final class SpellDamageAmplifier {

    private static final String EVENT_CLASS = "io.redspace.ironsspellbooks.api.events.SpellDamageEvent";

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
                    float amplified = (float) Math.min(1.0E9F, amount * multiplier);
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
