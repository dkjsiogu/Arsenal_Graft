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

    // =====================================================================
    // 艺术审计边界(原 RiftCoreAcceptanceChecklistTest 的常跑测试):
    // artAudit 必须保持"显式属性门控 + 单一闸门 + 运行时不硬编码 docs 路径"
    // =====================================================================

    @Test
    void artAuditStaysOptionalAndConfiguredThroughExplicitProperties() throws IOException {
        String build = Files.readString(ROOT.resolve("build.gradle"), StandardCharsets.UTF_8);
        String autoShot = Files.readString(ROOT.resolve(
                "src/validation/java/com/arsenalgraft/client/RiftAcceptanceAutoShot.java"), StandardCharsets.UTF_8);

        assertTrue(build.contains("systemProperty 'arsenalgraft.artAudit'"),
                "runClient should expose art audit as an explicit system property");
        assertTrue(build.contains("System.getProperty('arsenalgraft.artAudit', 'false')"),
                "normal runClient/build should leave art audit disabled by default");
        assertTrue(autoShot.contains("private static boolean artAuditEnabled()"),
                "concept comparison should have a single explicit art audit gate");
        assertTrue(autoShot.contains("Boolean.getBoolean(\"arsenalgraft.artAudit\")"),
                "runtime screenshot tooling should only enter art audit by explicit property");
        assertTrue(autoShot.contains("skipped concept comparison; enable -Darsenalgraft.artAudit=true"),
                "normal visual screenshots should not fail when art audit inputs are absent");
        assertTrue(autoShot.contains("configuredArtAuditFile"),
                "concept sources should be configured through art-audit properties");
        assertTrue(autoShot.contains("arsenalgraft.mechanicalCoreConceptThreeView"));
        assertTrue(autoShot.contains("arsenalgraft.magicCoreConceptThreeView"));
        assertFalse(autoShot.contains("docs/concepts/mechanical-core"),
                "runtime screenshot tooling must not hardcode mechanical concept docs");
        assertFalse(autoShot.contains("docs/concepts/magic-core"),
                "runtime screenshot tooling must not hardcode magic concept docs");
    }
}
