package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** 虚相组件：背后悬浮法术书的施法导管。 */
public class VoidAspectComponent extends BaseComponent implements CastingConduit {

    public static final String TYPE = "void_aspect";
    public static final ResourceLocation DEFAULT_EQUIPMENT_SLOT =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "void_aspect");

    private String conduitId = "void_aspect_" + UUID.randomUUID();
    private int maxConcurrentCasts = 1;
    private float cooldownModifier = 1.0f;
    private float chantingSpeedModifier = 1.0f;
    private float manaModifier = 1.0f;
    private int activeBookIndex = 0;
    private int activeSpellIndex = 0;
    private final int[] spellIndexesBySlot = new int[InventoryComponent.MAX_SLOT_COUNT];
    private boolean legacySpellIndexPending = false;
    private transient int currentCastingCount = 0;

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    @Override
    @Nonnull
    public ConduitLocation getLocation() {
        return ConduitLocation.HAND;
    }

    @Override
    @Nonnull
    public String getConduitId() {
        return conduitId;
    }

    @Override
    public boolean canCastSpell(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return isActive()
                && currentCastingCount < maxConcurrentCasts
                && SpellBridge.canCastSpell(player, spellId, this);
    }

    @Override
    public boolean attemptCast(@Nonnull Player player, @Nullable ItemStack spellSource,
                               @Nonnull ResourceLocation spellId) {
        if (!canCastSpell(player, spellId)) {
            return false;
        }
        currentCastingCount++;
        try {
            boolean success = SpellBridge.castSpell(player, spellSource, spellId, this);
            if (!success) {
                currentCastingCount--;
            }
            return success;
        } catch (Exception | LinkageError e) {
            currentCastingCount--;
            return false;
        }
    }

    public boolean castSpellEntry(@Nonnull Player player, @Nonnull ItemStack bookStack,
                                  @Nonnull IronsSpellsCompat.SpellEntry spell) {
        if (!isActive() || currentCastingCount >= maxConcurrentCasts) {
            return false;
        }
        currentCastingCount++;
        try {
            boolean success = IronsSpellsCompat.castSpellEntry(player, bookStack, spell, this,
                    DEFAULT_EQUIPMENT_SLOT.toString());
            if (!success) {
                currentCastingCount--;
            }
            return success;
        } catch (Exception | LinkageError e) {
            currentCastingCount--;
            return false;
        }
    }

    public boolean castAdditionalSpellEntry(@Nonnull Player player, @Nonnull ItemStack bookStack,
                                            @Nonnull IronsSpellsCompat.SpellEntry spell) {
        if (!isActive() || currentCastingCount >= maxConcurrentCasts) {
            return false;
        }
        currentCastingCount++;
        try {
            boolean success = IronsSpellsCompat.castSpellEntryImmediate(player, bookStack, spell, this);
            if (!success) {
                currentCastingCount--;
            }
            return success;
        } catch (Exception | LinkageError e) {
            currentCastingCount--;
            return false;
        }
    }

    @Override
    public float getCooldownModifier() {
        return cooldownModifier;
    }

    @Override
    public float getChantingSpeedModifier() {
        return chantingSpeedModifier;
    }

    @Override
    public float getManaModifier() {
        return manaModifier;
    }

    @Override
    public boolean supportsMultiCast() {
        return maxConcurrentCasts > 1;
    }

    @Override
    public int getMaxConcurrentCasts() {
        return maxConcurrentCasts;
    }

    public void applyTemplateConfig(@Nonnull VoidAspectComponent template) {
        setMaxConcurrentCasts(template.maxConcurrentCasts);
        cooldownModifier = template.cooldownModifier;
        chantingSpeedModifier = template.chantingSpeedModifier;
        manaModifier = template.manaModifier;
    }

    @Override
    @Nonnull
    public List<ItemStack> getAvailableFocusItems(@Nonnull Player player) {
        List<ItemStack> items = new ArrayList<>();
        InstalledModification modification = findInstalledModification(player);
        if (modification == null) {
            return items;
        }
        InventoryComponent inventory = spellInventory(modification);
        if (inventory == null) {
            return items;
        }
        for (ItemStack stack : inventory.getItems()) {
            if (!stack.isEmpty() && SpellBridge.isSpellFocus(stack)) {
                items.add(stack);
            }
        }
        return items;
    }

    @Nonnull
    public static List<Integer> availableBookSlots(@Nonnull InventoryComponent inventory) {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inventory.getSlotCount(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && SpellBridge.isSpellFocus(stack)) {
                slots.add(i);
            }
        }
        return slots;
    }

    @Nonnull
    public ItemStack selectedBook(@Nonnull InventoryComponent inventory) {
        int slot = selectedBookSlot(inventory);
        return slot >= 0 ? inventory.getItem(slot) : ItemStack.EMPTY;
    }

    public int selectedBookSlot(@Nonnull InventoryComponent inventory) {
        List<Integer> slots = availableBookSlots(inventory);
        if (slots.isEmpty()) {
            clampSelection(0, 0);
            return -1;
        }
        int bookIndex = clamp(activeBookIndex, 0, slots.size() - 1);
        if (bookIndex != activeBookIndex) {
            activeBookIndex = bookIndex;
        }
        int slot = slots.get(bookIndex);
        int spellCount = SpellBridge.getActiveSpells(inventory.getItem(slot)).size();
        int spellIndex = spellCount <= 0 ? 0 : clamp(getSpellIndexForSlot(slot), 0, spellCount - 1);
        clampSelection(slots.size(), spellCount);
        setSpellIndexForSlot(slot, spellIndex);
        return slot;
    }

    public boolean changeBook(@Nullable InventoryComponent inventory, int delta) {
        if (inventory == null) {
            activeBookIndex = 0;
            activeSpellIndex = 0;
            return false;
        }
        List<Integer> slots = availableBookSlots(inventory);
        if (slots.isEmpty()) {
            clampSelection(0, 0);
            return false;
        }
        activeBookIndex = wrap(activeBookIndex + delta, slots.size());
        activeSpellIndex = getSpellIndexForSlot(slots.get(activeBookIndex));
        return true;
    }

    public boolean changeSpell(@Nullable InventoryComponent inventory, int delta) {
        if (inventory == null) {
            activeBookIndex = 0;
            activeSpellIndex = 0;
            return false;
        }
        int slot = selectedBookSlot(inventory);
        ItemStack stack = slot >= 0 ? inventory.getItem(slot) : ItemStack.EMPTY;
        int spellCount = SpellBridge.getActiveSpells(stack).size();
        if (spellCount <= 0) {
            activeSpellIndex = 0;
            return false;
        }
        changeSpellIndexForSlot(slot, delta, spellCount);
        return true;
    }

    public boolean selectBookSlot(@Nonnull InventoryComponent inventory, int inventorySlot) {
        List<Integer> slots = availableBookSlots(inventory);
        int ordinal = slots.indexOf(inventorySlot);
        if (ordinal < 0) {
            return false;
        }
        activeBookIndex = ordinal;
        activeSpellIndex = getSpellIndexForSlot(inventorySlot);
        selectedBookSlot(inventory);
        return true;
    }

    public boolean selectSpell(@Nonnull InventoryComponent inventory, int inventorySlot, int spellIndex) {
        if (!selectBookSlot(inventory, inventorySlot)) {
            return false;
        }
        List<IronsSpellsCompat.SpellEntry> spells = SpellBridge.getActiveSpells(inventory.getItem(inventorySlot));
        if (spells.isEmpty()) {
            clearSpellIndexForSlot(inventorySlot);
            return false;
        }
        setSpellIndexForSlot(inventorySlot, clamp(spellIndex, 0, spells.size() - 1));
        return true;
    }

    public boolean castSelectedSpell(@Nonnull Player player, @Nonnull InventoryComponent inventory) {
        int slot = selectedBookSlot(inventory);
        ItemStack book = slot >= 0 ? inventory.getItem(slot) : ItemStack.EMPTY;
        if (book.isEmpty()) {
            return false;
        }
        IronsSpellsCompat.SpellEntry entry = SpellBridge.getActiveSpell(book, getSpellIndexForSlot(slot));
        return entry != null && castSpellEntry(player, book, entry);
    }

    public boolean castSpellFromInventorySlot(@Nonnull Player player, @Nonnull InventoryComponent inventory,
                                              int inventorySlot, boolean additionalChannel) {
        if (inventorySlot < 0 || inventorySlot >= inventory.getSlotCount()) {
            return false;
        }
        ItemStack book = inventory.getItem(inventorySlot);
        List<IronsSpellsCompat.SpellEntry> spells = SpellBridge.getActiveSpells(book);
        if (spells.isEmpty()) {
            return false;
        }
        int spellIndex = clamp(getSpellIndexForSlot(inventorySlot), 0, spells.size() - 1);
        IronsSpellsCompat.SpellEntry spell = spells.get(spellIndex);
        return additionalChannel
                ? castAdditionalSpellEntry(player, book, spell)
                : castSpellEntry(player, book, spell);
    }

    public int castConcurrentSpells(@Nonnull Player player, @Nonnull InventoryComponent inventory,
                                    boolean immediate) {
        List<Integer> slots = availableBookSlots(inventory);
        if (slots.isEmpty()) {
            clampSelection(0, 0);
            return 0;
        }
        int selected = clamp(activeBookIndex, 0, slots.size() - 1);
        int limit = Math.max(1, maxConcurrentCasts);
        int castCount = 0;
        for (int slotOrdinal : castOrder(slots.size(), selected)) {
            if (castCount >= limit) {
                break;
            }
            int inventorySlot = slots.get(slotOrdinal);
            boolean additional = immediate || castCount > 0;
            if (castSpellFromInventorySlot(player, inventory, inventorySlot, additional)) {
                castCount++;
            }
        }
        return castCount;
    }

    public VoidAspectComponent setCooldownModifier(float modifier) {
        cooldownModifier = Math.max(0.1f, Math.min(2.0f, modifier));
        return this;
    }

    public VoidAspectComponent setChantingSpeedModifier(float modifier) {
        chantingSpeedModifier = Math.max(0.5f, Math.min(3.0f, modifier));
        return this;
    }

    public VoidAspectComponent setManaModifier(float modifier) {
        manaModifier = Math.max(0.1f, Math.min(2.0f, modifier));
        return this;
    }

    public VoidAspectComponent setMaxConcurrentCasts(int maxConcurrentCasts) {
        this.maxConcurrentCasts = Math.max(1, Math.min(3, maxConcurrentCasts));
        return this;
    }

    public int getActiveBookIndex() {
        return activeBookIndex;
    }

    public int getActiveSpellIndex() {
        return activeSpellIndex;
    }

    public void setActiveSpellIndex(int activeSpellIndex) {
        this.activeSpellIndex = Math.max(0, activeSpellIndex);
    }

    public void setActiveBookIndex(int activeBookIndex) {
        this.activeBookIndex = Math.max(0, activeBookIndex);
    }

    public int getSpellIndexForSlot(int bookSlot) {
        if (!validBookSlot(bookSlot)) {
            return Math.max(0, activeSpellIndex);
        }
        if (legacySpellIndexPending) {
            spellIndexesBySlot[bookSlot] = Math.max(0, activeSpellIndex);
            legacySpellIndexPending = false;
        }
        return Math.max(0, spellIndexesBySlot[bookSlot]);
    }

    public void setSpellIndexForSlot(int bookSlot, int spellIndex) {
        int clamped = Math.max(0, spellIndex);
        if (validBookSlot(bookSlot)) {
            spellIndexesBySlot[bookSlot] = clamped;
        }
        activeSpellIndex = clamped;
    }

    public int changeSpellIndexForSlot(int bookSlot, int delta, int spellCount) {
        int next = spellCount <= 0 ? 0 : wrap(getSpellIndexForSlot(bookSlot) + delta, spellCount);
        setSpellIndexForSlot(bookSlot, next);
        return next;
    }

    public void clearSpellIndexForSlot(int bookSlot) {
        if (validBookSlot(bookSlot)) {
            spellIndexesBySlot[bookSlot] = 0;
        }
        activeSpellIndex = 0;
    }

    public void clampSelection(int bookCount, int spellCount) {
        activeBookIndex = Math.max(0, Math.min(activeBookIndex, Math.max(0, bookCount - 1)));
        activeSpellIndex = Math.max(0, Math.min(activeSpellIndex, Math.max(0, spellCount - 1)));
    }

    @Override
    public void tick(@Nonnull Player player) {
        currentCastingCount = 0;
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putString("ConduitId", conduitId);
        tag.putInt("MaxConcurrentCasts", maxConcurrentCasts);
        tag.putFloat("CooldownModifier", cooldownModifier);
        tag.putFloat("ChantingSpeedModifier", chantingSpeedModifier);
        tag.putFloat("ManaModifier", manaModifier);
        tag.putInt("ActiveBookIndex", activeBookIndex);
        tag.putInt("ActiveSpellIndex", activeSpellIndex);
        tag.putIntArray("SpellIndexesBySlot", spellIndexesBySlot);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.contains("ConduitId")) {
            conduitId = tag.getString("ConduitId");
        }
        setMaxConcurrentCasts(tag.getInt("MaxConcurrentCasts"));
        setCooldownModifier(tag.contains("CooldownModifier") ? tag.getFloat("CooldownModifier") : 1.0f);
        setChantingSpeedModifier(tag.contains("ChantingSpeedModifier") ? tag.getFloat("ChantingSpeedModifier") : 1.0f);
        setManaModifier(tag.contains("ManaModifier") ? tag.getFloat("ManaModifier") : 1.0f);
        activeBookIndex = Math.max(0, tag.getInt("ActiveBookIndex"));
        activeSpellIndex = Math.max(0, tag.getInt("ActiveSpellIndex"));
        Arrays.fill(spellIndexesBySlot, 0);
        if (tag.contains("SpellIndexesBySlot")) {
            int[] saved = tag.getIntArray("SpellIndexesBySlot");
            for (int i = 0; i < Math.min(saved.length, spellIndexesBySlot.length); i++) {
                spellIndexesBySlot[i] = Math.max(0, saved[i]);
            }
            legacySpellIndexPending = false;
        } else {
            legacySpellIndexPending = activeSpellIndex > 0;
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        VoidAspectComponent copy = new VoidAspectComponent();
        copy.active = active;
        copy.maxConcurrentCasts = maxConcurrentCasts;
        copy.cooldownModifier = cooldownModifier;
        copy.chantingSpeedModifier = chantingSpeedModifier;
        copy.manaModifier = manaModifier;
        copy.activeBookIndex = activeBookIndex;
        copy.activeSpellIndex = activeSpellIndex;
        copy.legacySpellIndexPending = legacySpellIndexPending;
        System.arraycopy(spellIndexesBySlot, 0, copy.spellIndexesBySlot, 0, spellIndexesBySlot.length);
        return copy;
    }

    @Nullable
    private InstalledModification findInstalledModification(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification modification : data.getAllModifications()) {
            if (!modification.isActive()) {
                continue;
            }
            if (modification.getComponent(TYPE) == this) {
                return modification;
            }
        }
        return null;
    }

    @Nullable
    public static InventoryComponent spellInventory(@Nonnull InstalledModification modification) {
        if (modification.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory) {
            return inventory;
        }
        return null;
    }

    private static List<Integer> castOrder(int size, int selected) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingInt(i -> i == selected ? -1 : Math.floorMod(i - selected, size)));
        return order;
    }

    private static int wrap(int value, int size) {
        if (size <= 0) {
            return 0;
        }
        int wrapped = value % size;
        return wrapped < 0 ? wrapped + size : wrapped;
    }

    private static boolean validBookSlot(int slot) {
        return slot >= 0 && slot < InventoryComponent.MAX_SLOT_COUNT;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
