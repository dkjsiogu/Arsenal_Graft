package com.arsenalgraft.api;

import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ModificationRegistryTest {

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
