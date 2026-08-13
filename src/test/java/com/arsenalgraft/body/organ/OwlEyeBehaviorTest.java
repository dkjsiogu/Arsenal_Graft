package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 夜枭眼的纯函数锁:{@code OwlEyeBehavior} 里不依赖 Minecraft 的部分全部在这里断言——
 * 时间判定真值表、契约门槛、威胁基线的写/清语义,以及磁盘上发布的模板与 Java 契约一致。
 *
 * <p>为什么必须测真值表而不是"看一眼":夜枭眼的全部存在感就是"13000 ≤ t &lt; 23000
 * 是夜晚"这一条判定。谁把边界写成 {@code <=}、把 {@code 23000} 挪成 {@code 24000},
 * 或者 {@code %} 取模在负数上炸掉,这里就会红。模板契约测试守的是"Java 门槛
 * (恰监听 vibration_map + 恰输出 threat_score)与 owl_eye.json 声明一致"——改了
 * 模板却忘改类,或反过来,装进 jar 的就不是同一个改造了。</p>
 */
class OwlEyeBehaviorTest {

    // ==================== 时间判定真值表 ====================

    @Test
    void nightWindowBoundariesAreInclusiveStartExclusiveEnd() {
        // 13000(19:00)含,23000(05:00)不含。
        assertTrue(OwlEyeBehavior.isNight(13000L), "13000 是夜晚起点(含)");
        assertFalse(OwlEyeBehavior.isNight(12999L), "12999 还是黄昏");
        assertTrue(OwlEyeBehavior.isNight(22999L), "22999 仍是夜晚");
        assertFalse(OwlEyeBehavior.isNight(23000L), "23000 进入黎明(不含)");
    }

    @Test
    void dayHoursAreNotNight() {
        assertFalse(OwlEyeBehavior.isNight(0L), "0 = 06:00 白天");
        assertFalse(OwlEyeBehavior.isNight(6000L), "6000 = 正午");
        assertFalse(OwlEyeBehavior.isNight(12000L), "12000 = 18:00 黄昏");
    }

    @Test
    void nightMidpointIsNight() {
        assertTrue(OwlEyeBehavior.isNight(18000L), "18000 = 午夜");
    }

    @Test
    void dayTimeWrapsAcrossMidnightBoundary() {
        // 世界日时间跨天累计:24000 + 13000 = 第二天夜晚起点。
        assertTrue(OwlEyeBehavior.isNight(37000L), "37000 回绕后仍是夜晚");
        assertTrue(OwlEyeBehavior.isNight(61000L), "61000 = 24000*2 + 13000 回绕后是夜晚");
    }

    @Test
    void negativeDayTimeWrapsWithFloorMod() {
        // Math.floorMod 而不是 %:-1 → 23999(黎明后),-11000 → 13000(夜晚起点)。
        assertFalse(OwlEyeBehavior.isNight(-1L), "-1 回绕到 23999,不是夜晚");
        assertTrue(OwlEyeBehavior.isNight(-11000L), "-11000 回绕到 13000,是夜晚");
    }

    // ==================== 契约门槛 ====================

    @Test
    void contractGateRequiresTheOwlEyeUniquePair() {
        // 夜枭眼:恰一个监听(vibration_map)+ 恰一个输出(threat_score)。
        ModificationBodyProfile owlEye = profile(
                List.of(BodySignal.VIBRATION_MAP), List.of(BodySignal.THREAT_SCORE));
        // 骨听诊器:输出威胁但监听的是来袭/姿态,不是 vibration_map —— 不应满足。
        ModificationBodyProfile stethoscope = profile(
                List.of(BodySignal.INCOMING_ATTACK), List.of(BodySignal.THREAT_SCORE));
        // 变量神经栈:监听 vibration_map 但输出的是诊断/治理信号 —— 不应满足。
        ModificationBodyProfile neuralStack = profile(
                List.of(BodySignal.VIBRATION_MAP), List.of(BodySignal.DIAGNOSTIC_TRACE));
        // 大契约顺带包含这对信号(数量守卫):监听不只一项 —— 不应满足。
        ModificationBodyProfile crowded = profile(
                List.of(BodySignal.VIBRATION_MAP, BodySignal.COMBAT_STANCE),
                List.of(BodySignal.THREAT_SCORE));

        assertTrue(OwlEyeBehavior.matchesContract(List.of(owlEye)), "owl_eye 唯一满足门槛");
        assertFalse(OwlEyeBehavior.matchesContract(List.of(stethoscope)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of(neuralStack)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of(crowded)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of()));
    }

    // ==================== 威胁基线的写/清语义 ====================

    @Test
    void nightWritesThreatFloorWhenAbsent() {
        BodySignalNetwork network = new BodySignalNetwork();

        OwlEyeBehavior.applyThreatFloor(network, true);

        BodySignalValue value = network.read(BodySignal.THREAT_SCORE).orElseThrow();
        assertEquals(0.25D, value.strength());
        assertEquals("owl_eye", value.source());
    }

    @Test
    void nightDoesNotClobberRealThreatAssessment() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.THREAT_SCORE, 0.8D, "magic_targeting", "target:42");

        OwlEyeBehavior.applyThreatFloor(network, true);

        BodySignalValue value = network.read(BodySignal.THREAT_SCORE).orElseThrow();
        assertEquals(0.8D, value.strength(), "已有真实威胁不应被基线顶掉");
        assertEquals("magic_targeting", value.source(), "已有真实威胁的溯源不应被改写");
    }

    @Test
    void dawnClearsOnlyOwnContribution() {
        // 白天 + 最后写入者是自己 → 清掉(天亮就无)。
        BodySignalNetwork own = new BodySignalNetwork();
        own.setState(BodySignal.THREAT_SCORE, 0.25D, "owl_eye", null);
        OwlEyeBehavior.applyThreatFloor(own, false);
        assertFalse(own.has(BodySignal.THREAT_SCORE), "天亮应清掉夜枭眼自己的基线");

        // 白天 + 最后写入者是别人 → 不动。
        BodySignalNetwork foreign = new BodySignalNetwork();
        foreign.setState(BodySignal.THREAT_SCORE, 0.6D, "magic_targeting", "target:7");
        OwlEyeBehavior.applyThreatFloor(foreign, false);
        assertTrue(foreign.has(BodySignal.THREAT_SCORE), "不应清掉别人写的真实威胁");
        assertEquals(0.6D, foreign.read(BodySignal.THREAT_SCORE).orElseThrow().strength());
    }

    // ==================== 磁盘模板与 Java 契约一致 ====================

    @Test
    void shippedTemplateMatchesTheJavaContract() throws IOException {
        JsonObject template = shippedTemplate();

        assertEquals("HEAD", template.get("slotType").getAsString(), "夜枭眼是眼睛,占头部槽位");
        assertEquals(1, template.get("maxInstallCount").getAsInt());
        assertEquals(2, template.get("chipCost").getAsInt(), "chipCost 2 = 早期低存在感定价");
        assertFalse(template.get("requiresAxiomCore").getAsBoolean());

        JsonObject body = template.getAsJsonObject("body");
        assertEquals("sensor", body.get("role").getAsString());
        assertEquals("early", body.get("stage").getAsString());
        JsonArray listens = body.getAsJsonArray("listens");
        JsonArray outputs = body.getAsJsonArray("outputs");
        assertEquals(1, listens.size(), "模板监听契约必须只有一项(Java 门槛的数量守卫)");
        assertEquals(1, outputs.size(), "模板输出契约必须只有一项(Java 门槛的数量守卫)");
        assertTrue(contains(listens, "vibration_map"), "模板必须声明监听 vibration_map(Java 门槛)");
        assertTrue(contains(outputs, "threat_score"), "模板必须声明输出 threat_score(Java 门槛)");

        // 行为全部在 Java 里(时间判定 rules 表达不了),模板不应再挂 rules。
        assertFalse(template.has("rules"), "夜枭眼没有 rules:行为由 OwlEyeBehavior 承担");
        assertNotNull(template.get("tags"), "tags 缺失会断掉 synergy 组合");
        assertTrue(contains(template.getAsJsonArray("tags"), "sensing"), "必须带 sensing 标签(感知系)");
    }

    private static boolean contains(JsonArray array, String value) {
        for (var element : array) {
            if (element.getAsString().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static JsonObject shippedTemplate() throws IOException {
        Path path = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath()
                .resolve("src/main/resources/data/arsenalgraft/arsenal_modifications/owl_eye.json");
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.HYBRID,
                BodyStage.EARLY,
                BodyOrganRole.SENSOR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
