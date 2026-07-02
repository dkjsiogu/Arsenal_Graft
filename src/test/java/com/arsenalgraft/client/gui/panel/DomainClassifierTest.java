package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainClassifierTest {

    @Test
    void magicDomainOnlyAcceptsMagicComponentTemplates() {
        assertTrue(DomainClassifier.belongsTo(DomainPanel.Domain.MAGIC,
                summary("void_aspect", List.of("inventory", "void_aspect"))));
        assertTrue(DomainClassifier.belongsTo(DomainPanel.Domain.MAGIC,
                summary("hex_core_echo_chamber", List.of("hex_core"))));
        assertTrue(DomainClassifier.belongsTo(DomainPanel.Domain.MAGIC,
                summary("arcane_targeting_circuit", List.of("spell_targeting"))));
        assertFalse(DomainClassifier.belongsTo(DomainPanel.Domain.MAGIC,
                summary("extra_storage", List.of("inventory"))));
        assertFalse(DomainClassifier.belongsTo(DomainPanel.Domain.MAGIC,
                summary("heterograft_combat", List.of("heterograft", "inventory"))));
    }

    @Test
    void mechanicalDomainKeepsMechanicalAndGeneralTemplates() {
        assertTrue(DomainClassifier.belongsTo(DomainPanel.Domain.MECHANICAL,
                summary("heterograft_combat", List.of("heterograft", "inventory"))));
        assertTrue(DomainClassifier.belongsTo(DomainPanel.Domain.MECHANICAL,
                summary("extra_storage", List.of("inventory"))));
        assertFalse(DomainClassifier.belongsTo(DomainPanel.Domain.MECHANICAL,
                summary("void_aspect", List.of("inventory", "void_aspect"))));
        assertFalse(DomainClassifier.belongsTo(DomainPanel.Domain.MECHANICAL,
                summary("arcane_targeting_circuit", List.of("spell_targeting"))));
    }

    private TemplateSummary summary(String path, List<String> components) {
        return new TemplateSummary(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", path),
                path,
                List.of(),
                SlotType.BACK,
                1,
                List.of(),
                false,
                List.of(),
                components,
                ModificationBodyProfile.EMPTY
        );
    }
}
