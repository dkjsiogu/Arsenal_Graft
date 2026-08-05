package com.arsenalgraft.data;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 契约完整性:可发现/可理解/有反馈/不悬空的数量断言。 */
class ContractIntegrityTest {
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

    // ============ 可发现:每个模板有名字 + 有材料来源 ============

    @Test
    void everyTemplateHasDisplayName() {
        for (ModificationTemplate t : TEMPLATES) {
            assertFalse(t.getDisplayName().getString().isBlank(), t.getId() + " 必须有中文名");
        }
    }

    @Test
    void everyTemplateHasCostOrRequirement() {
        for (ModificationTemplate t : TEMPLATES) {
            assertTrue(t.getChipCost() > 0 || !t.getRequirements().isEmpty(),
                    t.getId() + " 必须有 chipCost 或材料门槛(否则无法定价)");
        }
    }

    // ============ 可理解:每个信号有中文翻译 ============

    @Test
    void everyDeclaredSignalHasTranslation() {
        for (ModificationTemplate t : TEMPLATES) {
            ModificationBodyProfile p = t.getBodyProfile();
            for (BodySignal s : p.listens()) {
                assertNotNull(s.translationKey(), t.getId() + " 声明的 listens 信号缺翻译: " + s.id());
            }
            for (BodySignal s : p.outputs()) {
                assertNotNull(s.translationKey(), t.getId() + " 声明的 outputs 信号缺翻译: " + s.id());
            }
        }
    }

    // ============ 有反馈:信号不悬空,感知→执行链成立 ============

    @Test
    void everyDeclaredSignalIsARealSignal() {
        for (ModificationTemplate t : TEMPLATES) {
            ModificationBodyProfile p = t.getBodyProfile();
            for (BodySignal s : p.listens()) {
                assertEquals(s, BodySignal.fromId(s.id()), t.getId() + " listens " + s.id() + " 不在枚举");
            }
            for (BodySignal s : p.outputs()) {
                assertEquals(s, BodySignal.fromId(s.id()), t.getId() + " outputs " + s.id() + " 不在枚举");
            }
        }
    }

    @Test
    void everyTemplateHasInputOrOutput() {
        for (ModificationTemplate t : TEMPLATES) {
            ModificationBodyProfile p = t.getBodyProfile();
            assertTrue(!p.listens().isEmpty() || !p.outputs().isEmpty() || !p.governors().isEmpty(),
                    t.getId() + " body 契约全空(既不感知也不执行也不抑制)");
        }
    }

    @Test
    void sensorTemplatesOutputCombatSignal() {
        for (ModificationTemplate t : TEMPLATES) {
            if (t.getBodyProfile().role() != com.arsenalgraft.body.BodyOrganRole.SENSOR) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            assertTrue(p.outputs().contains(BodySignal.TARGET_LOCK)
                            || p.outputs().contains(BodySignal.THREAT_SCORE)
                            || p.outputs().contains(BodySignal.VIBRATION_MAP),
                    t.getId() + " Sensor 必须输出 target_lock/threat/vibration(否则装了无法索敌)");
        }
    }

    @Test
    void governorTemplatesRelieveTheirPressure() {
        for (ModificationTemplate t : TEMPLATES) {
            if (t.getBodyProfile().role() != com.arsenalgraft.body.BodyOrganRole.GOVERNOR) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            assertFalse(p.governors().isEmpty(), t.getId() + " Governor 必须声明 governors(削减压力)");
            assertTrue(!p.outputs().isEmpty(), t.getId() + " Governor 必须输出抑制信号(散热/压制/稳定)");
        }
    }

    @Test
    void highCostTemplatesArePowerful() {
        for (ModificationTemplate t : TEMPLATES) {
            if (t.getChipCost() < 3) {
                continue;
            }
            ModificationBodyProfile p = t.getBodyProfile();
            int signalCount = p.listens().size() + p.outputs().size();
            assertTrue(signalCount >= 2 || !p.resources().isEmpty(),
                    t.getId() + " 高价(≥3)模板信号或资源过少,不值其价");
        }
    }
}
