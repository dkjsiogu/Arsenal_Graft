package com.arsenalgraft.resources;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.client.gui.panel.BodyRouteGuide;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageCoverageTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Pattern ARSENAL_KEY = Pattern.compile(
            "\"((?:gui|message|slot_filter|skill|modification|item|realm)\\.arsenalgraft\\.[^\"]+)\""
    );
    private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"");
    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]");

    @Test
    void zhAndEnLanguageFilesExposeTheSameKeys() throws IOException {
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");

        assertEquals(zh, en);
    }

    @Test
    void javaReferencedTranslationKeysExistInBothLanguages() throws IOException {
        Set<String> usedKeys = javaReferencedKeys();
        com.arsenalgraft.rift.conquest.ConquestDimensions.all().forEach(profile -> usedKeys.add(profile.nameKey()));
        // 缺料理由与开局引导面板共用一张「材料从哪来」的表，键由物品注册 ID 现拼，
        // 静态扫描看不到，只能在这里显式枚举——否则英文端会直接显示缺键占位符。
        usedKeys.addAll(com.arsenalgraft.api.MaterialSources.allKeys());
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");

        assertTrue(zh.containsAll(usedKeys), () -> "zh_cn missing: " + missing(usedKeys, zh));
        assertTrue(en.containsAll(usedKeys), () -> "en_us missing: " + missing(usedKeys, en));
        assertOwnershipScreenKeepsCopyInLanguageFiles();
    }

    private static void assertOwnershipScreenKeepsCopyInLanguageFiles() throws IOException {
        String[] guardedScreens = {
                "src/main/java/com/arsenalgraft/client/gui/ConquestOwnershipScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/ConquestBuildScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/ConquestSacrificeScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/ConquestStorageScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/EquipmentGraftScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/ModificationOrderScreen.java",
                "src/main/java/com/arsenalgraft/client/gui/panel/RiftPanel.java",
                "src/main/java/com/arsenalgraft/client/gui/panel/WorkshopPanel.java",
                "src/main/java/com/arsenalgraft/client/gui/panel/ModificationDetailCard.java",
                "src/main/java/com/arsenalgraft/client/rift/ConquestVisuals.java"
        };
        for (String relative : guardedScreens) {
            Path screen = ROOT.resolve(relative);
            for (String line : Files.readAllLines(screen, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) continue;
                Matcher literals = STRING_LITERAL.matcher(line);
                while (literals.find()) {
                    assertFalse(HAN.matcher(literals.group()).find(),
                            relative + " 存在硬编码中文，请收进 zh_cn.json + en_us.json：" + literals.group());
                }
            }
        }
    }

    @Test
    void routeGrowthGoalKeysExistInBothLanguages() throws IOException {
        Set<String> expected = new TreeSet<>();
        for (BodyRoute route : BodyRoute.values()) {
            if (!BodyRouteGuide.hasGoals(route)) {
                continue;
            }
            for (BodyStage stage : BodyRouteGuide.GOAL_STAGES) {
                expected.add(BodyRouteGuide.goalKey(route, stage));
                expected.add(BodyRouteGuide.acquisitionKey(route, stage));
            }
        }

        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");
        assertTrue(zh.containsAll(expected), () -> "zh_cn missing route guide keys: " + missing(expected, zh));
        assertTrue(en.containsAll(expected), () -> "en_us missing route guide keys: " + missing(expected, en));
    }

    @Test
    void everyBodySignalHasPlayerTranslationInBothLanguages() throws IOException {
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");
        for (com.arsenalgraft.body.BodySignal signal : com.arsenalgraft.body.BodySignal.values()) {
            String key = signal.translationKey();
            assertTrue(zh.contains(key), () -> "zh_cn missing " + key);
            assertTrue(en.contains(key), () -> "en_us missing " + key);
        }
    }

    @Test
    void routeLabelsHaveBothFullAndShortFormsInBothLanguages() throws IOException {
        // 短名不是可选装饰:改造库的路线页签横排只有 206px,全名("机械武装流")八个页签
        // 排不下,缺了 .short 就会退化成缺键占位符。
        Set<String> zh = languageKeys("zh_cn");
        Set<String> en = languageKeys("en_us");
        for (BodyRoute route : BodyRoute.values()) {
            for (String key : Set.of(route.translationKey(), route.shortTranslationKey())) {
                assertTrue(zh.contains(key), () -> "zh_cn missing " + key);
                assertTrue(en.contains(key), () -> "en_us missing " + key);
            }
        }
    }

    private static Set<String> languageKeys(String language) throws IOException {
        Path file = ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/" + language + ".json");
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            return new TreeSet<>(root.keySet());
        }
    }

    @Test
    void guideCopyMustUseTheRealItemDisplayNames() throws IOException {
        // 引导说「改造芯片／种核」而物品实名是「改造／机械裂隙祭坛」时，玩家按引导的字去资源仓库搜
        // 搜不到任何东西（仓库按显示名匹配）。这里把「引导必须喊对名字」钉成断言：以后改物品名，
        // 引导会一起红，而不是再靠人眼发现。
        for (String language : new String[]{"zh_cn", "en_us"}) {
            String chip = languageValue(language, "item.arsenalgraft.graft");
            assertTrue(languageValue(language, "objective.arsenalgraft.0.body").contains(chip),
                    () -> language + " 的目标 0 没写物品显示名「" + chip + "」，玩家照引导搜不到");
            assertTrue(languageValue(language, "objective.arsenalgraft.3.body").contains(chip),
                    () -> language + " 的目标 3 没写物品显示名「" + chip + "」，玩家照引导搜不到");
            String seed = languageValue(language, "block.arsenalgraft.rift_mechanical_altar");
            assertTrue(languageValue(language, "objective.arsenalgraft.3.body").contains(seed),
                    () -> language + " 的目标 3 没写种核的物品显示名「" + seed + "」，玩家照引导搜不到");
        }
    }

    private static String languageValue(String language, String key) throws IOException {
        Path file = ROOT.resolve("src/main/resources/assets/arsenalgraft/lang/" + language + ".json");
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            assertTrue(root.has(key), () -> language + " 缺少语言键 " + key);
            return root.get(key).getAsString();
        }
    }

    private static Set<String> javaReferencedKeys() throws IOException {
        Set<String> keys = new TreeSet<>();
        Path javaRoot = ROOT.resolve("src/main/java");
        try (Stream<Path> files = Files.walk(javaRoot)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher matcher = ARSENAL_KEY.matcher(source);
                while (matcher.find()) {
                    String key = matcher.group(1);
                    if (!key.endsWith(".")) keys.add(key);
                }
            }
        }
        return keys;
    }

    private static Set<String> missing(Set<String> expected, Set<String> actual) {
        Set<String> missing = new TreeSet<>(expected);
        missing.removeAll(actual);
        return missing;
    }
}
