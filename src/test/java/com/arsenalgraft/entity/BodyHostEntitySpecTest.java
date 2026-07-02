package com.arsenalgraft.entity;

import com.arsenalgraft.body.BodyControlMode;
import com.arsenalgraft.body.BodyHostType;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyHostEntitySpecTest {
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();

    @Test
    void specsCoverEveryNonPlayerBodyHost() {
        Set<BodyHostType> expected = EnumSet.of(
                BodyHostType.MAGIC_GOLEM,
                BodyHostType.MECHANICAL_AUTOMATON,
                BodyHostType.FLESH_GOLEM);
        Set<BodyHostType> actual = EnumSet.noneOf(BodyHostType.class);

        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            actual.add(spec.hostType());
            assertEquals(spec.hostType().id(), spec.entityId());
            assertEquals(spec.entityId() + "_spawn_egg", spec.spawnEggId());
            assertEquals(spec.hostType(), spec.profile().type());
            assertEquals(BodyControlMode.COMBAT_STANCE_AI, spec.profile().controlMode());
            assertTrue(spec.width() > 0.0F);
            assertTrue(spec.height() > 0.0F);
            assertTrue(spec.maxHealth() > 0.0D);
            assertTrue(spec.movementSpeed() > 0.0D);
        }

        assertEquals(expected, actual);
    }

    @Test
    void spawnEggModelsUseVanillaTemplate() throws IOException {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            JsonObject model = readJson(ROOT.resolve(
                    "src/main/resources/assets/arsenalgraft/models/item/" + spec.spawnEggId() + ".json"));

            assertEquals("minecraft:item/template_spawn_egg", model.get("parent").getAsString());
        }
    }

    @Test
    void entityAndSpawnEggTranslationsExistInBothLanguages() throws IOException {
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");

        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            String entityKey = "entity.arsenalgraft." + spec.entityId();
            String itemKey = "item.arsenalgraft." + spec.spawnEggId();

            assertTrue(zh.contains(entityKey), () -> "zh_cn missing " + entityKey);
            assertTrue(zh.contains(itemKey), () -> "zh_cn missing " + itemKey);
            assertTrue(en.contains(entityKey), () -> "en_us missing " + entityKey);
            assertTrue(en.contains(itemKey), () -> "en_us missing " + itemKey);
        }
    }

    private static JsonObject readJson(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Set<String> languageKeys(String language) throws IOException {
        JsonObject root = readJson(ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/" + language + ".json"));
        return new TreeSet<>(root.keySet());
    }
}
