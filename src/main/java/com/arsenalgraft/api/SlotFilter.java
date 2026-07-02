package com.arsenalgraft.api;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;

/**
 * SlotFilter - 物品栏槽位过滤器类型
 *
 * 定义物品栏可以接受的物品类型
 */
public enum SlotFilter {
    /** 任意物品 */
    ANY("any") {
        @Override
        public boolean accepts(ItemStack stack) {
            return !stack.isEmpty();
        }
    },

    /** 武器（有攻击伤害属性的物品） */
    WEAPON("weapon") {
        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;

            // 检查是否有攻击伤害属性
            var modifiers = stack.getAttributeModifiers();
            for (var entry : modifiers.modifiers()) {
                if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)) {
                    if (entry.modifier().amount() > 0) {
                        return true;
                    }
                }
            }

            // 检查是否是远程武器
            if (stack.getItem() instanceof ProjectileWeaponItem) {
                return true;
            }

            // 检查是否是工具类物品
            if (stack.getItem() instanceof TieredItem) {
                return true;
            }

            return false;
        }
    },

    /** 护甲 */
    ARMOR("armor") {
        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;
            return stack.getItem() instanceof ArmorItem;
        }
    },

    /** 工具（不是武器的工具） */
    TOOL("tool") {
        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;
            return stack.getItem() instanceof TieredItem && !WEAPON.accepts(stack);
        }
    },

    /** 消耗品（食物、药水等） */
    CONSUMABLE("consumable") {
        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;
            return stack.getFoodProperties(null) != null ||
                    stack.is(Items.POTION) ||
                    stack.is(Items.SPLASH_POTION) ||
                    stack.is(Items.LINGERING_POTION);
        }
    },

    /** 可堆叠物品 */
    STACKABLE("stackable") {
        @Override
        public boolean accepts(ItemStack stack) {
            if (stack.isEmpty()) return false;
            return stack.getMaxStackSize() > 1;
        }
    },

    /** 盾牌 */
    SHIELD("shield") {
        @Override
        public boolean accepts(ItemStack stack) {
            return !stack.isEmpty() && stack.is(Items.SHIELD);
        }
    },

    /** Iron's Spells 法术容器物品。 */
    SPELL_BOOK("spell_book") {
        @Override
        public boolean accepts(ItemStack stack) {
            return SpellBookProbe.accepts(stack);
        }
    };

    private final String id;

    SlotFilter(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    /**
     * 检查物品是否被此过滤器接受
     */
    public abstract boolean accepts(ItemStack stack);

    /**
     * 根据ID获取过滤器类型
     */
    public static SlotFilter fromId(String id) {
        if (id == null || id.isEmpty()) {
            return ANY;
        }
        for (SlotFilter filter : values()) {
            if (filter.id.equalsIgnoreCase(id)) {
                return filter;
            }
        }
        return ANY;
    }

    /**
     * 获取翻译键
     */
    public String getTranslationKey() {
        return "slot_filter.arsenalgraft." + id;
    }

    private static final class SpellBookProbe {
        private static final Logger LOGGER = LoggerFactory.getLogger(SlotFilter.class);
        private static final String CONTAINER_CLASS = "io.redspace.ironsspellbooks.api.spells.ISpellContainer";
        private static Class<?> containerClass;
        private static java.lang.reflect.Method isContainerMethod;
        private static java.lang.reflect.Method getMethod;
        private static boolean initialized;

        private static boolean accepts(@Nonnull ItemStack stack) {
            if (stack.isEmpty() || !ensureInitialized()) {
                return false;
            }
            try {
                if (isContainerMethod != null) {
                    return (boolean) isContainerMethod.invoke(null, stack);
                }
                return getMethod != null && getMethod.invoke(null, stack) != null;
            } catch (ReflectiveOperationException e) {
                LOGGER.debug("SPELL_BOOK 过滤器检查失败: {}", e.getMessage());
                return false;
            }
        }

        private static boolean ensureInitialized() {
            if (initialized) {
                return isContainerMethod != null || getMethod != null;
            }
            initialized = true;
            try {
                containerClass = Class.forName(CONTAINER_CLASS);
                isContainerMethod = findMethod(containerClass, "isSpellContainer");
                getMethod = findMethod(containerClass, "get");
            } catch (ReflectiveOperationException e) {
                LOGGER.debug("Iron's Spells ISpellContainer 不可用，SPELL_BOOK 过滤器关闭: {}", e.getMessage());
                containerClass = null;
                isContainerMethod = null;
                getMethod = null;
            }
            return isContainerMethod != null || getMethod != null;
        }

        private static java.lang.reflect.Method findMethod(Class<?> owner, String name) {
            try {
                return owner.getMethod(name, ItemStack.class);
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }
    }
}
