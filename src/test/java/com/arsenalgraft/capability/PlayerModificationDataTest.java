package com.arsenalgraft.capability;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.component.impl.ActiveSkillComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerModificationDataTest {

    @Test
    void quickSkillSlotsKeepSlotZeroCompatibilityAndRoundTrip() {
        PlayerModificationData data = new PlayerModificationData();
        data.setSelectedSpellFocus("art:slot0");
        data.setQuickSkillSlot(1, "active:slot1");
        data.setQuickSkillSlot(2, "active:slot2");
        data.setQuickSkillSlot(3, "active:slot3");
        assertEquals(java.util.List.of("art:slot0", "active:slot1", "active:slot2", "active:slot3"), data.getQuickSkillSlots());
        assertEquals(2, data.findQuickSkillSlot("active:slot2"));
        var restored = new PlayerModificationData();
        restored.deserializeNBT(McBootstrap.provider(), data.serializeNBT(McBootstrap.provider()));
        assertEquals(data.getQuickSkillSlots(), restored.getQuickSkillSlots());
    }

    @Test
    void oldSaveBackfillsOnlyMissingActiveSkillComponent() throws Exception {
        ResourceLocation id = id("legacy_active_skill");
        var template = ModificationTemplate.builder(id).slotType(SlotType.INTERNAL)
                .addComponent(new InventoryComponent(1, SlotType.INTERNAL))
                .addComponent(new ActiveSkillComponent()).build();
        templates().put(id, template);
        var data = new PlayerModificationData();
        var installed = data.installModification(template);
        var saved = data.serializeNBT(McBootstrap.provider());
        var components = saved.getList("InstalledModifications", Tag.TAG_COMPOUND).getCompound(0)
                .getList("Components", Tag.TAG_COMPOUND);
        for (int i = components.size() - 1; i >= 0; i--) if (components.getCompound(i).getString("Type").equals(ActiveSkillComponent.TYPE)) components.remove(i);
        var restored = new PlayerModificationData();
        restored.deserializeNBT(McBootstrap.provider(), saved);
        assertTrue(restored.getModification(installed.getSlotId()).getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent);
        assertTrue(restored.getModification(installed.getSlotId()).getComponent(InventoryComponent.TYPE) instanceof InventoryComponent);
    }

    @AfterEach
    void cleanRegistry() throws Exception {
        templates().clear();
    }

    @Test
    void trackingIncludesVisibleWeaponsAndAssimilationWithoutPrivateInventoryOrReceipts() throws Exception {
        var provider = McBootstrap.provider();
        var pack = ModificationTemplate.builder(id("private_pack")).slotType(SlotType.INTERNAL)
                .addComponent(new InventoryComponent()).build();
        var arm = ModificationTemplate.builder(id("visible_arm")).slotType(SlotType.HAND)
                .addComponent(new InventoryComponent(2, SlotType.HAND, com.arsenalgraft.api.SlotFilter.WEAPON)).build();
        templates().put(pack.getId(), pack);
        templates().put(arm.getId(), arm);
        var data = new PlayerModificationData();
        var backpack = data.installModification(pack);
        backpack.setAssimilated(true);
        var inventory = (InventoryComponent) backpack.getComponent(InventoryComponent.TYPE);
        assertTrue(inventory.setItem(0, new ItemStack(Items.DIAMOND)));
        var weapon = data.installModification(arm);
        var rack = (InventoryComponent) weapon.getComponent(InventoryComponent.TYPE);
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(12);
        ItemStack expected = sword.copy();
        var container = net.minecraft.core.component.DataComponents.CONTAINER;
        sword.set(container, net.minecraft.world.item.component.ItemContainerContents.fromItems(
                java.util.List.of(new ItemStack(Items.EMERALD))));
        assertTrue(rack.setItem(1, sword));
        var bookTemplate = ModificationTemplate.builder(id("tracked_books")).slotType(SlotType.HEAD)
                .addComponent(new VoidAspectComponent()).addComponent(new InventoryComponent()).build();
        templates().put(bookTemplate.getId(), bookTemplate);
        var books = data.installModification(bookTemplate);
        var aspect = (VoidAspectComponent) books.getComponent(VoidAspectComponent.TYPE);
        aspect.setActiveBookIndex(1);
        aspect.setSpellIndexForSlot(2, 3);
        var stored = new InstalledModification(pack);
        data.storeManufactured(stored);
        data.completeOrder(UUID.randomUUID());

        var tag = data.serializeForTracking(provider);
        assertEquals(java.util.Set.of("InstalledModifications"), tag.getAllKeys());
        var remote = new PlayerModificationData();
        remote.deserializeNBT(provider, tag);
        assertNull(remote.getOwnedModification(stored.getSlotId()));
        assertTrue(remote.getModification(backpack.getSlotId()).isAssimilated());
        assertNull(remote.getModification(backpack.getSlotId()).getComponent(InventoryComponent.TYPE));
        var visible = (InventoryComponent) remote.getModification(weapon.getSlotId()).getComponent(InventoryComponent.TYPE);
        assertTrue(ItemStack.matches(expected, visible.getItem(1)));
        assertTrue(rack.getItem(1).has(container));
        var remoteAspect = (VoidAspectComponent) remote.getModification(books.getSlotId()).getComponent(VoidAspectComponent.TYPE);
        assertEquals(1, remoteAspect.getActiveBookIndex());
        assertEquals(3, remoteAspect.getSpellIndexForSlot(2));
        assertTrue(inventory.getItem(0).is(Items.DIAMOND));
    }

    @Test
    void trackingIncludesActiveComponentlessCounterGraftsForRemoteVisuals() throws Exception {
        var provider = McBootstrap.provider();
        ResourceLocation clampId = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "counter_shatter_clamp");
        ResourceLocation needleId = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "counter_clot_needle");
        var clampTemplate = ModificationTemplate.builder(clampId).slotType(SlotType.BACK).build();
        var needleTemplate = ModificationTemplate.builder(needleId).slotType(SlotType.HAND).build();
        templates().put(clampId, clampTemplate);
        templates().put(needleId, needleTemplate);

        var data = new PlayerModificationData();
        var active = data.installModification(clampTemplate);
        var inactive = data.installModification(needleTemplate);
        inactive.setActive(false);

        var tag = data.serializeForTracking(provider);
        var remote = new PlayerModificationData();
        remote.deserializeNBT(provider, tag);

        var tracked = remote.getModification(active.getSlotId());
        assertTrue(tracked != null, "Active componentless counter graft must be synced to remote trackers");
        assertEquals(clampId, tracked.getTemplateId());
        assertTrue(tracked.isActive());
        assertTrue(tracked.getComponents().isEmpty());
        assertNull(remote.getModification(inactive.getSlotId()),
                "Inactive componentless unassimilated graft must not be tracked");
    }

    @Test
    void serializeDeserializeRoundTripsModificationsInventoryAndHost() throws Exception {
        // 聚合层 serializeNBT→deserializeNBT 是同步给客户端的载荷，属于序列化 bug 反复区。
        // 验证：已安装改造、组件物品、宿主和槽位索引在往返后保持一致。
        McBootstrap.ensureBootstrap();
        HolderLookup.Provider provider = McBootstrap.provider();

        ResourceLocation templateId = id("round_trip_template");
        ModificationTemplate template = ModificationTemplate.builder(templateId)
                .slotType(SlotType.HAND)
                .addComponent(new InventoryComponent(2, SlotType.HAND))
                .build();
        templates().put(templateId, template);

        PlayerModificationData original = new PlayerModificationData();
        var installed = original.installModification(template);
        var inventory = (InventoryComponent) installed.getComponent(InventoryComponent.TYPE);
        assertTrue(inventory.setItem(0, new ItemStack(Items.SHIELD)));
        original.setSelectedBodyHostType(BodyHostType.MAGIC_GOLEM);

        CompoundTag tag = original.serializeNBT(provider);
        PlayerModificationData restored = new PlayerModificationData();
        restored.deserializeNBT(provider, tag);

        assertEquals(1, restored.getAllModifications().size());
        assertEquals(BodyHostType.MAGIC_GOLEM, restored.getSelectedBodyHostType());
        assertEquals(BodyHostType.MAGIC_GOLEM, restored.selectedBodyHostProfile().type());
        assertEquals(1, restored.getModificationsBySlotType(SlotType.HAND).size());
        InstalledModification restoredMod = restored.getModificationsBySlotType(SlotType.HAND).get(0);
        assertEquals(templateId, restoredMod.getTemplateId());
        assertEquals(SlotType.HAND, restoredMod.getSlotType());
        var restoredInventory = (InventoryComponent) restoredMod.getComponent(InventoryComponent.TYPE);
        assertEquals(2, restoredInventory.getSlotCount());
        assertTrue(restoredInventory.getItem(0).is(Items.SHIELD));
        assertTrue(restoredInventory.getItem(1).isEmpty());

        UUID persistentReceipt = UUID.randomUUID();
        original.completeOrder(persistentReceipt);
        UUID firstRequest = UUID.randomUUID();
        original.completeRequestOrder(firstRequest);
        UUID lastRequest = firstRequest;
        for (int i = 0; i < 600; i++) {
            lastRequest = UUID.randomUUID();
            original.completeRequestOrder(lastRequest);
        }
        assertFalse(original.orderCompleted(firstRequest));
        assertTrue(original.orderCompleted(lastRequest));
        assertTrue(original.orderCompleted(persistentReceipt));

        CompoundTag orderTag = original.serializeNBT(provider);
        assertEquals(1, orderTag.getList("CompletedOrders", Tag.TAG_INT_ARRAY).size());
        PlayerModificationData afterReload = new PlayerModificationData();
        afterReload.deserializeNBT(provider, orderTag);
        assertTrue(afterReload.orderCompleted(persistentReceipt));
        assertFalse(afterReload.orderCompleted(lastRequest));
    }

    @Test
    void retiredSkillDataDoesNotDiscardInstalledInventory() throws Exception {
        var provider = McBootstrap.provider();
        var template = ModificationTemplate.builder(id("legacy_inventory"))
                .slotType(SlotType.HAND)
                .addComponent(new InventoryComponent(1, SlotType.HAND))
                .build();
        templates().put(template.getId(), template);
        var original = new PlayerModificationData();
        var installed = original.installModification(template);
        var inventory = (InventoryComponent) installed.getComponent(InventoryComponent.TYPE);
        assertTrue(inventory.setItem(0, new ItemStack(Items.SHIELD)));
        CompoundTag saved = original.serializeNBT(provider);
        ListTag loadout = new ListTag();
        loadout.add(StringTag.valueOf("arsenalgraft:shield"));
        saved.put("SkillLoadout", loadout);
        CompoundTag skill = new CompoundTag();
        skill.putString("Type", "skill");
        CompoundTag skillData = new CompoundTag();
        skillData.put("skills", loadout.copy());
        CompoundTag cooldowns = new CompoundTag();
        cooldowns.putInt("arsenalgraft:shield", 40);
        skillData.put("cooldowns", cooldowns);
        skill.put("Data", skillData);
        saved.getList("InstalledModifications", Tag.TAG_COMPOUND).getCompound(0)
                .getList("Components", Tag.TAG_COMPOUND).add(skill);

        var restored = new PlayerModificationData();
        restored.deserializeNBT(provider, saved);

        assertEquals(1, restored.getInstalledCount());
        var restoredMod = restored.getModification(installed.getSlotId());
        assertNull(restoredMod.getComponent("skill"));
        assertTrue(((InventoryComponent) restoredMod.getComponent(InventoryComponent.TYPE))
                .getItem(0).is(Items.SHIELD));
        CompoundTag rewritten = restored.serializeNBT(provider);
        assertFalse(rewritten.contains("SkillLoadout"));
        assertEquals(1, rewritten.getList("InstalledModifications", Tag.TAG_COMPOUND).getCompound(0)
                .getList("Components", Tag.TAG_COMPOUND).size());
    }

    @Test
    void clearAllModificationsClearsIndexesAndKeepsSelectedHost() {
        PlayerModificationData data = new PlayerModificationData();
        data.installModification(ModificationTemplate.builder(id("clear_template"))
                .slotType(SlotType.HAND).build());
        data.setSelectedBodyHostType(BodyHostType.MECHANICAL_AUTOMATON);

        data.clearAllModifications(null);

        assertEquals(0, data.getInstalledCount());
        assertTrue(data.getModificationsBySlotType(SlotType.HAND).isEmpty());
        assertEquals(BodyHostType.MECHANICAL_AUTOMATON, data.getSelectedBodyHostType());
    }

    @Test
    void invalidSelectedBodyHostFallsBackToPlayerBody() {
        PlayerModificationData data = new PlayerModificationData();
        CompoundTag tag = new CompoundTag();
        tag.putString("SelectedBodyHost", "missing_host");

        data.deserializeNBT(McBootstrap.provider(), tag);

        assertEquals(BodyHostType.PLAYER_BODY, data.getSelectedBodyHostType());
    }

    @Test
    void clearAllModificationsContinuesWhenUninstallFails() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger uninstallCalls = new AtomicInteger();
        ModificationTemplate template = ModificationTemplate.builder(id("broken_uninstall"))
                .addComponent(new ThrowingUninstallComponent())
                .addComponent(new CountingUninstallComponent(uninstallCalls))
                .build();
        data.installModification(template);

        data.clearAllModifications(null);

        assertEquals(0, data.getInstalledCount());
        assertEquals(1, uninstallCalls.get());
    }

    @Test
    void installedModificationRefreshesTemplateAfterRegistryChanges() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation templateId = id("volatile_template");
        ModificationTemplate template = ModificationTemplate.builder(templateId).build();
        templates().put(templateId, template);

        InstalledModification installed = data.installModification(template);

        assertSame(template, installed.getTemplate());
        templates().clear();
        assertNull(installed.getTemplate());
    }

    @Test
    void removeUnavailableModificationsRebuildsIndexesForChangedTemplates() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation templateId = id("moved_template");
        ModificationTemplate handTemplate = ModificationTemplate.builder(templateId)
                .slotType(SlotType.HAND)
                .build();
        templates().put(templateId, handTemplate);
        data.installModification(handTemplate);

        ModificationTemplate backTemplate = ModificationTemplate.builder(templateId)
                .slotType(SlotType.BACK)
                .build();
        templates().put(templateId, backTemplate);

        assertEquals(0, data.removeUnavailableModifications(null));
        assertEquals(0, data.getModificationsBySlotType(SlotType.HAND).size());
        assertEquals(1, data.getModificationsBySlotType(SlotType.BACK).size());
    }

    @Test
    void removeUnavailableModificationsDropsOrphans() {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation missingTemplate = id("missing_template");

        data.installModification(ModificationTemplate.builder(missingTemplate).build());

        assertEquals(1, data.removeUnavailableModifications(null));
        assertEquals(0, data.getInstalledCount());
    }

    @Test
    void removeUnavailableModificationsKeepsAvailableComponents() throws Exception {
        PlayerModificationData data = new PlayerModificationData();
        ResourceLocation liveTemplateId = id("live_template");
        ModificationTemplate liveTemplate = ModificationTemplate.builder(liveTemplateId)
                .addComponent(new InventoryComponent(1, SlotType.HAND))
                .build();
        templates().put(liveTemplateId, liveTemplate);

        var installed = data.installModification(liveTemplate);
        data.installModification(ModificationTemplate.builder(id("missing_template")).build());

        assertEquals(1, data.removeUnavailableModifications(null));
        assertEquals(1, data.getInstalledCount());
        assertSame(installed, data.getModification(installed.getSlotId()));
        assertEquals(1, ((InventoryComponent) installed.getComponent(InventoryComponent.TYPE)).getSlotCount());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    private static final class ThrowingUninstallComponent extends BaseComponent {
        private static final String TYPE = "throwing_uninstall";

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public void onUninstall(Player player) {
            throw new IllegalStateException("uninstall failed");
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingUninstallComponent();
        }
    }

    private static final class CountingUninstallComponent extends BaseComponent {
        private static final String TYPE = "counting_uninstall";
        private final AtomicInteger calls;

        private CountingUninstallComponent(AtomicInteger calls) {
            this.calls = calls;
        }

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public void onUninstall(Player player) {
            calls.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new CountingUninstallComponent(calls);
        }
    }

    @Test
    void upgradingStoredModificationNeverRefreshesPlayerAttributes() {
        var template = ModificationTemplate.builder(id("stored_upgrade_guard"))
                .slotType(SlotType.BACK)
                .build();
        ModificationRegistry.registerTemplate(template);
        try {
            var data = new PlayerModificationData();
            var storedCalls = new AtomicInteger();
            var storedMod = new InstalledModification(template) {
                @Override
                public void refreshLevelAttributes(@org.jetbrains.annotations.Nullable Player player) {
                    storedCalls.incrementAndGet();
                }
            };
            data.storeManufactured(storedMod);
            data.finishUpgrade(null, storedMod, 2);
            assertEquals(2, storedMod.getLevel());
            assertEquals(0, storedCalls.get(), "Stored modification upgrade must never apply attributes to the player");

            var installedCalls = new AtomicInteger();
            var installedMod = new InstalledModification(template) {
                @Override
                public void refreshLevelAttributes(@org.jetbrains.annotations.Nullable Player player) {
                    installedCalls.incrementAndGet();
                }
            };
            org.junit.jupiter.api.Assertions.assertNotNull(data.installExisting(installedMod));
            data.finishUpgrade(null, installedMod, 3);
            assertEquals(3, installedMod.getLevel());
            assertEquals(1, installedCalls.get(), "Installed modification upgrade must refresh player attributes");
        } finally {
            ModificationRegistry.unregisterTemplate(template.getId());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<ResourceLocation, ModificationTemplate> templates() throws Exception {
        Field field = ModificationRegistry.class.getDeclaredField("TEMPLATES");
        field.setAccessible(true);
        return (Map<ResourceLocation, ModificationTemplate>) field.get(null);
    }
}
