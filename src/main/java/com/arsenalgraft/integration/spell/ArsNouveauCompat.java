package com.arsenalgraft.integration.spell;

import com.arsenalgraft.api.CastingConduit;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * ArsNouveauCompat - Ars Nouveau 法术系统兼容
 *
 * 通过反射调用 Ars Nouveau API，避免硬依赖
 *
 * 关键 API：
 * - SpellCasterRegistry.from(stack) - 获取施法者
 * - SpellResolver - 执行法术
 * - SpellContext - 法术上下文
 */
public class ArsNouveauCompat implements ISpellCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger(ArsNouveauCompat.class);
    private static final int DEFAULT_COOLDOWN_TICKS = 20;
    private static final int DEFAULT_MANA_COST = 10;
    private static final ResourceLocation CURRENT_SPELL_ID =
            ResourceLocation.fromNamespaceAndPath("ars_nouveau", "current");

    private boolean apiAvailable = false;

    public ArsNouveauCompat() {
        try {
            // 尝试加载 Ars Nouveau 的核心类
            Class.forName("com.hollingsworth.arsnouveau.api.spell.Spell");
            Class.forName("com.hollingsworth.arsnouveau.api.spell.SpellResolver");
            Class.forName("com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry");
            apiAvailable = true;
            LOGGER.debug("Ars Nouveau API 类加载成功");
        } catch (ClassNotFoundException e) {
            LOGGER.warn("Ars Nouveau API 类未找到: {}", e.getMessage());
            apiAvailable = false;
        }
    }

    @Override
    @Nonnull
    public String getModId() {
        return "ars_nouveau";
    }

    @Override
    public boolean isSpellFocus(@Nonnull ItemStack stack) {
        if (!apiAvailable || stack.isEmpty()) return false;

        try {
            // 使用反射调用 SpellCasterRegistry.hasCaster(stack)
            Class<?> registryClass = Class.forName(
                    "com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry");
            java.lang.reflect.Method hasCaster = registryClass.getMethod("hasCaster", ItemStack.class);
            return (boolean) hasCaster.invoke(null, stack);
        } catch (Exception e) {
            LOGGER.debug("检查 Ars Nouveau 施法物品失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean canCastSpell(@Nonnull Player player,
                                 @Nonnull ResourceLocation spellId,
                                 @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;

        // 检查冷却和魔力
        return !isOnCooldown(player, spellId) && hasEnoughMana(player, spellId);
    }

    @Override
    public boolean castSpell(@Nonnull Player player,
                              @Nullable ItemStack spellSource,
                              @Nonnull ResourceLocation spellId,
                              @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;

        try {
            ItemStack source = spellSource == null ? ItemStack.EMPTY : spellSource;
            if (!source.isEmpty()) {
                return castFromItem(player, source, spellId, conduit);
            }
            LOGGER.debug("Ars Nouveau: 未提供法术来源物品，拒绝按 {} 凭空构造 spell", spellId);
            return false;
        } catch (Exception e) {
            LOGGER.warn("Ars Nouveau 施法失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 从物品施放法术
     */
    private boolean castFromItem(Player player, ItemStack stack, ResourceLocation spellId, CastingConduit conduit) {
        try {
            // 获取 AbstractCaster
            Object caster = readCaster(stack);

            if (caster == null) {
                return false;
            }

            // 调用 castSpell 方法
            // AbstractCaster.castSpell(Level, LivingEntity, InteractionHand, Component, Spell)
            Class<?> casterClass = Class.forName(
                    "com.hollingsworth.arsnouveau.api.spell.AbstractCaster");

            // 获取当前法术
            Method getSpellMethod = casterClass.getMethod("getSpell");
            Object spell = getSpellMethod.invoke(caster);

            if (spell == null) {
                return false;
            }
            if (!matchesRequestedSpell(spell, spellId) && !spellContainsPart(spell, spellId)) {
                LOGGER.debug("Ars Nouveau 物品当前法术与请求法术 {} 不匹配", spellId);
                return false;
            }

            // 执行施法
            java.lang.reflect.Method castMethod = casterClass.getMethod("castSpell",
                    net.minecraft.world.level.Level.class,
                    net.minecraft.world.entity.LivingEntity.class,
                    net.minecraft.world.InteractionHand.class,
                    net.minecraft.network.chat.Component.class,
                    Class.forName("com.hollingsworth.arsnouveau.api.spell.Spell"));

            InteractionHand sourceHand = findSourceHand(player, stack);
            if (sourceHand == null) {
                LOGGER.debug("Ars Nouveau: 法术来源物品不在玩家主手或副手，拒绝用虚假手部上下文施法");
                return false;
            }
            Object result = castMethod.invoke(caster, player.level(), player,
                    sourceHand, null, spell);

            return isSuccessfulCastResult(result);
        } catch (Exception e) {
            LOGGER.debug("Ars Nouveau 物品施法失败: {}", e.getMessage());
            return false;
        }
    }

    @Nullable
    private Object readCaster(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        try {
            Class<?> registryClass = Class.forName(
                    "com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry");
            Method fromMethod = registryClass.getMethod("from", ItemStack.class);
            return fromMethod.invoke(null, stack);
        } catch (Exception e) {
            LOGGER.debug("读取 Ars Nouveau caster 失败: {}", e.getMessage());
            return null;
        }
    }

    @Nullable
    private InteractionHand findSourceHand(Player player, ItemStack stack) {
        if (ItemStack.matches(player.getMainHandItem(), stack)) {
            return InteractionHand.MAIN_HAND;
        }
        if (ItemStack.matches(player.getOffhandItem(), stack)) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    boolean matchesRequestedSpell(Object spell, ResourceLocation spellId) {
        if (CURRENT_SPELL_ID.equals(spellId)) {
            return true;
        }
        ResourceLocation actualId = tryReadSpellId(spell);
        if (actualId == null) {
            LOGGER.debug("Ars Nouveau 当前法术无整体 ID，将按 glyph recipe 匹配请求 {}", spellId);
            return false;
        }
        return actualId.equals(spellId);
    }

    boolean spellContainsPart(Object spell, ResourceLocation spellId) {
        try {
            Method serializeRecipe = spell.getClass().getMethod("serializeRecipe");
            Object value = serializeRecipe.invoke(spell);
            if (value instanceof Iterable<?> parts) {
                for (Object part : parts) {
                    ResourceLocation id = asResourceLocation(part);
                    if (spellId.equals(id)) {
                        return true;
                    }
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // Older versions may not expose serialized recipes; try raw recipe below.
        }
        try {
            Method recipeMethod = spell.getClass().getMethod("recipe");
            Object value = recipeMethod.invoke(spell);
            if (value instanceof Iterable<?> parts) {
                for (Object part : parts) {
                    ResourceLocation id = tryReadSpellId(part);
                    if (spellId.equals(id)) {
                        return true;
                    }
                }
            }
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
        return false;
    }

    @Nullable
    private ResourceLocation tryReadSpellId(Object spell) {
        for (String methodName : new String[]{"getRegistryName", "getId", "id"}) {
            try {
                Method method = spell.getClass().getMethod(methodName);
                Object value = method.invoke(spell);
                ResourceLocation id = asResourceLocation(value);
                if (id != null) {
                    return id;
                }
            } catch (ReflectiveOperationException ignored) {
                // 不同版本的 Ars Nouveau Spell 未必暴露稳定 ID。
            }
        }
        return null;
    }

    @Nullable
    private ResourceLocation asResourceLocation(Object value) {
        if (value instanceof ResourceLocation id) {
            return id;
        }
        if (value instanceof String text) {
            return ResourceLocation.tryParse(text);
        }
        return null;
    }

    static boolean isSuccessfulCastResult(@Nullable Object result) {
        if (result == null) {
            return false;
        }
        if (result instanceof Boolean value) {
            return value;
        }
        if (result instanceof ItemStack stack) {
            return !stack.isEmpty();
        }
        if (result instanceof net.minecraft.world.InteractionResult interactionResult) {
            return interactionResult.consumesAction();
        }
        try {
            Method getResultMethod = result.getClass().getMethod("getResult");
            Object unwrapped = getResultMethod.invoke(result);
            return unwrapped != result && isSuccessfulCastResult(unwrapped);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    @Override
    public int getSpellCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        // Ars Nouveau 的冷却由法术本身管理
        // 默认返回 20 tick (1秒)
        if (!apiAvailable) {
            return DEFAULT_COOLDOWN_TICKS;
        }
        Object spell = findSpell(spellId);
        return readSpellCooldown(spell, DEFAULT_COOLDOWN_TICKS);
    }

    @Override
    public int getSpellManaCost(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        if (!apiAvailable) {
            return DEFAULT_MANA_COST;
        }
        Object spell = findSpell(spellId);
        return readSpellManaCost(spell, DEFAULT_MANA_COST);
    }

    @Override
    public boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        if (!apiAvailable) return false;
        if (player.isCreative()) return true;

        try {
            Class<?> manaUtilClass = Class.forName(
                    "com.hollingsworth.arsnouveau.api.util.ManaUtil");

            java.lang.reflect.Method getCurrentMana = manaUtilClass.getMethod(
                    "getCurrentMana", net.minecraft.world.entity.LivingEntity.class);
            Object currentManaValue = getCurrentMana.invoke(null, player);
            int currentMana = currentManaValue instanceof Number number ? number.intValue() : 0;

            return currentMana >= getSpellManaCost(player, spellId);
        } catch (Exception e) {
            LOGGER.debug("检查 Ars Nouveau 魔力失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean isOnCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return false;
    }

    @Nullable
    private Object findSpell(ResourceLocation spellId) {
        for (String className : new String[]{
                "com.hollingsworth.arsnouveau.api.registry.SpellRegistry",
                "com.hollingsworth.arsnouveau.common.spell.SpellRegistry"
        }) {
            try {
                Class<?> registryClass = Class.forName(className);
                Object spell = invokeRegistryLookup(registryClass, spellId);
                if (spell != null) {
                    return spell;
                }
            } catch (ReflectiveOperationException e) {
                LOGGER.debug("Ars Nouveau spell registry {} unavailable: {}", className, e.getMessage());
            }
        }
        return null;
    }

    @Nullable
    private static Object invokeRegistryLookup(Class<?> registryClass, ResourceLocation spellId)
            throws ReflectiveOperationException {
        for (String methodName : new String[]{"getSpell", "get", "getSpellFromId", "byId"}) {
            Object spell = invokeOptionalLookup(null, registryClass, methodName, spellId);
            if (spell != null) {
                return spell;
            }
        }
        for (String fieldName : new String[]{"INSTANCE", "REGISTRY"}) {
            try {
                Object registry = registryClass.getField(fieldName).get(null);
                for (String methodName : new String[]{"getSpell", "get", "getSpellFromId", "byId"}) {
                    Object spell = invokeOptionalLookup(registry, registry.getClass(), methodName, spellId);
                    if (spell != null) {
                        return spell;
                    }
                }
            } catch (NoSuchFieldException ignored) {
                // Some Ars Nouveau versions expose only static methods.
            }
        }
        return null;
    }

    @Nullable
    private static Object invokeOptionalLookup(@Nullable Object target, Class<?> owner,
                                               String methodName, ResourceLocation spellId) {
        try {
            Method method = owner.getMethod(methodName, ResourceLocation.class);
            return method.invoke(target, spellId);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    static int readSpellCooldown(@Nullable Object spell, int fallback) {
        return readIntProperty(spell, fallback,
                "getCooldown", "getSpellCooldown", "cooldown", "spellCooldown");
    }

    static int readSpellManaCost(@Nullable Object spell, int fallback) {
        int value = readIntProperty(spell, Integer.MIN_VALUE,
                "getManaCost", "getCost", "manaCost", "cost");
        return value == Integer.MIN_VALUE ? fallback : value;
    }

    private static int readIntProperty(@Nullable Object target, int fallback, String... methodNames) {
        if (target == null) {
            return fallback;
        }
        for (String methodName : methodNames) {
            Integer value = invokeIntMethod(target, methodName);
            if (value != null) {
                return Math.max(0, value);
            }
        }
        return fallback;
    }

    @Nullable
    private static Integer invokeIntMethod(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            return asInt(method.invoke(target));
        } catch (ReflectiveOperationException ignored) {
            // Try level-based Ars-style signatures below.
        }
        try {
            Method method = target.getClass().getMethod(methodName, int.class);
            return asInt(method.invoke(target, 1));
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @Nullable
    private static Integer asInt(@Nullable Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        return null;
    }
}
