package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

final class DomainClassifier {

    private static final List<String> MECHANICAL_MARKERS = List.of("heterograft", "auto_attack");
    private static final List<String> MAGIC_MARKERS = List.of("void_aspect", "hex_core", "spell_targeting");

    private DomainClassifier() {
    }

    static boolean belongsTo(DomainPanel.Domain domain, InstalledModification mod) {
        return belongsTo(domain, BodyProfilePanelSupport.profileFor(mod),
                mod.getTemplateId(), new ArrayList<>(mod.getComponents().keySet()));
    }

    static boolean belongsTo(DomainPanel.Domain domain, TemplateSummary summary) {
        return belongsTo(domain, summary.bodyProfile(), summary.id(), summary.componentTypes());
    }

    private static boolean belongsTo(DomainPanel.Domain domain, ModificationBodyProfile profile,
                                     ResourceLocation id, List<String> componentTypes) {
        boolean magic = profile.route() == BodyRoute.MAGIC || containsAny(componentTypes, MAGIC_MARKERS);
        boolean mechanical = containsAny(componentTypes, MECHANICAL_MARKERS)
                || profile.route() == BodyRoute.MECHANICAL
                || profile.route() == BodyRoute.HETEROGRAFT
                || profile.route() == BodyRoute.HYBRID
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
