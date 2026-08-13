package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.data.ModificationDataLoader;
import com.arsenalgraft.api.ModificationTemplate;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 器官行为契约唯一性:跨激活修复(dd89edfb 引入的问题)把消费者行为的门槛从"共享信号"
 * 改为"完整契约签名唯一匹配"。这里锁定:磁盘上每个模板的 (route, role, stage, listens,
 * outputs) 签名必须唯一——一旦未来新增模板与某个行为的门槛签名撞车,测试立即红,
 * 防止"没装该器官却获得其效果"的回归。
 */
class OrganContractUniquenessTest {

    @Test
    void eachTemplateBodySignatureIsUnique() {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        Path dir = root.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications");
        Map<Signature, List<String>> bySignature = new HashMap<>();
        if (!Files.isDirectory(dir)) {
            fail("找不到模板目录: " + dir);
        }
        try (var stream = Files.list(dir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                JsonObject json = JsonParser.parseString(
                        Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                ModificationTemplate template = ModificationDataLoader.parseTemplate(
                        ResourceLocation.fromNamespaceAndPath("arsenalgraft", name), json);
                if (template == null || template.getBodyProfile() == ModificationBodyProfile.EMPTY) {
                    continue;
                }
                ModificationBodyProfile profile = template.getBodyProfile();
                bySignature.computeIfAbsent(new Signature(profile), k -> new ArrayList<>()).add(name);
            }
        } catch (Exception e) {
            fail("加载模板失败: " + e);
        }
        List<String> collisions = new ArrayList<>();
        for (var entry : bySignature.entrySet()) {
            if (entry.getValue().size() > 1) {
                collisions.add(entry.getValue() + " 共享签名 " + entry.getKey());
            }
        }
        assertTrue(collisions.isEmpty(),
                "以下模板 body 契约签名重复——消费者行为(肺囊/骨离合/回响膜/磁石脐/恐惧回声/翼膜)"
                        + "按完整签名门槛唯一匹配,撞车会导致跨激活:\n" + String.join("\n", collisions));
    }

    /** 只保留门槛相关的签名维度。 */
    private record Signature(BodyRoute route, BodyStage stage, BodyOrganRole role,
                             List<com.arsenalgraft.body.BodySignal> listens,
                             List<com.arsenalgraft.body.BodySignal> outputs) {
        Signature(ModificationBodyProfile profile) {
            this(profile.route(), profile.stage(), profile.role(),
                    profile.listens(), profile.outputs());
        }
    }
}
