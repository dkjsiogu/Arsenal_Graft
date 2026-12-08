package com.arsenalgraft.integration.spell;

import com.arsenalgraft.integration.spell.IronsSpellsCompat.SpellEntry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Iron's Spells 法术容器与法术槽读取工具。
 *
 * <p>按多版本兼容顺序依次尝试 {@code getActiveSpells}、{@code getAllSpells} 与下标遍历，
 * 并补齐法术等级及学派 ID 回退逻辑。</p>
 */
final class IronsSpellbookAccess {

    private static final Logger LOGGER = LoggerFactory.getLogger(IronsSpellsCompat.class);

    private IronsSpellbookAccess() {}

    static boolean isSpellFocus(@Nonnull ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        try {
            Class<?> containerClass = IronsSpellApi.spellContainerClass();
            Boolean isContainer = IronsSpellApi.isSpellContainer(containerClass, stack);
            if (isContainer != null) {
                return isContainer;
            }
            return IronsSpellApi.getSpellContainer(containerClass, stack) != null;
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 施法物品失败: {}", e.getMessage());
            return false;
        }
    }

    @Nullable
    static SpellEntry getSpellEntry(@Nonnull ItemStack stack, int index) {
        List<SpellEntry> entries = getSpellEntries(stack);
        if (entries.isEmpty()) {
            return null;
        }
        int safeIndex = Math.max(0, Math.min(index, entries.size() - 1));
        return entries.get(safeIndex);
    }

    @Nonnull
    static List<SpellEntry> getSpellEntries(@Nonnull ItemStack stack) {
        List<SpellEntry> entries = new ArrayList<>();
        if (stack.isEmpty() || !IronsSpellApi.STATIC_API_AVAILABLE) {
            return entries;
        }
        try {
            Object container = IronsSpellApi.getSpellContainer(IronsSpellApi.spellContainerClass(), stack);
            if (container == null) {
                return entries;
            }

            Object activeSpells = IronsSpellApi.invokeNoArg(container, "getActiveSpells");
            if (activeSpells instanceof Iterable<?> iterable) {
                for (Object spellSlot : iterable) {
                    SpellEntry entry = spellEntryFromSlot(spellSlot);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }
            if (activeSpells != null && activeSpells.getClass().isArray()) {
                int length = Array.getLength(activeSpells);
                for (int i = 0; i < length; i++) {
                    SpellEntry entry = spellEntryFromSlot(Array.get(activeSpells, i));
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }

            Object spellSlots = IronsSpellApi.invokeNoArg(container, "getAllSpells");
            if (spellSlots instanceof Iterable<?> iterable) {
                for (Object spellSlot : iterable) {
                    SpellEntry entry = spellEntryFromSlot(spellSlot);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }

            Method getSpellAtIndex = IronsSpellApi.findMethod(container.getClass(), "getSpellAtIndex", int.class);
            if (getSpellAtIndex != null) {
                for (int i = 0; i < 64; i++) {
                    Object slot = getSpellAtIndex.invoke(container, i);
                    SpellEntry entry = spellEntryFromSlot(slot);
                    if (entry != null) {
                        entries.add(entry);
                    } else if (i > 8 && entries.isEmpty()) {
                        break;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("读取 Iron's Spells 法术容器失败: {}", e.getMessage());
        }
        return entries;
    }

    static int getSpellLevelFromItem(ItemStack stack, Object spell) {
        try {
            Class<?> containerClass = IronsSpellApi.spellContainerClass();
            Object container = IronsSpellApi.getSpellContainer(containerClass, stack);
            if (container != null) {
                int index = IronsSpellApi.getSpellIndex(containerClass, container, spell);
                if (index >= 0) {
                    Object spellData = IronsSpellApi.getSpellAtIndex(containerClass, container, index);
                    if (spellData != null) {
                        return IronsSpellApi.getSpellLevel(spellData);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("获取法术等级失败: {}", e.getMessage());
        }
        return 1;
    }

    @Nullable
    private static SpellEntry spellEntryFromSlot(@Nullable Object spellSlot) {
        if (spellSlot == null) {
            return null;
        }
        try {
            Object spell = IronsSpellApi.firstNonNull(
                    IronsSpellApi.invokeNoArg(spellSlot, "getSpell"),
                    IronsSpellApi.invokeNoArg(spellSlot, "spell"));
            if (spell == null) {
                Object data = IronsSpellApi.invokeNoArg(spellSlot, "getSpellData");
                if (data != null) {
                    spell = IronsSpellApi.firstNonNull(
                            IronsSpellApi.invokeNoArg(data, "getSpell"),
                            IronsSpellApi.invokeNoArg(data, "spell"));
                    spellSlot = data;
                }
            }
            if (spell == null) {
                return null;
            }
            int level = Math.max(1, IronsSpellApi.intValue(IronsSpellApi.firstNonNull(
                    IronsSpellApi.invokeNoArg(spellSlot, "getLevel"),
                    IronsSpellApi.invokeNoArg(spellSlot, "level")), 1));
            ResourceLocation spellId = IronsSpellApi.readResourceLocation(spell, "getSpellId", "getId", "getRegistryName");
            if (spellId == null) {
                spellId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "unknown");
            }
            return new SpellEntry(spell, spellId, level, readSchoolId(spell));
        } catch (Exception e) {
            LOGGER.debug("解析 Iron's Spells 法术槽失败: {}", e.getMessage());
            return null;
        }
    }

    @Nullable
    private static ResourceLocation readSchoolId(Object spell) {
        Object school = IronsSpellApi.readSchoolObject(spell);
        if (school == null) {
            return null;
        }
        ResourceLocation id = IronsSpellApi.readResourceLocation(school, "getId", "id");
        if (id != null) {
            return id;
        }
        if (school instanceof Enum<?> enumValue) {
            return ResourceLocation.fromNamespaceAndPath("irons_spellbooks", enumValue.name().toLowerCase());
        }
        return null;
    }
}
