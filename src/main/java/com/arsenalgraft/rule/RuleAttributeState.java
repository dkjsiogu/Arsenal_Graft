package com.arsenalgraft.rule;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 规则施加的瞬态属性修饰符的生命周期管理。
 *
 * <p>规则不允许直接往实体上挂永久修饰符——那样卸载改造、条件不再成立、玩家登出都会留下脏数据
 * (这正是范式里"拆掉器官链路就该断"的要求)。所有属性效果都经这里登记,并且只有两种寿命:</p>
 *
 * <ul>
 *   <li><b>逐 tick 续期</b>(默认,{@code durationTicks} 省略):本 tick 结束即过期。
 *       tick 规则每 tick 重新施加一次,条件一旦不成立,下一 tick 自动消失——
 *       与 {@code SynergyBehavior} 的"清掉再应用"同一个思路。</li>
 *   <li><b>定时</b>({@code durationTicks} &gt; 0):到期前一直有效。事件规则用它,
 *       例如"受击时爆发 60 tick 的攻击加成"。</li>
 * </ul>
 *
 * <p>{@link #sweep} 由每 tick 流水线调用,清掉过期项。玩家登出/重生调 {@link #cleanup}。</p>
 */
public final class RuleAttributeState {

    /** 一个已施加的修饰符:属性 + 修饰符 id + 过期时刻。 */
    private record Applied(Holder<Attribute> attribute, ResourceLocation id, long expiresAtTick) {
    }

    private static final Map<UUID, Map<ResourceLocation, Applied>> APPLIED = new ConcurrentHashMap<>();

    private RuleAttributeState() {
    }

    /**
     * 施加(或续期)一个修饰符。
     *
     * @param durationTicks 0 表示逐 tick 续期(本 tick 末过期);&gt;0 表示定时。
     */
    public static void apply(@Nullable LivingEntity entity,
                             @Nonnull ResourceLocation attributeId,
                             @Nonnull ResourceLocation modifierId,
                             double amount,
                             @Nonnull AttributeModifier.Operation operation,
                             long gameTime,
                             int durationTicks) {
        if (entity == null) {
            return;
        }
        Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.getHolder(attributeId).orElse(null);
        if (holder == null) {
            return;
        }
        AttributeInstance instance = entity.getAttribute(holder);
        if (instance == null) {
            return;
        }
        instance.removeModifier(modifierId);
        if (amount != 0.0D) {
            instance.addTransientModifier(new AttributeModifier(modifierId, amount, operation));
        }
        long expiry = durationTicks > 0 ? gameTime + durationTicks : gameTime;
        APPLIED.computeIfAbsent(entity.getUUID(), key -> new HashMap<>())
                .put(modifierId, new Applied(holder, modifierId, expiry));
    }

    /**
     * 清掉该实体所有已过期的规则修饰符。每 tick 在规则相位**之前**调用,
     * 这样"逐 tick 续期"的效果会先掉再由当 tick 命中的规则重新挂上。
     */
    public static void sweep(@Nullable LivingEntity entity, long gameTime) {
        if (entity == null) {
            return;
        }
        Map<ResourceLocation, Applied> applied = APPLIED.get(entity.getUUID());
        if (applied == null || applied.isEmpty()) {
            return;
        }
        float maximum = entity.getMaxHealth(), health = entity.getHealth();
        Iterator<Map.Entry<ResourceLocation, Applied>> iterator = applied.entrySet().iterator();
        while (iterator.hasNext()) {
            Applied entry = iterator.next().getValue();
            if (gameTime > entry.expiresAtTick()) {
                AttributeInstance instance = entity.getAttribute(entry.attribute());
                if (instance != null) {
                    instance.removeModifier(entry.id());
                }
                iterator.remove();
            }
        }
        if (applied.isEmpty()) {
            APPLIED.remove(entity.getUUID());
        }
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(entity, maximum, health);
    }

    /** 玩家登出/重生,或宿主实体移除时调用:摘掉全部规则修饰符并忘掉记录。 */
    public static void cleanup(@Nullable LivingEntity entity) {
        if (entity == null) {
            return;
        }
        Map<ResourceLocation, Applied> applied = APPLIED.remove(entity.getUUID());
        if (applied == null) {
            return;
        }
        float maximum = entity.getMaxHealth(), health = entity.getHealth();
        for (Applied entry : applied.values()) {
            AttributeInstance instance = entity.getAttribute(entry.attribute());
            if (instance != null) {
                instance.removeModifier(entry.id());
            }
        }
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(entity, maximum, health);
    }

    /** 实体已下线、只剩 UUID 时的兜底清理(拿不到实体就只丢记录)。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("RuleAttributeState", RuleAttributeState::forget);
    }

    public static void forget(@Nonnull UUID entityId) {
        APPLIED.remove(entityId);
    }

    /** 仅供单测。 */
    public static int trackedCount(@Nonnull UUID entityId) {
        Map<ResourceLocation, Applied> applied = APPLIED.get(entityId);
        return applied == null ? 0 : applied.size();
    }

    /** 仅供单测:清空全局状态。 */
    public static void clearAll() {
        APPLIED.clear();
    }
}
