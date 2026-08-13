package com.arsenalgraft.support;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.data.ModificationDataLoader;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 模板数据测试的**单一装载点**。
 *
 * <p>为什么必须有它:数据卫生测试(契约完整性、结构健康度、生存进度、语言覆盖、游玩闭环)
 * 曾经各自在 {@code @BeforeAll} 里重复"从磁盘遍历全部 {@code arsenal_modifications/*.json}
 * 并解析"这段循环——五份逐字相同的装载代码,装 75 个模板跑五遍,而且其中一份还把模板
 * 灌进全局 {@link com.arsenalgraft.api.ModificationRegistry} 造成测试顺序污染。
 * 新测试一律从这里装载;禁止再造一个遍历全部模板的 {@code @BeforeAll}。</p>
 *
 * <p>读取路径来自 Gradle 注入的 {@code arsenalgraft.projectDir} 属性(见 build.gradle
 * {@code test { systemProperty ... }}),单测里永远测的是**发布进 jar 的那份数据**,
 * 不是测试内另抄的副本。</p>
 */
public final class TemplateTestSupport {

    private TemplateTestSupport() {
    }

    /** 仓库根目录(Gradle test 任务注入)。 */
    public static Path projectRoot() {
        return Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath();
    }

    /** 发布模板目录。 */
    public static Path templatesDir() {
        return projectRoot().resolve(
                "src/main/resources/data/arsenalgraft/arsenal_modifications");
    }

    /** 读某个模板的**原始文本**(字符串 contains 断言用,Gson 序列化会改写空白)。 */
    public static String templateJsonRaw(String name) {
        try {
            return Files.readString(templatesDir().resolve(name + ".json"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读不到模板 " + name + ".json", e);
        }
    }

    /** 读某个模板的原始 JSON。 */
    public static JsonObject templateJson(String name) {
        try {
            return JsonParser.parseString(Files.readString(
                    templatesDir().resolve(name + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException("读不到模板 " + name + ".json", e);
        }
    }

    /** 装载全部发布模板(解析失败的模板跳过,与游戏数据包加载口径一致)。 */
    public static List<ModificationTemplate> loadAllTemplates() {
        List<ModificationTemplate> templates = new ArrayList<>();
        try (Stream<Path> stream = Files.list(templatesDir())) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
                JsonObject json = JsonParser.parseString(
                        Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                ModificationTemplate template = ModificationDataLoader.parseTemplate(id, json);
                if (template != null) {
                    templates.add(template);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("读不到模板目录: " + templatesDir(), e);
        }
        return templates;
    }

    /** 按名装载单个模板(不存在或解析失败时抛异常——测试不该静默拿到 null)。 */
    public static ModificationTemplate loadTemplate(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
        ModificationTemplate template = ModificationDataLoader.parseTemplate(id, templateJson(name));
        if (template == null) {
            throw new IllegalStateException("模板 " + name + " 解析失败");
        }
        return template;
    }

    /** 把某个模板的 {@code rules} 数组解析成规则(规则语言语义测试的装载点)。 */
    public static List<BodyRule> parseTemplateRules(String name) {
        return RuleParser.parseRules(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", name), templateJson(name));
    }

    /** 配方文件是否存在(游玩闭环断言用)。 */
    public static boolean recipeExists(String namespace, String path) {
        return Files.exists(projectRoot().resolve(
                "src/main/resources/data/" + namespace + "/recipe/" + path + ".json"));
    }
}
