package com.arsenalgraft.support;

import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleParser;
import com.arsenalgraft.rule.RuleRegistries;
import com.arsenalgraft.rule.SharedRuleLoader;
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
 * 把**发布的**共享规则({@code data/arsenalgraft/arsenal_rules/*.json})装进单测。
 *
 * <p>为什么必须读磁盘而不是在测试里另抄一份:一批器官行为已经从 Java 类迁进了这些数据文件
 * (机械攻击的发热与蓄能消耗、盾臂招架与入库、施法奥压、惯性飞轮、放大器通道)。
 * 单测若不加载它们,验证的就是一个"这些行为不存在"的世界;而若在测试里抄一份,
 * 守的就是测试里的副本而不是真进 jar 的数据。</p>
 */
public final class SharedRuleTestSupport {

    private static final Path RULES_DIR = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath()
            .resolve("src/main/resources/data/arsenalgraft/arsenal_rules");

    private SharedRuleTestSupport() {
    }

    /** 加载全部发布的共享规则。可重复调用。 */
    public static void loadShippedRules() {
        RuleRegistries.bootstrap();
        SharedRuleLoader.setForTest(parseShippedRules());
    }

    /** 清空共享规则(验证"没有这条规则时行为确实停掉"的测试用)。 */
    public static void clearRules() {
        SharedRuleLoader.setForTest(List.of());
    }

    private static List<BodyRule> parseShippedRules() {
        List<BodyRule> rules = new ArrayList<>();
        try (Stream<Path> files = Files.list(RULES_DIR)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                JsonObject json = JsonParser.parseString(
                        Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                rules.addAll(RuleParser.parseRules(
                        ResourceLocation.fromNamespaceAndPath("arsenalgraft", name), json));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("读不到共享规则目录: " + RULES_DIR, e);
        }
        return rules;
    }
}
