package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.lang.reflect.Method;
import java.util.List;

@OnlyIn(Dist.CLIENT)
final class VoidAspectPreviewItems {

    private static final ResourceLocation[] BOOKS = {
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "copper_spell_book"),
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "iron_spell_book"),
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "spell_book")
    };

    private static final ResourceLocation[] PREVIEW_SPELLS = {
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "firebolt"),
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "magic_missile"),
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "magic_arrow")
    };

    private VoidAspectPreviewItems() {
    }

    static ItemStack spellBook() {
        return spellBook(0);
    }

    static ItemStack spellBook(int variant) {
        if (!SpellBridge.isIronsSpellsAvailable()) {
            ArsenalGraft.LOGGER.error("[VoidAspect] Iron's Spells 未加载，无法生成真实虚相预览法术书");
            return ItemStack.EMPTY;
        }
        for (int i = 0; i < BOOKS.length; i++) {
            ResourceLocation id = BOOKS[Math.floorMod(variant + i, BOOKS.length)];
            if (BuiltInRegistries.ITEM.containsKey(id)) {
                ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
                if (fillIronsSpells(stack, variant)) {
                    return stack;
                }
            }
        }
        ArsenalGraft.LOGGER.error("[VoidAspect] 未找到可用的 Iron's Spells 法术书物品");
        return ItemStack.EMPTY;
    }

    private static boolean fillIronsSpells(ItemStack stack, int variant) {
        try {
            Class<?> containerClass = Class.forName("io.redspace.ironsspellbooks.api.spells.ISpellContainer");
            Class<?> mutableClass = Class.forName("io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable");
            Class<?> spellRegistryClass = Class.forName("io.redspace.ironsspellbooks.api.registry.SpellRegistry");
            Class<?> abstractSpellClass = Class.forName("io.redspace.ironsspellbooks.api.spells.AbstractSpell");

            Object container = containerClass.getMethod("getOrCreate", ItemStack.class).invoke(null, stack);
            Object mutable = containerClass.getMethod("mutableCopy").invoke(container);
            mutableClass.getMethod("setMaxSpellCount", int.class).invoke(mutable, PREVIEW_SPELLS.length);

            Method getSpell = spellRegistryClass.getMethod("getSpell", ResourceLocation.class);
            Method addSpell = mutableClass.getMethod("addSpell", abstractSpellClass, int.class, boolean.class);
            int added = 0;
            for (int i = 0; i < PREVIEW_SPELLS.length; i++) {
                ResourceLocation spellId = PREVIEW_SPELLS[Math.floorMod(variant + i, PREVIEW_SPELLS.length)];
                Object spell = getSpell.invoke(null, spellId);
                if (spell != null && (boolean) addSpell.invoke(mutable, spell, 1, false)) {
                    added++;
                }
            }
            if (added == 0) {
                ArsenalGraft.LOGGER.error("[VoidAspect] Iron's Spells 法术注册表可用，但预览法术 {} 均未找到",
                        List.of(PREVIEW_SPELLS));
                return false;
            }

            Object immutable = mutableClass.getMethod("toImmutable").invoke(mutable);
            containerClass.getMethod("set", ItemStack.class, containerClass).invoke(null, stack, immutable);
            boolean valid = SpellBridge.isSpellFocus(stack) && !SpellBridge.getActiveSpells(stack).isEmpty();
            if (!valid) {
                ArsenalGraft.LOGGER.error("[VoidAspect] 已写入 Iron's 法术容器，但兼容层未识别为有效法术书");
            }
            return valid;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ArsenalGraft.LOGGER.error("[VoidAspect] 构造 Iron's Spells 预览法术书失败: {}", e.toString());
            return false;
        }
    }
}
