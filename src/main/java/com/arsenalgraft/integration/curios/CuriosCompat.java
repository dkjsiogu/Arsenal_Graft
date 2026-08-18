package com.arsenalgraft.integration.curios;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Curios 兼容层——反射调用 Curios API,避免硬依赖。
 *
 * <p>入口:{@link #isLoaded()} → {@link #countEquipped(LivingEntity)} /
 * {@link #sumAttribute(LivingEntity, String)}。</p>
 *
 * <p>Curios 缺失时所有查询返回 0,不抛异常。</p>
 */
public final class CuriosCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger(CuriosCompat.class);
    private static final String CURIOS_API_CLASS = "top.theillusivec4.curios.api.CuriosApi";

    private static volatile Boolean loaded;
    // 反射缓存
    private static Method getCuriosInventory;
    private static Method getEquippedCurios;
    private static Method getSlots;
    private static Method isEquipped;
    private static volatile boolean resolved;

    private CuriosCompat() {
    }

    public static boolean isLoaded() {
        if (loaded == null) {
            try {
                Class.forName(CURIOS_API_CLASS);
                loaded = true;
                resolveReflection();
            } catch (ClassNotFoundException e) {
                loaded = false;
                LOGGER.debug("Curios 未加载,跳过集成。");
            }
        }
        return loaded;
    }

    private static synchronized void resolveReflection() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> api = Class.forName(CURIOS_API_CLASS);
            getCuriosInventory = api.getMethod("getCuriosInventory", LivingEntity.class);

            Class<?> handlerClass = Class.forName(
                    "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            getEquippedCurios = handlerClass.getMethod("getEquippedCurios");
            getSlots = handlerClass.getMethod("getSlots");
            // Item 版本的 isEquipped 直接可用
            Class<?> itemHandlerClass = Class.forName(
                    "net.neoforged.neoforge.items.IItemHandlerModifiable");
            isEquipped = handlerClass.getMethod("isEquipped", net.minecraft.world.item.Item.class);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Curios 反射解析失败: {}", e.toString());
        }
    }

    // ==================== 公共查询 ====================

    /**
     * 玩家当前装备的 Curios 物品总数(非空槽位)。
     */
    public static int countEquipped(@Nonnull LivingEntity entity) {
        if (!isLoaded() || getCuriosInventory == null || getEquippedCurios == null) {
            return 0;
        }
        try {
            Optional<?> opt = (Optional<?>) getCuriosInventory.invoke(null, entity);
            if (opt.isEmpty()) return 0;
            Object handler = opt.get();
            Object itemHandler = getEquippedCurios.invoke(handler);
            if (!(itemHandler instanceof net.neoforged.neoforge.items.IItemHandler inv)) {
                return 0;
            }
            int count = 0;
            for (int i = 0; i < inv.getSlots(); i++) {
                if (!inv.getStackInSlot(i).isEmpty()) count++;
            }
            return count;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("Curios countEquipped 失败: {}", e.toString());
            return 0;
        }
    }

    /**
     * 所有已装备 Curios 上指定属性的修饰符总和(操作类型为 {@code ADDITION} 的加数。
     * 例: {@code sumAttribute(player, "irons_spellbooks:max_mana")}。
     */
    public static double sumAttribute(@Nonnull LivingEntity entity, @Nonnull String attributeId) {
        if (!isLoaded() || getCuriosInventory == null || getEquippedCurios == null) {
            return 0.0D;
        }
        try {
            Optional<?> opt = (Optional<?>) getCuriosInventory.invoke(null, entity);
            if (opt.isEmpty()) return 0.0D;
            Object handler = opt.get();
            Object itemHandler = getEquippedCurios.invoke(handler);
            if (!(itemHandler instanceof net.neoforged.neoforge.items.IItemHandler inv)) {
                return 0.0D;
            }
            ResourceLocation attrId = ResourceLocation.tryParse(attributeId);
            if (attrId == null) return 0.0D;
            Attribute attr = BuiltInRegistries.ATTRIBUTE.get(attrId);
            if (attr == null) return 0.0D;
            double sum = 0.0D;
            for (int i = 0; i < inv.getSlots(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (stack.isEmpty()) continue;
                // 走原版 ItemStack 的属性查询:Curios 的 getAttributeModifiers
                // 最终会通过 ICurioItem 接口分发,与 Iron's CurioBaseItem 一致
                for (var entry : stack.getAttributeModifiers().modifiers()) {
                    if (entry.attribute().is(attrId) &&
                            entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
                        sum += entry.modifier().amount();
                    }
                }
            }
            return sum;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("Curios sumAttribute 失败: {}", e.toString());
            return 0.0D;
        }
    }
}