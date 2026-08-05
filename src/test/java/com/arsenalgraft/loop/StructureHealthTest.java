package com.arsenalgraft.loop;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.data.ModificationDataLoader;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 结构健康度:组合/决策/反馈/闭环/路线/反燕麦片的数量基线断言。 */
class StructureHealthTest {
    private static final List<ModificationTemplate> TEMPLATES = new ArrayList<>();

    @BeforeAll
    static void loadAll() {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        Path dir = root.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications");
        try (var stream = Files.list(dir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
                JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                ModificationTemplate template = ModificationDataLoader.parseTemplate(id, json);
                if (template != null) {
                    TEMPLATES.add(template);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load templates", e);
        }
    }

    @Test
    void comboDepthMeetsThreshold() {
        int sensors = countRole(BodyOrganRole.SENSOR);
        int actuators = countRole(BodyOrganRole.ACTUATOR);
        int reservoirs = countRole(BodyOrganRole.RESERVOIR);
        long chains = (long) sensors * actuators * reservoirs;
        assertTrue(chains >= 50,
                "有效组合链过少: " + sensors + "感知×" + actuators + "执行×" + reservoirs
                        + "储库 = " + chains + " < 50");
    }

    @Test
    void decisionDensityMeetsThreshold() {
        int n = TEMPLATES.size();
        long total = 0;
        for (int k = 1; k <= Math.min(5, n); k++) {
            total += choose(n, k);
        }
        assertTrue(total >= 10000,
                "构筑数过少: " + n + " 模板选 1-5 = " + total + " < 10000");
    }

    @Test
    void feedbackDensityMeetsThreshold() {
        int withFeedback = 0;
        for (ModificationTemplate t : TEMPLATES) {
            ModificationBodyProfile p = t.getBodyProfile();
            boolean feedback = p.outputs().stream()
                    .anyMatch(com.arsenalgraft.client.gui.SignalIcons::isCombatFeedback);
            if (feedback) {
                withFeedback++;
            }
        }
        assertTrue(withFeedback >= TEMPLATES.size() / 2,
                "带战斗反馈的模板过少: " + withFeedback + "/" + TEMPLATES.size() + " < 半");
    }

    @Test
    void loopHasAllRoles() {
        assertTrue(countRole(BodyOrganRole.SENSOR) >= 1, "无感知器官(战斗闭环起点缺失)");
        assertTrue(countRole(BodyOrganRole.ACTUATOR) >= 1, "无执行器官(战斗闭环终点缺失)");
        assertTrue(countRole(BodyOrganRole.RESERVOIR) >= 1, "无储库器官(蓄能环节缺失)");
        assertTrue(countRole(BodyOrganRole.GOVERNOR) >= 1, "无抑制器官(代价管理缺失)");
    }

    @Test
    void eachRouteHasPlayableContent() {
        var routes = new java.util.HashMap<String, int[]>();
        for (ModificationTemplate t : TEMPLATES) {
            String route = t.getBodyProfile().route().id();
            routes.computeIfAbsent(route, k -> new int[2]);
            BodyOrganRole role = t.getBodyProfile().role();
            if (role == BodyOrganRole.SENSOR) {
                routes.get(route)[0]++;
            } else if (role == BodyOrganRole.ACTUATOR || role == BodyOrganRole.CONVERTER) {
                routes.get(route)[1]++;
            }
        }
        for (var e : routes.entrySet()) {
            assertTrue(e.getValue()[0] + e.getValue()[1] > 0,
                    "路线 " + e.getKey() + " 既无感知也无执行(无法参与玩法)");
        }
    }

    @Test
    void noPerceptualOatmeal() {
        java.util.Map<String, List<ModificationTemplate>> bySignature = new java.util.HashMap<>();
        for (ModificationTemplate t : TEMPLATES) {
            ModificationBodyProfile p = t.getBodyProfile();
            if (p.listens().isEmpty() && p.outputs().isEmpty()) {
                continue;
            }
            String sig = p.listens().stream().map(BodySignal::id).sorted().toList()
                    + "->" + p.outputs().stream().map(BodySignal::id).sorted().toList()
                    + "|" + t.getComponents().keySet().stream().sorted().toList();
            bySignature.computeIfAbsent(sig, k -> new ArrayList<>()).add(t);
        }
        java.util.List<String> duplicatePairs = new ArrayList<>();
        int duplicateGroups = 0;
        for (var e : bySignature.entrySet()) {
            if (e.getValue().size() > 1) {
                duplicateGroups++;
                duplicatePairs.add(e.getValue().stream().map(t -> t.getId().getPath()).toList().toString());
            }
        }
        assertTrue(duplicateGroups == 0,
                "感知雷同模板组 " + duplicateGroups + " 个: " + duplicatePairs
                        + " — 信号契约与组件都相同的改造是感知雷同,应让它们在信号层有区分");
    }

    private static int countRole(BodyOrganRole role) {
        int count = 0;
        for (ModificationTemplate t : TEMPLATES) {
            if (t.getBodyProfile().role() == role) {
                count++;
            }
        }
        return count;
    }

    private static long choose(int n, int k) {
        long result = 1;
        for (int i = 0; i < k; i++) {
            result = result * (n - i) / (i + 1);
        }
        return result;
    }
}
