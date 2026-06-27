package com.arsenalgraft.component;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.impl.AttributeComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.support.McBootstrap;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ComponentFactoryJsonTest {

    private static final String CUSTOM_TYPE = "test_json_configurable_component";

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
        if (!ComponentFactory.isRegistered(CUSTOM_TYPE)) {
            ComponentFactory.register(CUSTOM_TYPE, JsonConfiguredComponent::new);
        }
    }

    @Test
    void builtInInventoryComponentIsConfiguredThroughFactory() {
        IModificationComponent component = ComponentFactory.createFromJson(InventoryComponent.TYPE,
                json("{\"slots\":3,\"slotType\":\"BACK\",\"slotFilter\":\"SPELL_BOOK\"}"));

        InventoryComponent inventory = assertInstanceOf(InventoryComponent.class, component);
        assertEquals(3, inventory.getSlotCount());
        assertEquals(SlotType.BACK, inventory.getSlotType());
        assertEquals(SlotFilter.SPELL_BOOK, inventory.getSlotFilter());
    }

    @Test
    void builtInPresetComponentIsConfiguredThroughFactory() {
        IModificationComponent component = ComponentFactory.createFromJson(HeterograftComponent.TYPE,
                json("{\"preset\":\"six_arms\"}"));

        HeterograftComponent heterograft = assertInstanceOf(HeterograftComponent.class, component);
        assertEquals(6, heterograft.getTotalSlots());
        assertEquals(GripType.CASTING_FOCUS, heterograft.getArmGripType(4));
    }

    @Test
    void builtInVoidAspectComponentIsConfiguredThroughFactory() {
        IModificationComponent component = ComponentFactory.createFromJson(VoidAspectComponent.TYPE,
                json("{\"maxConcurrentCasts\":3,\"cooldownModifier\":0.7,\"chantingSpeedModifier\":1.4,\"manaModifier\":0.8}"));

        VoidAspectComponent aspect = assertInstanceOf(VoidAspectComponent.class, component);
        assertEquals(3, aspect.getMaxConcurrentCasts());
        assertEquals(0.7f, aspect.getCooldownModifier(), 0.0001f);
        assertEquals(1.4f, aspect.getChantingSpeedModifier(), 0.0001f);
        assertEquals(0.8f, aspect.getManaModifier(), 0.0001f);
    }

    @Test
    void thirdPartyRegisteredComponentReceivesJsonConfiguration() {
        IModificationComponent component = ComponentFactory.createFromJson(CUSTOM_TYPE,
                json("{\"value\":42}"));

        JsonConfiguredComponent configured = assertInstanceOf(JsonConfiguredComponent.class, component);
        assertEquals(42, configured.value);
    }

    @Test
    void attributeComponentParsesMultipleModifiersThroughFactory() {
        IModificationComponent component = ComponentFactory.createFromJson(AttributeComponent.TYPE,
                json("""
                        {
                          "modifiers": {
                            "minecraft:armor": {"amount": 2.0, "operation": "ADDITION"},
                            "minecraft:movement_speed": {"amount": 0.1, "operation": "MULTIPLY_BASE"}
                          }
                        }
                        """));

        AttributeComponent attributes = assertInstanceOf(AttributeComponent.class, component);
        assertEquals(2, attributes.getModifiers().size());
        assertEquals(ResourceLocation.withDefaultNamespace("armor"),
                attributes.getModifiers().get(0).attributeId());
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static final class JsonConfiguredComponent extends BaseComponent {
        private int value;

        @Override
        public String getComponentType() {
            return CUSTOM_TYPE;
        }

        @Override
        public void deserializeFromJson(JsonObject json) {
            value = json.get("value").getAsInt();
        }

        @Override
        public IModificationComponent copy() {
            JsonConfiguredComponent copy = new JsonConfiguredComponent();
            copy.value = value;
            copy.setActive(isActive());
            return copy;
        }
    }
}
