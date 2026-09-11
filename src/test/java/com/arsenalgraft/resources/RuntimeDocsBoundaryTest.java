package com.arsenalgraft.resources;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeDocsBoundaryTest {
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            ".java", ".json", ".mcmeta", ".toml", ".properties", ".txt"
    );

    @Test
    void runtimeSourcesAndResourcesDoNotDependOnDocsPaths() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String root : List.of("src/main/java", "src/main/resources", "src/main/templates")) {
            collectDocsPathReferences(ROOT.resolve(root), violations);
        }

        assertTrue(violations.isEmpty(),
                () -> "runtime code/resources must not hardcode docs paths: " + violations);
    }

    private static void collectDocsPathReferences(Path root, List<String> violations) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(RuntimeDocsBoundaryTest::isTextFile)
                    .toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                if (source.contains("docs/") || source.contains("docs\\")) {
                    violations.add(ROOT.relativize(file).toString());
                }
            }
        }
    }

    private static boolean isTextFile(Path file) {
        String name = file.getFileName().toString();
        return TEXT_EXTENSIONS.stream().anyMatch(name::endsWith);
    }


}
