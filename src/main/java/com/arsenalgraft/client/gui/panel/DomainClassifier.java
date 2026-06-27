package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TemplateSummary;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

final class DomainClassifier {

    private static final List<String> MECHANICAL_MARKERS = List.of("heterograft", "auto_attack");
    private static final List<String> MAGIC_MARKERS = List.of("void_aspect", "hex_core", "spell_targeting");

    private DomainClassifier() {
    }

    static boolean belongsTo(DomainPanel.Domain domain, InstalledModification mod) {
        return belongsTo(domain, mod.getTemplateId(), new ArrayList<>(mod.getComponents().keySet()));
    }

    static boolean belongsTo(DomainPanel.Domain domain, TemplateSummary summary) {
        return belongsTo(domain, summary.id(), summary.componentTypes());
    }

    private static boolean belongsTo(DomainPanel.Domain domain, ResourceLocation id, List<String> componentTypes) {
        boolean magic = containsAny(componentTypes, MAGIC_MARKERS);
        boolean mechanical = containsAny(componentTypes, MECHANICAL_MARKERS)
                || id.getPath().contains("mechanical")
                || id.getPath().contains("combat")
                || id.getPath().contains("heterograft");
        return domain == DomainPanel.Domain.MAGIC ? magic : mechanical || !magic;
    }

    private static boolean containsAny(List<String> values, List<String> markers) {
        for (String marker : markers) {
            if (values.contains(marker)) {
                return true;
            }
        }
        return false;
    }
}
