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
