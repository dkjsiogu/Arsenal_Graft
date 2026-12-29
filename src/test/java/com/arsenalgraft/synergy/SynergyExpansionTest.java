package com.arsenalgraft.synergy;

import com.arsenalgraft.support.TemplateTestSupport;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SynergyExpansionTest {

    @Test
    void allTwentyFourSynergiesLoadWithRealTagsAndBilingualTranslations() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String raw = Files.readString(root.resolve("src/main/resources/data/arsenalgraft/arsenal_synergies/synergies.json"), StandardCharsets.UTF_8);
        SynergyDataLoader.loadData(Map.of(ResourceLocation.parse("arsenalgraft:synergies"), JsonParser.parseString(raw)));

        var rules = SynergyRegistry.all();
        assertEquals(24, rules.size(), "expected 24 organ synergy rules");

        Set<String> allTemplateTags = new HashSet<>();
        for (var template : TemplateTestSupport.loadAllTemplates()) {
            allTemplateTags.addAll(template.getTags());
        }

        String en = Files.readString(root.resolve("src/main/resources/assets/arsenalgraft/lang/en_us.json"), StandardCharsets.UTF_8);
        String zh = Files.readString(root.resolve("src/main/resources/assets/arsenalgraft/lang/zh_cn.json"), StandardCharsets.UTF_8);

        for (SynergyRule rule : rules) {
            for (String req : rule.requires()) {
                assertTrue(allTemplateTags.contains(req),
                        "Synergy " + rule.id() + " requires unknown tag: " + req);
            }
            assertTrue(en.contains("\"" + rule.descriptionKey() + "\""),
                    "Missing en_us translation for " + rule.descriptionKey());
            assertTrue(zh.contains("\"" + rule.descriptionKey() + "\""),
                    "Missing zh_cn translation for " + rule.descriptionKey());
        }

        // Verify key reactive cross-route synergies resolve cleanly
        var resolved = SynergyResolver.resolve(Set.of("arcane", "kinetic", "sensing", "flesh", "mechanical", "defensive", "control"));
        Set<String> ids = new HashSet<>();
        resolved.forEach(r -> ids.add(r.id().getPath()));
        assertTrue(ids.contains(SynergyProcRuntime.VOID_KINETIC));
        assertTrue(ids.contains(SynergyProcRuntime.HEMO_HYDRAULIC));
        assertTrue(ids.contains(SynergyProcRuntime.STASIS_BASTION));
    }
}
