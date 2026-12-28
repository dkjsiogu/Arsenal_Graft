package com.arsenalgraft.api;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.ComponentFactory;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstalledModificationSerializationTest {

    @BeforeAll
    static void registerComponents() {
        McBootstrap.ensureBootstrap();
        registerIfMissing(MarkerComponent.TYPE, MarkerComponent::new);
        registerIfMissing(ThrowingDeserializeComponent.TYPE, ThrowingDeserializeComponent::new);
    }

    @Test
    void serializeSkipsComponentThatThrows() {
        ModificationTemplate template = ModificationTemplate.builder(id("serialize_component_failure"))
                .addComponent(new MarkerComponent(7))
                .addComponent(new ThrowingSerializeComponent())
                .build();
        InstalledModification installed = new InstalledModification(template);

        CompoundTag tag = installed.serializeNBT(null);
        ListTag components = tag.getList("Components", Tag.TAG_COMPOUND);

        assertEquals(1, components.size());
        assertEquals(MarkerComponent.TYPE, components.getCompound(0).getString("Type"));
    }

    @Test
    void deserializeSkipsCorruptComponentAndKeepsValidComponent() {
        CompoundTag tag = baseModificationTag(id("deserialize_component_failure"));
        ListTag components = new ListTag();
        components.add(componentTag(ThrowingDeserializeComponent.TYPE, new CompoundTag()));

        CompoundTag markerData = new CompoundTag();
        markerData.putInt("Marker", 42);
        components.add(componentTag(MarkerComponent.TYPE, markerData));
        tag.put("Components", components);

        InstalledModification installed = InstalledModification.deserializeNBT(null, tag);

        assertNotNull(installed);
        assertNull(installed.getComponent(ThrowingDeserializeComponent.TYPE));
        MarkerComponent marker = assertInstanceOf(MarkerComponent.class,
                installed.getComponent(MarkerComponent.TYPE));
        assertEquals(42, marker.marker);
    }

    @Test
    void missingActiveFlagsDefaultToEnabledForOldSaves() {
        CompoundTag tag = baseModificationTag(id("old_save_missing_active"));
        tag.remove("Active");

        CompoundTag markerData = new CompoundTag();
        markerData.putInt("Marker", 9);
        ListTag components = new ListTag();
        components.add(componentTag(MarkerComponent.TYPE, markerData));
        tag.put("Components", components);

        InstalledModification installed = InstalledModification.deserializeNBT(null, tag);

        assertNotNull(installed);
        assertTrue(installed.isActive());
        MarkerComponent marker = assertInstanceOf(MarkerComponent.class,
                installed.getComponent(MarkerComponent.TYPE));
        assertTrue(marker.isActive());
    }

    @Test
    void deserializedModificationKeepsSlotTypeWhenTemplateIsMissingOnClient() {
        CompoundTag tag = baseModificationTag(id("client_missing_template"));
        tag.putString("SlotType", SlotType.BACK.name());

        InstalledModification installed = InstalledModification.deserializeNBT(null, tag);

        assertNotNull(installed);
        assertNull(installed.getTemplate());
        assertEquals(SlotType.BACK, installed.getSlotType());
    }

    @Test
    void deserializedVoidAspectOldSaveExpandsToCurrentTemplate() {
        ResourceLocation templateId = id("void_aspect_template_upgrade");
        ModificationRegistry.unregisterTemplate(templateId);
        ModificationRegistry.registerTemplate(ModificationTemplate.builder(templateId)
                .slotType(SlotType.BACK)
                .addComponent(new InventoryComponent(3, SlotType.BACK, SlotFilter.SPELL_BOOK))
                .addComponent(new VoidAspectComponent().setMaxConcurrentCasts(3))
                .build());

        CompoundTag tag = baseModificationTag(templateId);
        tag.putString("SlotType", SlotType.BACK.name());

        CompoundTag oldInventory = new CompoundTag();
        oldInventory.putInt("SlotCount", 1);
        oldInventory.putString("SlotType", SlotType.BACK.getId());
        oldInventory.putString("SlotFilter", SlotFilter.SPELL_BOOK.getId());
        oldInventory.put("Items", new ListTag());

        CompoundTag oldAspect = new VoidAspectComponent().setMaxConcurrentCasts(1).serializeNBT(null);

        ListTag components = new ListTag();
        components.add(componentTag(InventoryComponent.TYPE, oldInventory));
        components.add(componentTag(VoidAspectComponent.TYPE, oldAspect));
        tag.put("Components", components);

        InstalledModification installed = InstalledModification.deserializeNBT(null, tag);

        assertNotNull(installed);
        InventoryComponent inventory = assertInstanceOf(InventoryComponent.class,
                installed.getComponent(InventoryComponent.TYPE));
        VoidAspectComponent aspect = assertInstanceOf(VoidAspectComponent.class,
                installed.getComponent(VoidAspectComponent.TYPE));
        assertEquals(3, inventory.getSlotCount());
        assertEquals(SlotFilter.SPELL_BOOK, inventory.getSlotFilter());
        assertEquals(3, aspect.getMaxConcurrentCasts());
    }

    @Test
    void arcaneArtDamageFallsBackWhenTemplateIsMissing() {
        InstalledModification orphan = InstalledModification.deserializeNBT(
                McBootstrap.provider(), baseModificationTag(id("missing_arcane_art")));
        assertNotNull(orphan);
        var art = new com.arsenalgraft.component.impl.ArcaneArtComponent();
        var entry = new com.arsenalgraft.magic.ArcaneArts.Entry(orphan, art);
        assertEquals(art.damage(), entry.damage(), 1e-4F);
    }

    private static void registerIfMissing(String type, java.util.function.Supplier<IModificationComponent> factory) {
        if (!ComponentFactory.isRegistered(type)) {
            ComponentFactory.register(type, factory);
        }
    }

    private static CompoundTag baseModificationTag(ResourceLocation templateId) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("SlotId", UUID.randomUUID());
        tag.putString("TemplateId", templateId.toString());
        tag.putLong("InstalledTime", 1L);
        tag.putBoolean("Active", true);
        return tag;
    }

    private static CompoundTag componentTag(String type, CompoundTag data) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Type", type);
        tag.put("Data", data);
        return tag;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }

    private static final class MarkerComponent extends BaseComponent {
        private static final String TYPE = "test_marker_component";
        private int marker;

        private MarkerComponent() {
            this(0);
        }

        private MarkerComponent(int marker) {
            this.marker = marker;
        }

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        protected void saveAdditional(HolderLookup.Provider provider, CompoundTag tag) {
            tag.putInt("Marker", marker);
        }

        @Override
        protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
            marker = tag.getInt("Marker");
        }

        @Override
        public IModificationComponent copy() {
            return new MarkerComponent(marker);
        }
    }

    private static final class ThrowingSerializeComponent extends BaseComponent {
        private static final String TYPE = "test_throwing_serialize";

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        public CompoundTag serializeNBT(HolderLookup.Provider provider) {
            throw new IllegalStateException("serialize failed");
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingSerializeComponent();
        }
    }

    private static final class ThrowingDeserializeComponent extends BaseComponent {
        private static final String TYPE = "test_throwing_deserialize";

        @Override
        public String getComponentType() {
            return TYPE;
        }

        @Override
        protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
            throw new IllegalStateException("deserialize failed");
        }

        @Override
        public IModificationComponent copy() {
            return new ThrowingDeserializeComponent();
        }
    }
}
