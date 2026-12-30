package com.arsenalgraft.client.renderer;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.support.TemplateTestSupport;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodySilhouetteVisualTest {

    @Test
    void allEightSignatureGraftVisualsAreReachableFromShippedTemplates() {
        var templates = TemplateTestSupport.loadAllTemplates();
        var newlyRegistered = new java.util.ArrayList<net.minecraft.resources.ResourceLocation>();
        var summaries = new java.util.ArrayList<com.arsenalgraft.api.TemplateSummary>(templates.size());
        for (var t : templates) {
            summaries.add(com.arsenalgraft.api.TemplateSummary.from(t));
            if (com.arsenalgraft.api.ModificationRegistry.registerTemplate(t)) {
                newlyRegistered.add(t.getId());
            }
        }
        com.arsenalgraft.client.ClientModificationCatalog.accept(summaries);
        try {
            List<InstalledModification> all = templates.stream()
                    .map(InstalledModification::new)
                    .toList();
            var sigs = BodySilhouetteLayer.classifySignatures(all);
            for (BodySilhouetteLayer.SignatureGraft sig : BodySilhouetteLayer.SignatureGraft.values()) {
                assertTrue(sigs.contains(sig), "Signature graft visual never triggered by any template: " + sig);
            }
            // Every single shipped organ must have a visible silhouette category or signature graft (zero invisible organs!)
            for (InstalledModification mod : all) {
                var cats = BodySilhouetteLayer.classify(mod);
                var modSigs = BodySilhouetteLayer.classifySignatures(List.of(mod));
                assertTrue(!cats.isEmpty() || !modSigs.isEmpty(),
                        "Organ is completely invisible in BodySilhouetteLayer: " + mod.getTemplateId());
                if (mod.getTemplateId().getPath().equals("high_density_musculature")) {
                    assertTrue(cats.contains(BodySilhouetteLayer.SilhouetteCategory.FLESH));
                    assertTrue(!cats.contains(BodySilhouetteLayer.SilhouetteCategory.MECHANICAL),
                            "Pure flesh high_density_musculature must not be misclassified as MECHANICAL");
                }
            }
            // Dedicated-server fallback: when ModificationRegistry is empty, ClientModificationCatalog drives classification.
            var sample = templates.stream()
                    .filter(t -> t.getId().getPath().equals("high_density_musculature"))
                    .findFirst().orElseThrow();
            com.arsenalgraft.api.ModificationRegistry.unregisterTemplate(sample.getId());
            newlyRegistered.remove(sample.getId());
            com.arsenalgraft.client.ClientModificationCatalog.accept(List.of(
                    com.arsenalgraft.api.TemplateSummary.from(sample)));
            try {
                var mod = new InstalledModification(sample);
                var cats = BodySilhouetteLayer.classify(mod);
                assertTrue(cats.contains(BodySilhouetteLayer.SilhouetteCategory.FLESH));
                assertTrue(!cats.contains(BodySilhouetteLayer.SilhouetteCategory.MECHANICAL));
            } finally {
                com.arsenalgraft.client.ClientModificationCatalog.accept(List.of());
            }
        } finally {
            com.arsenalgraft.client.ClientModificationCatalog.accept(List.of());
            newlyRegistered.forEach(com.arsenalgraft.api.ModificationRegistry::unregisterTemplate);
        }
    }

    @Test
    void clientBodySignalTrackerFollowsPeakAndDecayCurve() {
        com.arsenalgraft.client.ClientBodySignalTracker.clear();
        com.arsenalgraft.client.ClientBodySignalTracker.recordAt(
                7, com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_PHASE, 100L, 1.0F, 14.0F);
        var peak = com.arsenalgraft.client.ClientBodySignalTracker.impulseAt(7, 102L, 0.0F);
        assertTrue(peak != null && peak.strength() > 0.99F);
        var mid = com.arsenalgraft.client.ClientBodySignalTracker.impulseAt(7, 108L, 0.0F);
        assertTrue(mid != null && mid.strength() > 0.0F && mid.strength() < peak.strength());
        var expired = com.arsenalgraft.client.ClientBodySignalTracker.impulseAt(7, 114L, 0.0F);
        assertEquals(null, expired);
        com.arsenalgraft.client.ClientBodySignalTracker.clear();
    }

    @Test
    void allPlayerSilhouetteTexturesExistAndAreSquare() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/resources/assets/arsenalgraft");
        for (var id : List.of(
                BodySilhouetteLayer.TEX_MECH,
                BodySilhouetteLayer.TEX_COPPER,
                BodySilhouetteLayer.TEX_FLESH,
                BodySilhouetteLayer.TEX_MAGIC,
                BodySilhouetteLayer.TEX_EMISSIVE)) {
            Path file = root.resolve(id.getPath());
            assertTrue(Files.exists(file), "Missing silhouette texture: " + file);
            byte[] header = Files.readAllBytes(file);
            int w = ByteBuffer.wrap(header, 16, 4).getInt();
            int h = ByteBuffer.wrap(header, 20, 4).getInt();
            assertEquals(w, h, "Silhouette texture must be square (no vertical animation strip): " + id);
        }
    }
}
