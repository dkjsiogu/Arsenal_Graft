package com.arsenalgraft.capability;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalCapabilitiesRespawnTest {

    @Test
    void reapplyActiveModificationsCallsInstallAgain() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger installs = new AtomicInteger();
        data.installModification(template("active", installs));

        int reapplied = ArsenalCapabilities.PlayerDataHandler.reapplyActiveModifications(null, data);

        assertEquals(1, reapplied);
        assertEquals(1, installs.get());
    }

    @Test
    void reapplyActiveModificationsSkipsInactiveModifications() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger installs = new AtomicInteger();
        var installed = data.installModification(template("inactive", installs));
        installed.setActive(false);

        int reapplied = ArsenalCapabilities.PlayerDataHandler.reapplyActiveModifications(null, data);

        assertEquals(0, reapplied);
        assertEquals(0, installs.get());
    }

    @Test
    void reapplyActiveModificationsSkipsInactiveComponents() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger installs = new AtomicInteger();
        var installed = data.installModification(template("inactive_component", installs));
        installed.getComponents().values().forEach(component -> component.setActive(false));

        int reapplied = ArsenalCapabilities.PlayerDataHandler.reapplyActiveModifications(null, data);

        assertEquals(1, reapplied);
        assertEquals(0, installs.get());
    }

    @Test
    void reapplyActiveModificationsRollsBackRuntimeEffectsWithoutDisablingModification() {
        PlayerModificationData data = new PlayerModificationData();
        AtomicInteger installs = new AtomicInteger();
        AtomicInteger uninstalls = new AtomicInteger();
        AtomicInteger failedUninstalls = new AtomicInteger();
        ModificationTemplate template = ModificationTemplate.builder(id("partial_failure"))
                .component("a", new CountingLifecycleComponent(installs, uninstalls))
                .component("b", new ThrowingInstallComponent(failedUninstalls))
                .build();
        var installed = data.installModification(template);

        int reapplied = ArsenalCapabilities.PlayerDataHandler.reapplyActiveModifications(null, data);

        assertEquals(0, reapplied);
        assertTrue(installed.isActive());
        assertEquals(1, installs.get());
        assertEquals(1, uninstalls.get());
        assertEquals(1, failedUninstalls.get());
    }

    private static ModificationTemplate template(String path, AtomicInteger installs) {
        return ModificationTemplate.builder(id(path))
                .displayName(path)
                .description(path)
                .slotType(SlotType.HAND)
                .addComponent(new CountingComponent(installs))
                .build();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", path);
    }

    private static final class CountingComponent extends BaseComponent {
        private final AtomicInteger installs;

        private CountingComponent(AtomicInteger installs) {
            this.installs = installs;
        }

        @Override
        public String getComponentType() {
            return "test_counter";
        }

        @Override
        public void onInstall(Player player) {
            installs.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new CountingComponent(installs);
        }
    }

    private static final class CountingLifecycleComponent extends BaseComponent {
        private final AtomicInteger installs;
        private final AtomicInteger uninstalls;

        private CountingLifecycleComponent(AtomicInteger installs, AtomicInteger uninstalls) {
            this.installs = installs;
            this.uninstalls = uninstalls;
        }

        @Override
        public String getComponentType() {
            return "test_lifecycle_counter";
        }

        @Override
        public void onInstall(Player player) {
            installs.incrementAndGet();
        }

        @Override
        public void onUninstall(Player player) {
            uninstalls.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new CountingLifecycleComponent(installs, uninstalls);
        }
    }

    private static final class ThrowingInstallComponent extends BaseComponent {
        private final AtomicInteger uninstalls;

        private ThrowingInstallComponent(AtomicInteger uninstalls) {
            this.uninstalls = uninstalls;
        }

        @Override
        public String getComponentType() {
            return "test_throwing_install";
        }

        @Override
        public void onInstall(Player player) {
            throw new IllegalStateException("install failed");
        }

        @Override
        public void onUninstall(Player player) {
            uninstalls.incrementAndGet();
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingInstallComponent(uninstalls);
        }
    }
}
