package com.arsenalgraft.policy;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Only the two production boundaries that can break a dedicated server. */
class ArchitectureBoundaryTest {
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();

    @Test
    void commonPackagesDoNotReferenceClientClasses() throws IOException {
        List<String> violations = new ArrayList<>();
        Path mainRoot = ROOT.resolve("src/main/java");
        try (Stream<Path> files = Files.walk(mainRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !mainRoot.relativize(path).toString().replace('\\', '/')
                            .contains("com/arsenalgraft/client/"))
                    .toList()) {
                String relative = mainRoot.relativize(file).toString();
                for (String line : Files.readAllLines(file)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import com.arsenalgraft.client.")
                            || trimmed.startsWith("import net.minecraft.client.")
                            || (!trimmed.startsWith("//") && !trimmed.startsWith("*")
                            && trimmed.contains("net.minecraft.client."))) {
                        violations.add(relative + ": " + trimmed);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                () -> "common code references client-only classes:\n" + String.join("\n", violations));
    }

    @Test
    void productionSourcesDoNotContainValidationProbesOrAwt() throws IOException {
        List<String> violations = new ArrayList<>();
        Path mainRoot = ROOT.resolve("src/main/java");
        try (Stream<Path> files = Files.walk(mainRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .toList()) {
                String relative = mainRoot.relativize(file).toString().replace('\\', '/');
                String name = file.getFileName().toString();
                if (name.endsWith("Validation.java") || name.endsWith("ValidationSwitch.java")) {
                    violations.add("validation probe in src/main: " + relative);
                }
                for (String line : Files.readAllLines(file)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import java.awt.")
                            || trimmed.startsWith("import javax.imageio.")
                            || (!trimmed.startsWith("//") && !trimmed.startsWith("*")
                            && trimmed.contains("java.awt.image.BufferedImage"))) {
                        violations.add("AWT/ImageIO reference in src/main: " + relative + ": " + trimmed);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                () -> "production sources contain validation probes or AWT:\n"
                        + String.join("\n", violations));
    }
}
