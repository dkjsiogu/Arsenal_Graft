package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.data.ModificationDataLoader;
import com.arsenalgraft.synergy.SynergyDataLoader;
import com.arsenalgraft.synergy.SynergyRegistry;
import com.arsenalgraft.synergy.SynergyRule;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 从磁盘加载真实改造模板 + 协同规则，供模拟器使用。
 *
 * <p>复用 {@link ModificationDataLoader#parseTemplate}（public static，纯 JUnit 可跑），
 * 与 ContractIntegrityTest 的 projectDir 模式一致；协同经 {@link #applySynergies} 喂给
 * {@link SynergyDataLoader}（protected apply，子类暴露）。</p>
 */
public final class SimDataLoader {

    private SimDataLoader() {
    }

    /** 读取 src/main/resources 下的全部改造模板（真实 30 个，不注册进 ModificationRegistry）。 */
    public static List<ModificationTemplate> loadTemplates() {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        Path dir = root.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications");
        List<ModificationTemplate> templates = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
                JsonElement json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                ModificationTemplate template = ModificationDataLoader.parseTemplate(id, json.getAsJsonObject());
                if (template != null) {
                    templates.add(template);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("加载改造模板失败: " + dir, e);
        }
        templates.sort((a, b) -> a.getId().getPath().compareTo(b.getId().getPath()));
        return templates;
    }

    /** 把磁盘 synergies.json 加载进 SynergyRegistry（真实 6 条规则）。 */
    public static void applySynergies() {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        Path file = root.resolve("src/main/resources/data/arsenalgraft/arsenal_synergies/synergies.json");
        try {
            JsonElement json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            Map<ResourceLocation, JsonElement> data = Map.of(
                    ResourceLocation.fromNamespaceAndPath("arsenalgraft", "synergies"), json);
            SynergyDataLoader.loadData(data);
        } catch (Exception e) {
            throw new IllegalStateException("加载协同规则失败: " + file, e);
        }
    }

    /** 现存的协同规则（apply 之后）。 */
    public static List<SynergyRule> synergies() {
        return SynergyRegistry.all();
    }
}
