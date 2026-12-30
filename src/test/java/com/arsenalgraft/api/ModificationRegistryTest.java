package com.arsenalgraft.api;

import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModificationRegistryTest {
    private final List<ResourceLocation> registered = new ArrayList<>();

    @AfterEach
    void unregisterFixtures() {
        registered.forEach(ModificationRegistry::unregisterTemplate);
    }

    @Test
    void legalExpansionRemovalCommitsBeforeClearingEffects() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger cleanup = new AtomicInteger();
        InstalledModification expansion = expansion(data, cleanup, "legal_expansion");
        installArms(data, 3);
        assertEquals(10, data.effectiveSlotCapacity(SlotType.HAND));

        assertTrue(ModificationRegistry.removeInstalledModification(null, data, expansion));

        assertEquals(1, cleanup.get());
        assertEquals(6, data.effectiveSlotCapacity(SlotType.HAND));
        assertEquals(3, data.slotUsage(SlotType.HAND));
        assertNull(data.getModification(expansion.getSlotId()));
    }

    @Test
    void overCapacityRemovalPreservesInstanceAndEffects() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger cleanup = new AtomicInteger();
        InstalledModification expansion = expansion(data, cleanup, "blocked_expansion");
        installArms(data, 7);

        assertFalse(ModificationRegistry.removeInstalledModification(null, data, expansion));

        assertEquals(0, cleanup.get());
        assertNotNull(data.getModification(expansion.getSlotId()));
        assertTrue(expansion.isActive());
        assertEquals(10, data.effectiveSlotCapacity(SlotType.HAND));
    }

    @Test
    void removalKeepsOtherCapacityGrantsAndRejectsUnknownSlot() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger cleanup = new AtomicInteger();
        InstalledModification first = expansion(data, cleanup, "first_expansion");
        InstalledModification second = expansion(data, cleanup, "second_expansion");
        installArms(data, 7);

        assertTrue(ModificationRegistry.removeInstalledModification(null, data, first));
        assertFalse(ModificationRegistry.removeInstalledModification(null, data, second));
        assertFalse(data.canUninstallModification(UUID.randomUUID()));
        assertEquals(1, cleanup.get());
    }

    private InstalledModification expansion(PlayerModificationData data, AtomicInteger cleanup, String name) {
        ModificationTemplate template = ModificationTemplate.builder(id(name)).slotType(SlotType.CHEST)
                .expandsSlot(SlotType.HAND, 4).addComponent(new CleanupComponent(cleanup)).build();
        ModificationRegistry.registerTemplate(template);
        registered.add(template.getId());
        return data.installModification(template);
    }

    private void installArms(PlayerModificationData data, int count) {
        ModificationTemplate arm = ModificationTemplate.builder(id("capacity_arm"))
                .slotType(SlotType.HAND).maxInstallCount(12).build();
        ModificationRegistry.registerTemplate(arm);
        registered.add(arm.getId());
        for (int i = 0; i < count; i++) {
            assertNotNull(data.installModification(arm));
        }
    }

    private static final class CleanupComponent extends BaseComponent {
        private final AtomicInteger calls;
        private CleanupComponent(AtomicInteger calls) { this.calls = calls; }
        @Override public String getComponentType() { return "review_cleanup"; }
        @Override public void onUninstall(Player player) { calls.incrementAndGet(); }
        @Override public IModificationComponent copy() { return new CleanupComponent(calls); }
    }

    @Test
    void applyInstalledModificationRollsBackWhenInstallFails() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger uninstallCalls = new AtomicInteger();
        ModificationTemplate template = ModificationTemplate.builder(id("broken_install"))
                .addComponent(new ThrowingInstallComponent(uninstallCalls))
                .build();
        InstalledModification installed = data.installModification(template);

        assertFalse(ModificationRegistry.applyInstalledModification(data, installed, null));

        assertEquals(0, data.getInstalledCount());
        assertEquals(1, uninstallCalls.get());
    }

    @Test
    void uninstallClearsQuickSkillSlotReferences() {
        PlayerModificationData data = new PlayerModificationData();
        ModificationTemplate template = ModificationTemplate.builder(id("quick_skill_organ"))
                .slotType(SlotType.BACK)
                .build();
        InstalledModification installed = data.installModification(template);
        assertNotNull(installed);
        String activeKey = "active:" + installed.getSlotId();
        String artKey = "art:" + installed.getSlotId();
        data.setQuickSkillSlot(0, activeKey);
        data.setQuickSkillSlot(2, artKey);
        data.setQuickSkillSlot(3, "proto:p0");

        assertTrue(data.uninstallModification(installed.getSlotId()));
        assertEquals("", data.getQuickSkillSlot(0));
        assertEquals("", data.getQuickSkillSlot(2));
        assertEquals("proto:p0", data.getQuickSkillSlot(3));
    }

    @Test
    void legacySaveMissingScaleWithLevelRestoresScalingFromTemplate() {
        var templates = com.arsenalgraft.support.TemplateTestSupport.loadAllTemplates();
        var clamp = templates.stream()
                .filter(t -> t.getId().getPath().equals("counter_shatter_clamp"))
                .findFirst().orElseThrow();
        ModificationRegistry.registerTemplate(clamp);
        registered.add(clamp.getId());

        InstalledModification original = new InstalledModification(clamp);
        original.setLevel(2);
        var tag = original.serializeNBT(com.arsenalgraft.support.McBootstrap.provider());
        var comps = tag.getList("Components", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < comps.size(); i++) {
            var entry = comps.getCompound(i);
            if (com.arsenalgraft.component.impl.AttributeComponent.TYPE.equals(entry.getString("Type"))) {
                var data = entry.getCompound("Data");
                data.remove("ScaleWithLevel");
                data.remove("AppliedLevelScale");
            }
        }

        InstalledModification restored = InstalledModification.deserializeNBT(
                com.arsenalgraft.support.McBootstrap.provider(), tag);
        assertNotNull(restored);
        assertEquals(2, restored.getLevel());
        var attr = (com.arsenalgraft.component.impl.AttributeComponent)
                restored.getComponent(com.arsenalgraft.component.impl.AttributeComponent.TYPE);
        assertNotNull(attr);
        assertTrue(attr.scalesWithLevel(), "reconcileTemplateDefinition must restore scaleWithLevel on legacy saves");
        assertEquals(1.32D, restored.attributeLevelScale(), 0.001D);

        // Verify counter_arcane_dampener opts into syncArcane on restore_mana
        var dampenerJson = com.arsenalgraft.support.TemplateTestSupport.templateJsonRaw("counter_arcane_dampener");
        assertTrue(dampenerJson.contains("\"syncArcane\": true"));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    private static final class ThrowingInstallComponent extends BaseComponent {
        private static final String TYPE = "throwing_install";
        private final AtomicInteger uninstallCalls;

        private ThrowingInstallComponent(AtomicInteger uninstallCalls) {
            this.uninstallCalls = uninstallCalls;
        }

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public void onInstall(Player player) {
            throw new IllegalStateException("install failed");
        }

        @Override
        public void onUninstall(Player player) {
            uninstallCalls.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingInstallComponent(uninstallCalls);
        }
    }
}
