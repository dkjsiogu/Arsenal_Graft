package com.arsenalgraft.client.rift;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 方向③模块化资源验收:每个最小可复用资源(如单根 rune pylon)的结构 gate。
 *
 * 日迭代信号:Codex 在 cores/default.json 的 modularResources.&lt;resource&gt;.groups 填部件后,
 * 跑本测试看结构 gate pass/fail。占位空(groups 为空)时记日志跳过,不算失败——这是待实现资源起点。
 * 机器还原度评分(感知哈希/SSIM)在 manifest 存在时由离线工具记录,本测试只做结构 gate。
 */
class RiftCoreModularResourceTest {
    private static final String CORE_ASSET = "assets/arsenalgraft/rift_core/cores/default.json";
    private static final String ACCEPTANCE_ASSET = "tools/rift-art-acceptance/default.json";

    @Test
    void modularRuntimeResourcesAreSelfContained() {
        String source = loadText(CORE_ASSET);
        assertFalse(source.contains("docs/concepts"),
                "runtime rift core resources must not depend on docs concept paths");

        JsonObject cores = loadJson(CORE_ASSET);
        JsonObject resources = cores.getAsJsonObject("modularResources");
        assertNotNull(resources, "cores must define modularResources namespace");
        assertFalse(resources.isEmpty(), "modularResources must not be empty");

        for (String name : resources.keySet()) {
            JsonObject resource = resources.getAsJsonObject(name);
            assertFalse(resource.has("reference"),
                    name + " must keep concept references in tools/rift-art-acceptance, not runtime assets");
            assertFalse(resource.has("sourceResources"),
                    name + " must use runtime groups/resourceRef only; sourceResources is not parsed by RiftCorePartTemplate");
            JsonArray groups = resource.getAsJsonArray("groups");
            assertNotNull(groups, name + " must have groups array");
            assertFalse(groups.isEmpty(), name + " must have at least one runtime group");

            int parts = countParts(groups, resources, Set.of(name));
            assertTrue(parts > 0, name + " must emit runtime geometry");

            Set<String> subgroups = new HashSet<>();
            Set<String> tags = new HashSet<>();
            Set<String> textures = new HashSet<>();
            collectFields(groups, null, null, Set.of(), resources, Set.of(name), subgroups, tags, textures);
            assertFalse(subgroups.isEmpty(), name + " must expose structural groups");
            assertFalse(tags.isEmpty(), name + " must expose runtime tags");
            for (String texture : textures) {
                assertTextureId(texture, name);
                if (texture.startsWith("arsenalgraft:")) {
                    assertNotNull(Thread.currentThread().getContextClassLoader().getResource(textureResourcePath(texture)),
                            name + " texture asset not found " + texture);
                }
            }
        }
    }

    @Test
    void modularMagicMaterialsUseNeutralTextureWithoutChangingCoreMaterialDefaults() {
        JsonObject root = JsonParser.parseString("""
                {
                  "modularResources": {
                    "sample": {
                      "groups": [
                        {
                          "group": "sample glow",
                          "material": "magic_echo",
                          "at": [0.0, 0.0, 0.0],
                          "size": [1.0, 1.0, 1.0]
                        }
                      ]
                    }
                  }
                }
                """).getAsJsonObject();

        Map<String, RiftCorePartTemplate.Core> resources = RiftCorePartTemplate.parseModularResources(root);

        assertTrue(resources.get("sample").parts().getFirst().texture().toString()
                        .endsWith("textures/block/white_concrete.png"),
                "modular magic material rendering should use neutral texture so material color is not double-tinted");
        assertTrue(RiftCorePartTemplate.texture("magic_echo").toString().endsWith("textures/block/lapis_block.png"),
                "main core material defaults must keep their texture variety gate");
    }

    @Test
    void floatingPageSurfaceStaysTranslucentSoItCannotOccludeTheCreationStar() {
        JsonObject cores = loadJson(CORE_ASSET);
        Map<String, RiftCorePartTemplate.Core> resources = RiftCorePartTemplate.parseModularResources(cores);
        RiftCorePartTemplate.Part pageSurface = resources.get("floating_page").parts().stream()
                .filter(part -> part.group().equals("floating page rune surface"))
                .findFirst()
                .orElseThrow();

        int alpha = (pageSurface.color() >>> 24) & 0xFF;
        assertTrue(alpha > 0 && alpha < 0xD0,
                "floating page surface must remain visible but translucent in front of the hollow vessel");
        assertTrue(pageSurface.fullBright(),
                "translucent page runes must keep their full-bright magical identity");
    }

    @Test
    void wholeMagicCoreUsesCompactBlueCrownLampsInsteadOfFullPylonLamps() {
        JsonObject cores = loadJson(CORE_ASSET);
        Map<String, RiftCorePartTemplate.Core> resources = RiftCorePartTemplate.parseModularResources(cores);
        var crownLamps = resources.get("magic_core_modular_skeleton").parts().stream()
                .filter(part -> part.hasTag("crown") && part.hasTag("lamp"))
                .toList();

        assertFalse(crownLamps.isEmpty(), "whole magic core must retain its four crown anchor lamps");
        assertTrue(crownLamps.stream().noneMatch(part -> part.material().equals("glass")
                        || part.material().equals("rune_white")),
                "crown anchors must not duplicate the full white pylon crystal lamp assembly");
        assertTrue(crownLamps.stream().filter(RiftCorePartTemplate.Part::fullBright)
                        .allMatch(part -> part.material().equals("magic_echo")),
                "crown anchor light must stay on the restrained blue-violet material");
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void modularResourcesSchemaDefined() {
        JsonObject acceptance = loadJson(ACCEPTANCE_ASSET);
        JsonObject cores = loadJson(CORE_ASSET);
        JsonObject acceptanceGates = acceptance.getAsJsonObject("modularResources");
        JsonObject coresResources = cores.getAsJsonObject("modularResources");
        assertNotNull(acceptanceGates, "acceptance must define modularResources gates (direction 3)");
        assertNotNull(coresResources, "cores must define modularResources namespace (direction 3)");
        assertFalse(acceptanceGates.isEmpty(), "modularResources gates must not be empty");

        for (String name : acceptanceGates.keySet()) {
            JsonObject gate = acceptanceGates.getAsJsonObject(name);
            JsonObject resource = coresResources.getAsJsonObject(name);
            assertNotNull(resource, "cores.modularResources missing resource " + name);
            assertTrue(gate.has("reference"), name + " gate must reference a concept image");
            assertTrue(gate.has("requiredProjections"), name + " gate must require projections");
            assertTrue(gate.has("partsRange"), name + " gate must define partsRange");
            assertTrue(gate.has("requiredTags"), name + " gate must require tags");
            assertTrue(gate.has("requiredSubgroups"), name + " gate must require subgroups");
            assertTrue(gate.has("machineSignOffThreshold"),
                    name + " gate must define the machine regression threshold used before manual screenshot review");
            assertFalse(resource.has("reference"), name + " runtime resource must not reference concept docs");
            assertTrue(resource.has("groups"), name + " resource must have groups array");
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "arsenalgraft.artAudit", matches = "true")
    void modularResourceStructuralGates() {
        JsonObject cores = loadJson(CORE_ASSET);
        JsonObject acceptance = loadJson(ACCEPTANCE_ASSET);
        JsonObject resources = cores.getAsJsonObject("modularResources");
        JsonObject gates = acceptance.getAsJsonObject("modularResources");
        for (String resourceName : gates.keySet()) {
            structuralGateForResource(resourceName, resources.getAsJsonObject(resourceName),
                    gates.getAsJsonObject(resourceName), resources);
        }
    }

    private static void structuralGateForResource(String resourceName, JsonObject resource, JsonObject gate,
                                                  JsonObject resources) {
        JsonArray groups = resource.getAsJsonArray("groups");
        if (groups == null || groups.isEmpty()) {
            System.out.println("[modular] " + resourceName + ": groups empty — pending resource; skipping gate.");
            System.out.println("[modular]   fill modularResources." + resourceName + ".groups in "
                    + "src/main/resources/assets/arsenalgraft/rift_core/cores/default.json, then run:");
            System.out.println("[modular]   node tools/render-rift-core-parts.cjs mode=resource resource=" + resourceName);
            System.out.println("[modular]   ./gradlew test --tests RiftCoreModularResourceTest");
            return;
        }
        int min = gate.getAsJsonArray("partsRange").get(0).getAsInt();
        int max = gate.getAsJsonArray("partsRange").get(1).getAsInt();
        int parts = countParts(groups, resources, Set.of(resourceName));
        assertTrue(parts >= min && parts <= max,
                resourceName + " parts=" + parts + " not in [" + min + "," + max + "]");

        Set<String> subgroups = new HashSet<>();
        Set<String> tags = new HashSet<>();
        Set<String> textures = new HashSet<>();
        collectFields(groups, null, null, Set.of(), resources, Set.of(resourceName), subgroups, tags, textures);
        for (JsonElement el : gate.getAsJsonArray("requiredSubgroups")) {
            assertTrue(subgroups.contains(el.getAsString()),
                    resourceName + " missing required subgroup " + el.getAsString());
        }
        for (JsonElement el : gate.getAsJsonArray("requiredTags")) {
            assertTrue(tags.contains(el.getAsString()),
                    resourceName + " missing required tag " + el.getAsString());
        }
        if (gate.has("requiredTextures")) {
            for (JsonElement el : gate.getAsJsonArray("requiredTextures")) {
                String texture = el.getAsString();
                assertTrue(textures.contains(texture),
                        resourceName + " missing required texture " + texture);
                assertNotNull(Thread.currentThread().getContextClassLoader().getResource(textureResourcePath(texture)),
                        resourceName + " texture asset not found " + texture);
            }
        }
        System.out.println("[modular] " + resourceName + ": " + parts + " parts, " + subgroups.size()
                + " subgroups — structural gate pass");
        logAdvisoryPixelDiff(resourceName, gate);
        logInGameFidelityScore(resourceName, gate);
    }

    /**
     * 离线感知哈希 advisory:把 manifest 里的 front/side/top 渲染图与参考概念图比 phash 汉明距离,
     * 只记日志,不阻断。跨域(方块渲染 vs 艺术图)距离会偏大,Codex 看趋势而非绝对值。
     */
    private static void logAdvisoryPixelDiff(String resourceName, JsonObject gate) {
        String projectDir = System.getProperty("arsenalgraft.projectDir", ".");
        java.nio.file.Path manifestPath = java.nio.file.Path.of(projectDir)
                .resolve("build/model-preview/modular/" + resourceName + "/" + resourceName + "-manifest.json");
        if (!java.nio.file.Files.exists(manifestPath)) {
            System.out.println("[modular] " + resourceName
                    + ": no manifest, run: node tools/render-rift-core-parts.cjs mode=resource resource=" + resourceName);
            return;
        }
        java.nio.file.Path refPath = referencePath(projectDir, gate);
        if (!java.nio.file.Files.exists(refPath)) {
            System.out.println("[modular] " + resourceName + ": reference not found " + refPath);
            return;
        }
        String calibrationStatus = gate.has("calibration") && gate.getAsJsonObject("calibration").has("status")
                ? gate.getAsJsonObject("calibration").get("status").getAsString()
                : "uncalibrated";
        if ("uncalibrated".equals(calibrationStatus)) {
            int plateauRounds = gate.has("calibration") && gate.getAsJsonObject("calibration").has("plateauRounds")
                    ? gate.getAsJsonObject("calibration").get("plateauRounds").getAsInt()
                    : 0;
            System.out.println("[modular] " + resourceName
                    + ": uncalibrated — 离线分仅 advisory,不得作为签收依据;"
                    + (plateauRounds >= 3
                            ? "plateauRounds=" + plateauRounds + " 已达熔断,必须进实机校准里程碑"
                            : "达 ≥60 或 plateau 即进实机校准里程碑")
                    + " (runClientModularResourcePreview -Darsenalgraft.modularResourcePreview=" + resourceName + ")");
        }
        try {
            JsonObject manifest = JsonParser.parseReader(new InputStreamReader(
                    java.nio.file.Files.newInputStream(manifestPath), StandardCharsets.UTF_8)).getAsJsonObject();
            if (gate.has("referenceCrop")) {
                System.out.println("[modular] " + resourceName + ": using referenceCrop "
                        + gate.getAsJsonArray("referenceCrop"));
            } else if (gate.has("referenceCrops")) {
                System.out.println("[modular] " + resourceName + ": using projection referenceCrops "
                        + gate.getAsJsonObject("referenceCrops").keySet());
            }
            for (JsonElement el : manifest.getAsJsonArray("entries")) {
                JsonObject entry = el.getAsJsonObject();
                String proj = entry.get("projection").getAsString();
                if (proj.equals("sheet")) {
                    continue;
                }
                java.nio.file.Path pngPath = java.nio.file.Path.of(projectDir).resolve(entry.get("file").getAsString());
                if (!java.nio.file.Files.exists(pngPath)) {
                    continue;
                }
                java.awt.image.BufferedImage refImage = referenceImage(refPath, gate, proj);
                java.awt.image.BufferedImage preview = previewSubjectImage(javax.imageio.ImageIO.read(pngPath.toFile()));
                int basicScore = hashSimilarityScore(refImage, preview, 8);
                int detailScore = hashSimilarityScore(refImage, preview, 16);
                int silhouetteScore = silhouetteCoverageScore(refImage, preview);
                int score = (basicScore + detailScore + silhouetteScore) / 3;
                System.out.println("[modular] " + resourceName + " " + proj
                        + " offline fidelity score=" + score + "/100"
                        + " (hash8=" + basicScore + ", hash16=" + detailScore
                        + ", silhouette=" + silhouetteScore
                        + "; reference crop vs offline projection, log only)");
            }
        } catch (Exception exception) {
            System.out.println("[modular] " + resourceName + ": advisory phash failed " + exception.getMessage());
        }
    }

    private static long perceptualHash(java.awt.image.BufferedImage image) {
        if (image == null) {
            return 0L;
        }
        java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D graphics = small.createGraphics();
        graphics.drawImage(image, 0, 0, 8, 8, null);
        graphics.dispose();
        int[] pixels = new int[64];
        small.getRGB(0, 0, 8, 8, pixels, 0, 8);
        long sum = 0;
        for (int pixel : pixels) {
            sum += (pixel & 0xff);
        }
        long avg = sum / 64;
        long hash = 0;
        for (int i = 0; i < 64; i++) {
            if ((pixels[i] & 0xff) >= avg) {
                hash |= (1L << i);
            }
        }
        return hash;
    }

    private static int hashSimilarityScore(java.awt.image.BufferedImage a, java.awt.image.BufferedImage b, int size) {
        if (a == null || b == null || size <= 0) {
            return 0;
        }
        boolean[] hashA = averageHash(a, size);
        boolean[] hashB = averageHash(b, size);
        int distance = 0;
        for (int i = 0; i < hashA.length; i++) {
            if (hashA[i] != hashB[i]) {
                distance++;
            }
        }
        return Math.max(0, 100 - distance * 100 / hashA.length);
    }

    private static boolean[] averageHash(java.awt.image.BufferedImage image, int size) {
        java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(size, size,
                java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D graphics = small.createGraphics();
        graphics.drawImage(image, 0, 0, size, size, null);
        graphics.dispose();
        int[] pixels = new int[size * size];
        small.getRGB(0, 0, size, size, pixels, 0, size);
        long sum = 0;
        for (int pixel : pixels) {
            sum += pixel & 0xff;
        }
        int avg = (int) (sum / pixels.length);
        boolean[] hash = new boolean[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            hash[i] = (pixels[i] & 0xff) >= avg;
        }
        return hash;
    }

    private static int silhouetteCoverageScore(java.awt.image.BufferedImage a, java.awt.image.BufferedImage b) {
        if (a == null || b == null) {
            return 0;
        }
        boolean[] maskA = signalMask(a, 32);
        boolean[] maskB = signalMask(b, 32);
        int intersection = 0;
        int union = 0;
        for (int i = 0; i < maskA.length; i++) {
            if (maskA[i] && maskB[i]) {
                intersection++;
            }
            if (maskA[i] || maskB[i]) {
                union++;
            }
        }
        return union == 0 ? 0 : intersection * 100 / union;
    }

    private static boolean[] signalMask(java.awt.image.BufferedImage image, int size) {
        java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(size, size,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = small.createGraphics();
        graphics.drawImage(image, 0, 0, size, size, null);
        graphics.dispose();
        int[] pixels = new int[size * size];
        small.getRGB(0, 0, size, size, pixels, 0, size);
        long luminanceSum = 0;
        for (int pixel : pixels) {
            luminanceSum += luminance(pixel);
        }
        int avg = (int) (luminanceSum / pixels.length);
        boolean[] mask = new boolean[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int r = (pixel >> 16) & 0xff;
            int g = (pixel >> 8) & 0xff;
            int b = pixel & 0xff;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            int lum = luminance(pixel);
            mask[i] = lum < Math.min(230, avg * 92 / 100) || (max - min > 32 && lum < 245);
        }
        return mask;
    }

    private static int luminance(int pixel) {
        int r = (pixel >> 16) & 0xff;
        int g = (pixel >> 8) & 0xff;
        int b = pixel & 0xff;
        return (r * 30 + g * 59 + b * 11) / 100;
    }

    /**
     * 实机结构化还原度评分(0-100):phash 距离 + 色彩平均相似度,组合 0-100,
     * 对比 gate.machineSignOffThreshold,记日志(advisory,不阻断)。
     * 跨域(游戏截图 vs 艺术参考图)分偏低正常,用户拿首轮分数校准阈值。
     */
    private static void logInGameFidelityScore(String resourceName, JsonObject gate) {
        String projectDir = System.getProperty("arsenalgraft.projectDir", ".");
        String prefix = "modular_" + resourceName;
        java.nio.file.Path frontPath = java.nio.file.Path.of(projectDir)
                .resolve("run/screenshots/" + prefix + "_front.png");
        if (!java.nio.file.Files.exists(frontPath)) {
            System.out.println("[modular] " + resourceName + ": no in-game screenshots, run: "
                    + "./gradlew runClientModularResourcePreview -Darsenalgraft.modularResourcePreview=" + resourceName);
            return;
        }
        java.nio.file.Path refPath = referencePath(projectDir, gate);
        if (!java.nio.file.Files.exists(refPath)) {
            System.out.println("[modular] " + resourceName + ": reference not found " + refPath);
            return;
        }
        try {
            int threshold = gate.has("machineSignOffThreshold") ? gate.get("machineSignOffThreshold").getAsInt() : 80;
            int totalScore = 0;
            int count = 0;
            for (String proj : new String[]{"front", "side", "top"}) {
                java.nio.file.Path pngPath = java.nio.file.Path.of(projectDir)
                        .resolve("run/screenshots/" + prefix + "_" + proj + ".png");
                if (!java.nio.file.Files.exists(pngPath)) {
                    continue;
                }
                java.awt.image.BufferedImage refImage = referenceImage(refPath, gate, proj);
                java.awt.image.BufferedImage shotImage = inGameImage(
                        javax.imageio.ImageIO.read(pngPath.toFile()), gate, proj);
                long refHash = perceptualHash(refImage);
                long pngHash = perceptualHash(shotImage);
                int dist = Long.bitCount(refHash ^ pngHash);
                int phashScore = Math.max(0, 100 - dist * 100 / 64);
                int colorScore = colorSimilarityScore(refImage, shotImage);
                int score = (phashScore + colorScore) / 2;
                System.out.println("[modular] " + resourceName + " " + proj
                        + " in-game fidelity: phash=" + phashScore + " color=" + colorScore
                        + " combined=" + score + "/100 (threshold " + threshold + ")");
                totalScore += score;
                count++;
            }
            if (count > 0) {
                int avg = totalScore / count;
                System.out.println("[modular] " + resourceName + " in-game fidelity avg=" + avg + "/100 "
                        + (avg >= threshold ? "PASS" : "FAIL")
                        + " (threshold " + threshold + ", advisory only — calibrate with first run)");
            }
        } catch (Exception exception) {
            System.out.println("[modular] " + resourceName + ": in-game fidelity failed " + exception.getMessage());
        }
    }

    private static java.nio.file.Path referencePath(String projectDir, JsonObject gate) {
        return java.nio.file.Path.of(projectDir).resolve(gate.get("reference").getAsString());
    }

    private static java.awt.image.BufferedImage referenceImage(java.nio.file.Path refPath, JsonObject gate, String projection)
            throws java.io.IOException {
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(refPath.toFile());
        if (image == null) {
            return image;
        }
        if (gate.has("referenceCrops")) {
            JsonObject crops = gate.getAsJsonObject("referenceCrops");
            if (crops.has(projection)) {
                return cropImage(image, crops.getAsJsonArray(projection));
            }
        }
        if (!gate.has("referenceCrop")) {
            return image;
        }
        return cropImage(image, gate.getAsJsonArray("referenceCrop"));
    }

    private static java.awt.image.BufferedImage inGameImage(java.awt.image.BufferedImage image, JsonObject gate,
                                                            String projection) {
        if (image == null) {
            return image;
        }
        if (gate.has("inGameCrops")) {
            JsonObject crops = gate.getAsJsonObject("inGameCrops");
            if (crops.has(projection)) {
                return cropImage(image, crops.getAsJsonArray(projection));
            }
        }
        if (gate.has("inGameCrop")) {
            return cropImage(image, gate.getAsJsonArray("inGameCrop"));
        }
        return image;
    }

    private static java.awt.image.BufferedImage cropImage(java.awt.image.BufferedImage image, JsonArray crop) {
        int x = crop.get(0).getAsInt();
        int y = crop.get(1).getAsInt();
        int w = crop.get(2).getAsInt();
        int h = crop.get(3).getAsInt();
        x = Math.max(0, Math.min(x, image.getWidth() - 1));
        y = Math.max(0, Math.min(y, image.getHeight() - 1));
        w = Math.max(1, Math.min(w, image.getWidth() - x));
        h = Math.max(1, Math.min(h, image.getHeight() - y));
        return image.getSubimage(x, y, w, h);
    }

    private static java.awt.image.BufferedImage previewSubjectImage(java.awt.image.BufferedImage image) {
        if (image == null || image.getWidth() <= 100 || image.getHeight() <= 100) {
            return image;
        }
        int x = 44;
        int y = 78;
        int w = Math.max(1, image.getWidth() - 88);
        int h = Math.max(1, image.getHeight() - 126);
        return signalCrop(image.getSubimage(x, y, w, h));
    }

    private static java.awt.image.BufferedImage signalCrop(java.awt.image.BufferedImage image) {
        int minX = image.getWidth();
        int minY = image.getHeight();
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int r = (argb >> 16) & 0xff;
                int g = (argb >> 8) & 0xff;
                int b = argb & 0xff;
                boolean redGuide = r > 180 && g < 90 && b < 90;
                boolean neutralGuide = Math.abs(r - g) < 16 && Math.abs(g - b) < 16 && r > 140;
                boolean signal = (r + g + b) < 560 && !redGuide && !neutralGuide;
                if (signal) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return image;
        }
        int pad = 8;
        int x = Math.max(0, minX - pad);
        int y = Math.max(0, minY - pad);
        int w = Math.min(image.getWidth(), maxX + pad + 1) - x;
        int h = Math.min(image.getHeight(), maxY + pad + 1) - y;
        return image.getSubimage(x, y, w, h);
    }

    private static int colorSimilarityScore(java.awt.image.BufferedImage imgA, java.awt.image.BufferedImage imgB) {
        try {
            if (imgA == null || imgB == null) {
                return 0;
            }
            int[] avgA = averageColor(imgA);
            int[] avgB = averageColor(imgB);
            int dist = Math.abs(avgA[0] - avgB[0]) + Math.abs(avgA[1] - avgB[1]) + Math.abs(avgA[2] - avgB[2]);
            return Math.max(0, 100 - dist * 100 / (3 * 255));
        } catch (Exception exception) {
            return 0;
        }
    }

    private static int[] averageColor(java.awt.image.BufferedImage image) {
        long r = 0;
        long g = 0;
        long b = 0;
        long count = 0;
        int samples = 64;
        int w = image.getWidth();
        int h = image.getHeight();
        for (int i = 0; i < samples; i++) {
            int x = (int) ((long) i * w / samples);
            for (int j = 0; j < samples; j++) {
                int y = (int) ((long) j * h / samples);
                if (x >= w || y >= h) {
                    continue;
                }
                int px = image.getRGB(x, y);
                r += (px >> 16) & 0xff;
                g += (px >> 8) & 0xff;
                b += px & 0xff;
                count++;
            }
        }
        if (count == 0) {
            return new int[]{0, 0, 0};
        }
        return new int[]{(int) (r / count), (int) (g / count), (int) (b / count)};
    }

    private static int countParts(JsonArray groups, JsonObject resources, Set<String> stack) {
        int count = 0;
        for (JsonElement el : groups) {
            JsonObject part = el.getAsJsonObject();
            if (part.has("repeat")) {
                JsonObject repeat = part.getAsJsonObject("repeat");
                int rc = repeat.has("count") ? repeat.get("count").getAsInt() : 1;
                JsonArray inner = repeat.getAsJsonArray("parts");
                count += rc * countParts(inner, resources, stack);
            } else if (part.has("resourceRef")) {
                String name = part.get("resourceRef").getAsString();
                assertFalse(stack.contains(name), "cyclic modular resourceRef: " + name);
                JsonObject resource = resources.getAsJsonObject(name);
                assertNotNull(resource, "resourceRef target missing: " + name);
                JsonArray refGroups = resource.getAsJsonArray("groups");
                assertNotNull(refGroups, "resourceRef target groups missing: " + name);
                Set<String> nextStack = new HashSet<>(stack);
                nextStack.add(name);
                count += countParts(refGroups, resources, nextStack);
            } else {
                count++;
            }
        }
        return count;
    }

    private static void collectFields(JsonArray groups, String inheritedGroup, String inheritedTexture,
                                      Set<String> inheritedTags, JsonObject resources, Set<String> stack,
                                      Set<String> subgroups, Set<String> tags, Set<String> textures) {
        for (JsonElement el : groups) {
            JsonObject part = el.getAsJsonObject();
            String group = part.has("group") ? part.get("group").getAsString() : inheritedGroup;
            String texture = part.has("texture") ? part.get("texture").getAsString() : inheritedTexture;
            Set<String> mergedTags = new HashSet<>(inheritedTags);
            if (part.has("tags")) {
                for (JsonElement tag : part.getAsJsonArray("tags")) {
                    mergedTags.add(tag.getAsString());
                }
            }
            if (group != null) {
                subgroups.add(group);
            }
            if (texture != null) {
                textures.add(texture);
            }
            tags.addAll(mergedTags);
            if (part.has("repeat")) {
                collectFields(part.getAsJsonObject("repeat").getAsJsonArray("parts"),
                        group, texture, mergedTags, resources, stack, subgroups, tags, textures);
            } else if (part.has("resourceRef")) {
                String name = part.get("resourceRef").getAsString();
                assertFalse(stack.contains(name), "cyclic modular resourceRef: " + name);
                JsonObject resource = resources.getAsJsonObject(name);
                assertNotNull(resource, "resourceRef target missing: " + name);
                JsonArray refGroups = resource.getAsJsonArray("groups");
                assertNotNull(refGroups, "resourceRef target groups missing: " + name);
                Set<String> nextStack = new HashSet<>(stack);
                nextStack.add(name);
                collectFields(refGroups, group, texture, mergedTags, resources, nextStack, subgroups, tags, textures);
            }
        }
    }

    private static String textureResourcePath(String texture) {
        assertTextureId(texture, "texture");
        int colon = texture.indexOf(':');
        return "assets/" + texture.substring(0, colon) + "/" + texture.substring(colon + 1);
    }

    private static void assertTextureId(String texture, String owner) {
        int colon = texture.indexOf(':');
        assertTrue(colon > 0 && colon < texture.length() - 1, owner + " texture must be namespace:path: " + texture);
    }

    private static JsonObject loadJson(String path) {
        try (var stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (stream != null) {
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    return JsonParser.parseReader(reader).getAsJsonObject();
                }
            }
            java.nio.file.Path file = java.nio.file.Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                    .resolve(path);
            if (!java.nio.file.Files.isRegularFile(file)) {
                throw new IllegalStateException("missing resource " + path);
            }
            try (var reader = java.nio.file.Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (Exception exception) {
            throw new IllegalStateException("failed to load resource " + path, exception);
        }
    }

    private static String loadText(String path) {
        try (var stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("missing resource " + path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            throw new IllegalStateException("failed to load resource " + path, exception);
        }
    }
}
