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
        List<InstalledModification> all = TemplateTestSupport.loadAllTemplates().stream()
                .map(InstalledModification::new)
                .toList();
        var sigs = BodySilhouetteLayer.classifySignatures(all);
        for (BodySilhouetteLayer.SignatureGraft sig : BodySilhouetteLayer.SignatureGraft.values()) {
            assertTrue(sigs.contains(sig), "Signature graft visual never triggered by any template: " + sig);
        }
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
