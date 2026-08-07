package com.arsenalgraft.integration.spell;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.CastingConduit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SpellBridge - 法术系统兼容桥
 *
 * 统一接口，支持 Iron's Spells n Spellbooks。
 *
 * 设计原则：
 * - 运行时检测mod是否加载
 * - 使用反射或软依赖避免硬编码依赖
 * - 提供统一的施法接口
 */
public class SpellBridge {

    /** Iron's Spells 是否可用 */
    private static Boolean ironsSpellsAvailable = null;

    /** 兼容处理器 */
    private static ISpellCompat ironsSpellsCompat = null;
    private static final int STACK_CACHE_LIMIT = 256;
    private static final Object STACK_CACHE_LOCK = new Object();
    private static final Map<StackCacheKey, Boolean> FOCUS_CACHE = boundedCache();
    private static final Map<StackCacheKey, String> SYSTEM_CACHE = boundedCache();
    private static final Map<StackCacheKey, List<IronsSpellsCompat.SpellEntry>> ACTIVE_SPELL_CACHE = boundedCache();

    // ==================== 初始化 ====================

    /**
     * 初始化法术桥（在mod加载时调用）
     */
    public static void init() {
        // 检测 Iron's Spells
        ironsSpellsAvailable = ModList.get().isLoaded("irons_spellbooks");
        if (ironsSpellsAvailable) {
            try {
                ironsSpellsCompat = new IronsSpellsCompat();
                ArsenalGraft.LOGGER.info("SpellBridge: Iron's Spells 兼容已启用");
            } catch (Exception e) {
                ironsSpellsAvailable = false;
                ArsenalGraft.LOGGER.warn("SpellBridge: Iron's Spells 兼容初始化失败: {}", e.getMessage());
            }
        }
    }

    // ==================== 状态查询 ====================

    public static boolean isIronsSpellsAvailable() {
        if (ironsSpellsAvailable == null) {
            ironsSpellsAvailable = ModList.get().isLoaded("irons_spellbooks");
        }
        return ironsSpellsAvailable;
    }

    // ==================== 物品检测 ====================

    /**
     * 检查物品是否是法术聚焦物品（法杖、法术书等）
     */
    public static boolean isSpellFocus(@Nonnull ItemStack stack) {
        if (stack.isEmpty()) return false;
        StackCacheKey key = StackCacheKey.of(stack);
        synchronized (STACK_CACHE_LOCK) {
            Boolean cached = FOCUS_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }

        // 检查 Iron's Spells 施法物品
        if (isIronsSpellsAvailable() && ironsSpellsCompat != null) {
            if (ironsSpellsCompat.isSpellFocus(stack)) {
                cacheFocus(key, true, "irons_spellbooks");
                return true;
            }
        }

        cacheFocus(key, false, null);
        return false;
    }

    /**
     * 获取物品所属的法术系统
     */
    @Nullable
    public static String getSpellSystem(@Nonnull ItemStack stack) {
        if (stack.isEmpty()) return null;
        StackCacheKey key = StackCacheKey.of(stack);
        synchronized (STACK_CACHE_LOCK) {
            if (SYSTEM_CACHE.containsKey(key)) {
                return SYSTEM_CACHE.get(key);
            }
        }

        if (isIronsSpellsAvailable() && ironsSpellsCompat != null) {
            if (ironsSpellsCompat.isSpellFocus(stack)) {
                cacheFocus(key, true, "irons_spellbooks");
                return "irons_spellbooks";
            }
        }

        cacheFocus(key, false, null);
        return null;
    }

    // ==================== 施法操作 ====================

    /**
     * 检查是否可以施放法术
     */
    public static boolean canCastSpell(@Nonnull Player player,
                                        @Nonnull ResourceLocation spellId,
                                        @Nonnull CastingConduit conduit) {
        String namespace = spellId.getNamespace();

        if (namespace.equals("irons_spellbooks")) {
            if (isIronsSpellsAvailable() && ironsSpellsCompat != null) {
                return ironsSpellsCompat.canCastSpell(player, spellId, conduit);
            }
        }

        if (isIronsSpellsAvailable() && ironsSpellsCompat != null) {
            if (ironsSpellsCompat.canCastSpell(player, spellId, conduit)) {
                return true;
            }
        }

        return false;
    }

    /**
     * 施放法术
     *
     * @param player 施法者
     * @param spellSource 法术来源物品（可为null，使用默认法术）
     * @param spellId 法术ID
     * @param conduit 施法导管
     * @return 是否成功施放
     */
    public static boolean castSpell(@Nonnull Player player,
                                     @Nullable ItemStack spellSource,
                                     @Nonnull ResourceLocation spellId,
                                     @Nonnull CastingConduit conduit) {
        String namespace = spellId.getNamespace();

        if (namespace.equals("irons_spellbooks")) {
            if (isIronsSpellsAvailable() && ironsSpellsCompat != null) {
                return ironsSpellsCompat.castSpell(player, spellSource, spellId, conduit);
            }
        }

        // 如果有法术来源物品，根据物品类型判断
        if (spellSource != null && !spellSource.isEmpty()) {
            String system = getSpellSystem(spellSource);
            if ("irons_spellbooks".equals(system) && ironsSpellsCompat != null) {
                return ironsSpellsCompat.castSpell(player, spellSource, spellId, conduit);
            }
        }

        ArsenalGraft.LOGGER.debug("SpellBridge: 无法施放法术 {} - 未找到对应的法术系统", spellId);
        return false;
    }

    @Nonnull
    public static List<IronsSpellsCompat.SpellEntry> getActiveSpells(@Nonnull ItemStack spellSource) {
        if (spellSource.isEmpty()) {
            return List.of();
        }
        StackCacheKey key = StackCacheKey.of(spellSource);
        synchronized (STACK_CACHE_LOCK) {
            List<IronsSpellsCompat.SpellEntry> cached = ACTIVE_SPELL_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        String system = getSpellSystem(spellSource);
        List<IronsSpellsCompat.SpellEntry> result = List.of();
        if ("irons_spellbooks".equals(system)) {
            result = List.copyOf(IronsSpellsCompat.getSpellEntries(spellSource));
        }
        synchronized (STACK_CACHE_LOCK) {
            ACTIVE_SPELL_CACHE.put(key, result);
        }
        return result;
    }

    @Nullable
    public static IronsSpellsCompat.SpellEntry getActiveSpell(@Nonnull ItemStack spellSource, int spellIndex) {
        List<IronsSpellsCompat.SpellEntry> spells = getActiveSpells(spellSource);
        if (spells.isEmpty()) {
            return null;
        }
        int safeIndex = Math.max(0, Math.min(spellIndex, spells.size() - 1));
        return spells.get(safeIndex);
    }

    public static boolean castSpellFromSourceIndex(@Nonnull Player player,
                                                   @Nonnull ItemStack spellSource,
                                                   int spellIndex,
                                                   @Nonnull CastingConduit conduit) {
        if (spellSource.isEmpty()) {
            return false;
        }
        IronsSpellsCompat.SpellEntry spell = getActiveSpell(spellSource, spellIndex);
        return spell != null && IronsSpellsCompat.castSpellEntry(player, spellSource, spell, conduit,
                "arsenalgraft:void_aspect");
    }

    public static void invalidateCaches() {
        synchronized (STACK_CACHE_LOCK) {
            FOCUS_CACHE.clear();
            SYSTEM_CACHE.clear();
            ACTIVE_SPELL_CACHE.clear();
        }
    }

    private static void cacheFocus(StackCacheKey key, boolean focus, @Nullable String system) {
        synchronized (STACK_CACHE_LOCK) {
            FOCUS_CACHE.put(key, focus);
            SYSTEM_CACHE.put(key, system);
        }
    }

    private static <T> Map<StackCacheKey, T> boundedCache() {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<StackCacheKey, T> eldest) {
                return size() > STACK_CACHE_LIMIT;
            }
        };
    }

    private record StackCacheKey(ResourceLocation itemId, Object components) {
        private static StackCacheKey of(ItemStack stack) {
            return new StackCacheKey(
                    BuiltInRegistries.ITEM.getKey(stack.getItem()),
                    stack.getComponents()
            );
        }
    }

    /**
     * 获取法术冷却时间（tick）
     */
    public static int getSpellCooldown(@Nonnull Player player,
                                        @Nonnull ResourceLocation spellId,
                                        @Nonnull CastingConduit conduit) {
        String namespace = spellId.getNamespace();

        int baseCooldown = 0;

        if (namespace.equals("irons_spellbooks") && ironsSpellsCompat != null) {
            baseCooldown = ironsSpellsCompat.getSpellCooldown(player, spellId);
        }

        // 应用导管的冷却修正
        return (int) (baseCooldown * conduit.getCooldownModifier());
    }

    /**
     * 获取法术魔力消耗
     */
    public static int getSpellManaCost(@Nonnull Player player,
                                        @Nonnull ResourceLocation spellId,
                                        @Nonnull CastingConduit conduit) {
        String namespace = spellId.getNamespace();

        int baseCost = 0;

        if (namespace.equals("irons_spellbooks") && ironsSpellsCompat != null) {
            baseCost = ironsSpellsCompat.getSpellManaCost(player, spellId);
        }

        // 应用导管的魔力修正
        return (int) (baseCost * conduit.getManaModifier());
    }
}
