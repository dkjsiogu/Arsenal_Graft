package com.arsenalgraft.entity;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyHostModificationInventoryTest {
    private final List<ResourceLocation> registeredTemplates = new ArrayList<>();

    @AfterEach
    void unregisterTemplates() {
        for (ResourceLocation id : registeredTemplates) {
            ModificationRegistry.unregisterTemplate(id);
        }
        registeredTemplates.clear();
    }

    @Test
    void hostInventoryRejectsIncompatibleSlots() {
        BodyHostModificationInventory inventory = new BodyHostModificationInventory(
                BodyHostEntitySpec.MAGIC_GOLEM.profile());

        InstalledModification backInstall = inventory.installModification(template("magic_back", SlotType.BACK,
                Map.of(BodyResource.ARCANE_STABILITY, 4)));
        InstalledModification handInstall = inventory.installModification(template("magic_hand", SlotType.HAND,
                Map.of(BodyResource.STRUCTURAL_LOAD, 1)));

        assertNotNull(backInstall);
        assertNull(handInstall);
        assertEquals(1, inventory.getInstalledCount());
    }

    @Test
    void loadSnapshotUsesHostSpecificCapacity() {
        ModificationTemplate heavyArcane = template("heavy_arcane", SlotType.BACK,
                Map.of(BodyResource.ARCANE_STABILITY, 14));
        BodyHostModificationInventory magic = new BodyHostModificationInventory(
                BodyHostEntitySpec.MAGIC_GOLEM.profile());
        BodyHostModificationInventory mechanical = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());

        assertNotNull(magic.installModification(heavyArcane));
        assertNotNull(mechanical.installModification(heavyArcane));

        assertEquals(0, magic.loadSnapshot().pressure(BodyPressure.ARCANE_PRESSURE));
        assertEquals(8, mechanical.loadSnapshot().pressure(BodyPressure.ARCANE_PRESSURE));
    }

    @Test
    void refreshingSignalsWritesEntityLocalPressure() {
        BodyHostModificationInventory inventory = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());
        inventory.installModification(template("unstable_spell_array", SlotType.BACK,
                Map.of(BodyResource.ARCANE_STABILITY, 14)));
        BodySignalNetwork network = new BodySignalNetwork();

        inventory.refreshLoadSignals(network);

        assertTrue(network.has(BodySignal.ARCANE_PRESSURE));
        assertEquals(8.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void hostInventoryRoundTripsThroughNbt() {
        ModificationTemplate heavyArm = template("serialized_mechanical_arm", SlotType.HAND,
                Map.of(BodyResource.STRUCTURAL_LOAD, 12));
        BodyHostModificationInventory original = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());
        original.installModification(heavyArm);

        CompoundTag tag = original.serializeNBT(null);
        BodyHostModificationInventory restored = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());
        restored.deserializeNBT(null, tag);

        assertEquals(1, restored.getInstalledCount());
        assertEquals(12, restored.loadSnapshot().used(BodyResource.STRUCTURAL_LOAD));
        assertEquals(0, restored.loadSnapshot().pressure(BodyPressure.HEAT));
    }

    @Test
    void deserializationPrunesTemplatesThatDoNotFitTheHost() {
        ModificationTemplate handOnly = template("serialized_incompatible_hand", SlotType.HAND,
                Map.of(BodyResource.STRUCTURAL_LOAD, 2));
        BodyHostModificationInventory mechanical = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());
        mechanical.installModification(handOnly);
        CompoundTag tag = mechanical.serializeNBT(null);

        BodyHostModificationInventory magic = new BodyHostModificationInventory(
                BodyHostEntitySpec.MAGIC_GOLEM.profile());
        magic.deserializeNBT(null, tag);

        assertEquals(0, magic.getInstalledCount());
    }

    /** 宿主配置界面走 uninstallModification(slotId) 拆改造,按模板 ID 命中后移除对应实例。 */
    @Test
    void uninstallRemovesExactlyTheMatchingTemplate() {
        BodyHostModificationInventory inventory = new BodyHostModificationInventory(
                BodyHostEntitySpec.MECHANICAL_AUTOMATON.profile());
        ModificationTemplate arm = template("uninstall_target_arm", SlotType.HAND,
                Map.of(BodyResource.STRUCTURAL_LOAD, 2));
        ModificationTemplate chip = template("uninstall_keep_chip", SlotType.HEAD,
                Map.of(BodyResource.NEURAL_CAPACITY, 1));
        InstalledModification armInstalled = inventory.installModification(arm);
        InstalledModification chipInstalled = inventory.installModification(chip);
        assertNotNull(armInstalled);
        assertNotNull(chipInstalled);
        assertEquals(2, inventory.getInstalledCount());

        boolean removed = inventory.uninstallModification(armInstalled.getSlotId());
        assertTrue(removed);
        assertEquals(1, inventory.getInstalledCount());
        assertTrue(inventory.getAllModifications().stream()
                .anyMatch(mod -> mod.getSlotId().equals(chipInstalled.getSlotId())),
                "另一条改造不应被误删");
        assertTrue(inventory.getAllModifications().stream()
                .noneMatch(mod -> mod.getSlotId().equals(armInstalled.getSlotId())));
    }

    private ModificationTemplate template(String path, SlotType slot, Map<BodyResource, Integer> resources) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
        ModificationRegistry.unregisterTemplate(id);
        ModificationTemplate template = ModificationTemplate.builder(id)
                .slotType(slot)
                .bodyProfile(new ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.GENERAL,
                        com.arsenalgraft.body.BodyStage.MID,
                        com.arsenalgraft.body.BodyOrganRole.SUPPORT,
                        resources,
                        Map.of(),
                        List.of(),
                        List.of()))
                .build();
        ModificationRegistry.registerTemplate(template);
        registeredTemplates.add(id);
        return template;
    }
}
