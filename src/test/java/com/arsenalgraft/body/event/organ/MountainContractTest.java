package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MountainContractTest {
    @Test
    void compressionRequiresActiveInstallationIntentAndEnoughEnergy() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "mountain_compress");
        ModificationTemplate previous = ModificationRegistry.getTemplate(id);
        ModificationTemplate template = ModificationTemplate.builder(id).build();
        ModificationRegistry.registerTemplate(template);
        try {
            PlayerModificationData data = new PlayerModificationData();
            assertFalse(MountainCompressOrgan.canCompress(data, true, 100));
            var installed = data.installModification(template);
            assertNotNull(installed);
            assertTrue(MountainCompressOrgan.canCompress(data, true, 30));
            assertFalse(MountainCompressOrgan.canCompress(data, true, 29.99));
            assertFalse(MountainCompressOrgan.canCompress(data, false, 100));
            installed.setActive(false);
            assertFalse(MountainCompressOrgan.canCompress(data, true, 100));
        } finally {
            ModificationRegistry.unregisterTemplate(id);
            if (previous != null) ModificationRegistry.registerTemplate(previous);
        }
    }

    @Test
    void volumeRedeployCannotConsumePreciseMountainSnapshots() {
        ItemStack stack = new ItemStack(Items.STONE);
        assertFalse(StructureRedeployOrgan.isVolumeData(stack));
        CompoundTag tag = new CompoundTag();
        tag.putInt("blocks", 2200);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        assertTrue(StructureRedeployOrgan.isVolumeData(stack));
        tag.putByteArray("mountain_data", new byte[]{1, 2, 3});
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        assertFalse(StructureRedeployOrgan.isVolumeData(stack));
    }
}
