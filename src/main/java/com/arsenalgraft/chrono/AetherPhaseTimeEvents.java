package com.arsenalgraft.chrono;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.mixin.LivingEntityAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * 时间缓滞领域的 NeoForge 事件旁路——用事件实现实体移动/攻击减速。
 *
 * <p>实现:
 * <ul>
 *   <li>{@code EntityTickEvent.Pre} 在实体 tick 前把 deltaMovement/fallDistance 缩放到时间倍率,
 *       并在高减速时跳过 tick(通过 {@link AetherPhaseTimeFieldRuntime#shouldSuppressEntityTick});</li>
 *   <li>对 {@link LivingEntity},用 {@link LivingEntityAccessor} 把攻击冷却字段按时间倍率拉长,
 *       让生物在靠近玩家时攻击间隔变长。</li>
 * </ul>
 * </p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class AetherPhaseTimeEvents {

    private AetherPhaseTimeEvents() {}

    @SubscribeEvent
    public static void onEntityTickPre(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return;
        }
        if (entity instanceof LivingEntity living && living.isDeadOrDying()) {
            return;
        }
        // 领域所有者自己不受影响;其他实体按距离减速。
        if (AetherPhaseTimeFieldRuntime.shouldSuppressEntityTick(entity)) {
            event.setCanceled(true);
            return;
        }
        double scale = AetherPhaseTimeFieldRuntime.motionScaleFor(entity);
        if (scale >= 1.0) {
            return;
        }
        // 缩放本 tick 的运动向量与下落距离:实体移动代码会按此推进。
        entity.setDeltaMovement(entity.getDeltaMovement().scale(scale));
        if (entity instanceof LivingEntity living) {
            living.fallDistance *= scale;
            // 拉长攻击冷却:每次 tick 额外增加 (1/scale - 1) 点冷却,使攻击间隔变长。
            if (living instanceof com.arsenalgraft.mixin.LivingEntityAccessor accessor) {
                int current = accessor.arsenalgraft$getAttackStrengthTicker();
                int extra = (int) Math.ceil((1.0 / scale) - 1.0);
                if (extra > 0) {
                    accessor.arsenalgraft$setAttackStrengthTicker(current + extra);
                }
            }
        }
    }
}
