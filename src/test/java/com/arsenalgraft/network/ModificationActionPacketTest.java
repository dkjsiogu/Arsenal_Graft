package com.arsenalgraft.network;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModificationActionPacketTest {

    @Test
    void toggleDeactivatesAndReactivatesModificationLifecycle() {
        AtomicInteger installs = new AtomicInteger();
        AtomicInteger uninstalls = new AtomicInteger();
        InstalledModification mod = new InstalledModification(template("toggle_lifecycle",
                new LifecycleComponent(installs, uninstalls)));

        assertTrue(ModificationActionPacket.toggleModification(null, mod));
        assertFalse(mod.isActive());
        assertEquals(0, installs.get());
        assertEquals(1, uninstalls.get());

        assertTrue(ModificationActionPacket.toggleModification(null, mod));
        assertTrue(mod.isActive());
        assertEquals(1, installs.get());
        assertEquals(1, uninstalls.get());
    }

    @Test
    void toggleRollsBackToInactiveWhenActivationFails() {
        AtomicInteger uninstalls = new AtomicInteger();
        InstalledModification mod = new InstalledModification(template("toggle_failure",
                new ThrowingInstallComponent(uninstalls)));
        mod.setActive(false);

        assertFalse(ModificationActionPacket.toggleModification(null, mod));

        assertFalse(mod.isActive());
        assertEquals(1, uninstalls.get());
    }

    @Test
    void toggleDeactivateSkipsInactiveComponents() {
        AtomicInteger uninstalls = new AtomicInteger();
        LifecycleComponent component = new LifecycleComponent(new AtomicInteger(), uninstalls);
        component.setActive(false);
        InstalledModification mod = new InstalledModification(template("inactive_component_uninstall", component));

        assertTrue(ModificationActionPacket.toggleModification(null, mod));

        assertFalse(mod.isActive());
        assertEquals(0, uninstalls.get());
    }

    @Test
    void uninstallAndTogglePacketsDoNotSerializeTemplateId() {
        String modId = "760ad625-7201-4ed2-a6b9-51ca686b60dc";
        ModificationActionPacket install = ModificationActionPacket.install(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "long_template_identifier"));
        ModificationActionPacket uninstall = ModificationActionPacket.uninstall(modId);
        ModificationActionPacket toggle = ModificationActionPacket.toggle(modId);

        int installBytes = encodedSize(install);
        ModificationActionPacket decodedUninstall = roundTrip(uninstall);
        ModificationActionPacket decodedToggle = roundTrip(toggle);

        assertTrue(installBytes > encodedSize(uninstall));
        assertNull(uninstall.templateId());
        assertNull(toggle.templateId());
        assertEquals(ModificationActionPacket.Action.UNINSTALL, decodedUninstall.action());
        assertEquals(modId, decodedUninstall.modificationId());
        assertNull(decodedUninstall.templateId());
        assertEquals(ModificationActionPacket.Action.TOGGLE, decodedToggle.action());
        assertEquals(modId, decodedToggle.modificationId());
        assertNull(decodedToggle.templateId());

        ResourceLocation podId = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "owl_eye");
        ModificationActionPacket decodedPod = roundTrip(ModificationActionPacket.craftPod(podId));
        assertEquals(ModificationActionPacket.Action.CRAFT_POD, decodedPod.action());
        assertEquals(podId, decodedPod.templateId());
    }

    @Test
    void templateRequirementsRequireAllDeclaredItems() {
        List<ItemStack> inventory = new ArrayList<>(List.of(
                new ItemStack(Items.DIAMOND, 2),
                new ItemStack(Items.SHIELD, 1)
        ));
        List<TemplateRequirement> requirements = List.of(
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("diamond"), 2),
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("shield"), 1)
        );

        assertTrue(ModificationActionPacket.hasTemplateRequirements(inventory, requirements));

        List<TemplateRequirement> tooExpensive = List.of(
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("diamond"), 3)
        );
        assertFalse(ModificationActionPacket.hasTemplateRequirements(inventory, tooExpensive));
    }

    @Test
    void templateRequirementsAreConsumedAfterSuccessfulInstall() {
        ItemStack diamonds = new ItemStack(Items.DIAMOND, 3);
        ItemStack shield = new ItemStack(Items.SHIELD, 1);
        List<ItemStack> inventory = new ArrayList<>(List.of(diamonds, shield));
        List<TemplateRequirement> requirements = List.of(
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("diamond"), 2),
                new TemplateRequirement(ResourceLocation.withDefaultNamespace("shield"), 1)
        );

        ModificationActionPacket.consumeTemplateRequirements(inventory, requirements);

        assertEquals(1, diamonds.getCount());
        assertTrue(shield.isEmpty());
    }

    private static ModificationActionPacket roundTrip(ModificationActionPacket packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        ModificationActionPacket.STREAM_CODEC.encode(buf, packet);
        return ModificationActionPacket.STREAM_CODEC.decode(buf);
    }

    private static int encodedSize(ModificationActionPacket packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        ModificationActionPacket.STREAM_CODEC.encode(buf, packet);
        return buf.readableBytes();
    }

    private static ModificationTemplate template(String path, IModificationComponent component) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path))
                .addComponent(component)
                .build();
    }

    private static final class LifecycleComponent extends BaseComponent {
        private final AtomicInteger installs;
        private final AtomicInteger uninstalls;

        private LifecycleComponent(AtomicInteger installs, AtomicInteger uninstalls) {
            this.installs = installs;
            this.uninstalls = uninstalls;
        }

        @Override
        public String getComponentType() {
            return "test_toggle_lifecycle";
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
            LifecycleComponent copy = new LifecycleComponent(installs, uninstalls);
            copy.setActive(isActive());
            return copy;
        }
    }

    private static final class ThrowingInstallComponent extends BaseComponent {
        private final AtomicInteger uninstalls;

        private ThrowingInstallComponent(AtomicInteger uninstalls) {
            this.uninstalls = uninstalls;
        }

        @Override
        public String getComponentType() {
            return "test_toggle_throwing_install";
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
