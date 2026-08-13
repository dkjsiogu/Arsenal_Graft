package com.arsenalgraft.body;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyContractCoverageTest {
    private static final Path MODIFICATION_DATA = Path.of(
            System.getProperty("arsenalgraft.projectDir", "."),
            "src/main/resources/data/arsenalgraft/arsenal_modifications");

    private static final Set<BodySignal> PRODUCED_SIGNALS = EnumSet.of(
            BodySignal.TARGET_LOCK,
            BodySignal.THREAT_SCORE,
            BodySignal.VIBRATION_MAP,
            BodySignal.INCOMING_PROJECTILE,
            BodySignal.INCOMING_ATTACK,
            BodySignal.ATTACK_REQUEST,
            BodySignal.CAST_REQUEST,
            BodySignal.PARRY_REQUEST,
            BodySignal.SECONDARY_ATTACK,
            BodySignal.FREE_LIMB,
            BodySignal.SPELL_CHANNEL_READY,
            BodySignal.SIGNAL_VARIABLE,
            BodySignal.IMPACT_ABSORBED,
            BodySignal.STORED_IMPACT,
            BodySignal.BLOOD_RESERVE,
            BodySignal.DANGER_MEMORY,
            BodySignal.ENVIRONMENT_ANCHOR,
            BodySignal.LYMPH_BUFFER,
            BodySignal.SEALED_TERRAIN,
            BodySignal.ECHO_TRACE,
            BodySignal.STRUCTURE_MEMORY,
            BodySignal.SPELL_SIGNATURE,
            BodySignal.TIDAL_FLOW,
            BodySignal.GRUDGE,
            BodySignal.KINETIC_OUTPUT,
            BodySignal.BIOMASS,
            BodySignal.PHASE_CHARGE,
            BodySignal.HEAT,
            BodySignal.REJECTION,
            BodySignal.ARCANE_PRESSURE,
            BodySignal.NEURAL_OVERLOAD,
            BodySignal.COOLING,
            BodySignal.SUPPRESSION,
            BodySignal.STABILIZING,
            BodySignal.DIAGNOSTIC_TRACE,
            BodySignal.GRIP_STATE,
            BodySignal.COMBAT_STANCE
    );

    private static final Map<BodySignal, String> ALLOWLIST = Map.of();

    @Test
    void everyDeclaredBodyOutputHasProducerOrExplicitAllowlist() throws IOException {
        Map<BodySignal, Set<String>> declarations = declaredOutputs();
        Set<String> missing = new TreeSet<>();
        for (Map.Entry<BodySignal, Set<String>> entry : declarations.entrySet()) {
            BodySignal signal = entry.getKey();
            if (!PRODUCED_SIGNALS.contains(signal) && !ALLOWLIST.containsKey(signal)) {
                missing.add(signal.id() + " declared by " + entry.getValue());
            }
        }

        assertTrue(missing.isEmpty(), "Body output signals without producers: " + missing);
    }

    @Test
    void allowlistOnlyContainsCurrentlyDeclaredDeadContracts() throws IOException {
        Map<BodySignal, Set<String>> declarations = declaredOutputs();
        Set<String> stale = new TreeSet<>();
        for (Map.Entry<BodySignal, String> entry : ALLOWLIST.entrySet()) {
            if (!declarations.containsKey(entry.getKey())) {
                stale.add(entry.getKey().id() + ": " + entry.getValue());
            }
        }

        assertTrue(stale.isEmpty(), "Remove stale body contract allowlist entries: " + stale);
    }

    private static Map<BodySignal, Set<String>> declaredOutputs() throws IOException {
        Map<BodySignal, Set<String>> outputs = new EnumMap<>(BodySignal.class);
        try (Stream<Path> files = Files.list(MODIFICATION_DATA)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                JsonObject body = read(file).getAsJsonObject("body");
                if (body == null || !body.has("outputs") || !body.get("outputs").isJsonArray()) {
                    continue;
                }
                for (JsonElement element : body.getAsJsonArray("outputs")) {
                    BodySignal signal = BodySignal.fromId(element.getAsString());
                    outputs.computeIfAbsent(signal, ignored -> new TreeSet<>())
                            .add(file.getFileName().toString());
                }
            }
        }
        return outputs;
    }

    private static JsonObject read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
