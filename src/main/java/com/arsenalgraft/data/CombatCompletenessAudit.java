package com.arsenalgraft.data;

import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PressurePenaltySnapshot;
import com.arsenalgraft.body.PressurePenaltyTable;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.organ.BodyOrganRegistry;
import com.arsenalgraft.body.organ.BodyOrgans;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.PressurePenaltyBehavior;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 战斗体系完备性机械扫描器:跑一次判定 P1-P4,输出分级发现清单 + 汇总。
 *
 * <p>用法:./gradlew combatAudit。退出码 0=判定通过,1=存在 ERROR 级缺陷。像静态分析
 * 工具扫"是不是屎山"一样,把"战斗体系完不完备"变成可随时重跑的判定。</p>
 */
public final class CombatCompletenessAudit {

    private enum Level { ERROR, WARN, INFO }

    private record Finding(Level level, String code, String message) {
    }

    /** 玩家侧信号产生者(代码审计结论)。 */
    private static final Map<String, List<String>> PRODUCERS = Map.ofEntries(
            Map.entry("target_lock", List.of("magic_targeting")),
            Map.entry("threat_score", List.of("magic_targeting")),
            Map.entry("vibration_map", List.of("vibration_sense")),
            Map.entry("incoming_projectile", List.of("threat_prediction")),
            Map.entry("incoming_attack", List.of("threat_prediction")),
            Map.entry("attack_request", List.of("limb_source")),
            Map.entry("cast_request", List.of("void_aspect")),
            Map.entry("parry_request", List.of("shield_parry")),
            Map.entry("secondary_attack", List.of("heat_reactor")),
            Map.entry("free_limb", List.of("limb_source")),
            Map.entry("grip_state", List.of("grip_sense")),
            Map.entry("spell_channel_ready", List.of("spell_channels")),
            Map.entry("signal_variable", List.of("copper_lamp")),
            Map.entry("impact_absorbed", List.of("shield_parry")),
            Map.entry("stored_impact", List.of("kinetic_store")),
            Map.entry("spell_signature", List.of("void_aspect_cast")),
            Map.entry("kinetic_output", List.of("smash_mine")),
            Map.entry("biomass", List.of("devour_mine")),
            Map.entry("phase_charge", List.of("phase_mine")),
            Map.entry("heat", List.of("heat_reactor", "smash_mine", "flywheel", "body_load")),
            Map.entry("rejection", List.of("body_load")),
            Map.entry("arcane_pressure", List.of("void_aspect_cast", "hex_core", "body_load")),
            Map.entry("neural_overload", List.of("copper_lamp", "body_load")),
            Map.entry("cooling", List.of("governor")),
            Map.entry("suppression", List.of("governor")),
            Map.entry("stabilizing", List.of("governor")),
            Map.entry("diagnostic_trace", List.of("copper_lamp")),
            Map.entry("combat_stance", List.of("stance_sense"))
    );

    /** 玩家侧信号消费者(代码审计结论;含压力惩罚行为消费端)。 */
    private static final Map<String, List<String>> CONSUMERS = Map.ofEntries(
            Map.entry("target_lock", List.of("mechanical_arm", "shield_arm", "void_aspect", "combat_intel")),
            Map.entry("threat_score", List.of("variable_stack")),
            Map.entry("vibration_map", List.of("variable_stack")),
            Map.entry("incoming_projectile", List.of("shield_parry", "bone_stethoscope")),
            Map.entry("incoming_attack", List.of("shield_parry", "copper_lamp", "regen")),
            Map.entry("attack_request", List.of("mechanical_arm", "combat_intel", "flywheel")),
            Map.entry("cast_request", List.of("void_aspect", "hex_core")),
            Map.entry("parry_request", List.of("flywheel")),
            Map.entry("secondary_attack", List.of("heat_reactor", "stored_impact")),
            Map.entry("free_limb", List.of("combat_intel", "flywheel")),
            Map.entry("grip_state", List.of("mechanical_arm", "heterograft")),
            Map.entry("spell_channel_ready", List.of("void_aspect")),
            Map.entry("signal_variable", List.of("copper_lamp")),
            Map.entry("impact_absorbed", List.of("kinetic_store")),
            Map.entry("stored_impact", List.of("stored_impact_mod")),
            Map.entry("spell_signature", List.of("echo_chamber", "hex_core")),
            Map.entry("kinetic_output", List.of("mechanical_arm")),
            Map.entry("biomass", List.of("devour_gullet")),
            Map.entry("phase_charge", List.of("arcane_extractor")),
            Map.entry("heat", List.of("copper_lamp", "pressure_penalty", "governor")),
            Map.entry("rejection", List.of("copper_lamp", "pressure_penalty", "governor")),
            Map.entry("arcane_pressure", List.of("rift_runtime", "pressure_penalty", "governor")),
            Map.entry("neural_overload", List.of("copper_lamp", "pressure_penalty")),
            Map.entry("cooling", List.of("hud_feedback")),
            Map.entry("suppression", List.of("hud_feedback", "rift_stabilize")),
            Map.entry("stabilizing", List.of("hud_feedback", "rift_stabilize")),
            Map.entry("diagnostic_trace", List.of("diagnostics")),
            Map.entry("combat_stance", List.of("copper_lamp", "speed_boost", "combat_intel"))
    );

    private static final List<Finding> FINDINGS = new ArrayList<>();

    private CombatCompletenessAudit() {
    }

    public static void main(String[] args) {
        String projectDir = System.getProperty("arsenalgraft.projectDir", ".");
        Path dir = Path.of(projectDir, "src/main/resources/data/arsenalgraft/arsenal_modifications");
        // 独立 JVM 需显式注册器官,CONSEQUENCE 相位才能被扫到。
        BodyOrgans.bootstrap();
        List<TemplateData> templates = loadTemplates(dir);

        auditP1(templates);
        auditP2(templates);
        auditP3(templates);
        auditP4(templates);

        report();
        System.exit(hasError() ? 1 : 0);
    }

    // ==================== P1 因果闭环 ====================

    private static void auditP1(List<TemplateData> templates) {
        boolean consequenceHasPenalty = BodyOrganRegistry.forPhase(BodyTickPhase.CONSEQUENCE).stream()
                .anyMatch(behavior -> behavior instanceof PressurePenaltyBehavior);
        boolean tableCoversAll = true;
        for (BodyPressure pressure : BodyPressure.values()) {
            if (!PressurePenaltyTable.handles(pressure)) {
                tableCoversAll = false;
                FINDINGS.add(new Finding(Level.ERROR, "P1",
                        pressure.id() + " 压力无惩罚消费端(压力回路断开)"));
            }
        }
        if (!consequenceHasPenalty) {
            FINDINGS.add(new Finding(Level.ERROR, "P1",
                    "CONSEQUENCE 相位未挂载 PressurePenaltyBehavior"));
        }
        if (consequenceHasPenalty && tableCoversAll) {
            FINDINGS.add(new Finding(Level.INFO, "P1",
                    "4 压力均有行为惩罚消费端,压力回路闭合"));
        }
    }

    // ==================== P2 无死信号 ====================

    private static void auditP2(List<TemplateData> templates) {
        for (Map.Entry<String, List<String>> e : PRODUCERS.entrySet()) {
            String signal = e.getKey();
            boolean noProducer = e.getValue().isEmpty();
            boolean noConsumer = CONSUMERS.getOrDefault(signal, List.of()).isEmpty();
            if (noProducer || noConsumer) {
                FINDINGS.add(new Finding(Level.ERROR, "P2",
                        "信号 " + signal + " 玩家侧"
                                + (noProducer ? "无产生者" : "") + (noConsumer ? "无消费者" : "")));
            }
        }
        for (TemplateData t : templates) {
            for (BodySignal signal : t.profile.outputs()) {
                if (!CONSUMERS.containsKey(signal.id()) || CONSUMERS.get(signal.id()).isEmpty()) {
                    FINDINGS.add(new Finding(Level.WARN, "P2",
                            "模板 " + t.name + " 输出 " + signal.id() + " 在玩家侧无已知消费者"));
                }
            }
        }
        if (FINDINGS.stream().noneMatch(f -> f.level() == Level.ERROR && f.code().equals("P2"))) {
            FINDINGS.add(new Finding(Level.INFO, "P2", "28 信号均有产生者与消费者,无死信号"));
        }
    }

    // ==================== P3 构筑非支配 ====================

    private static void auditP3(List<TemplateData> templates) {
        List<String> dominated = new ArrayList<>();
        for (TemplateData x : templates) {
            for (TemplateData y : templates) {
                if (x == y || x.profile.route() != y.profile.route()
                        || x.profile.role() != y.profile.role()) {
                    continue;
                }
                if (dominates(x, y)) {
                    dominated.add(x.name + " 支配 " + y.name);
                }
            }
        }
        if (dominated.isEmpty()) {
            FINDINGS.add(new Finding(Level.INFO, "P3", "同 route+role 内无 Pareto 支配"));
        } else {
            for (String d : dominated) {
                FINDINGS.add(new Finding(Level.WARN, "P3",
                        "支配对: " + d + " — 特征仅 body 契约,components 玩法价值未量化,需人工复核"));
            }
        }
    }

    // ==================== P4 压力梯度 ====================

    private static void auditP4(List<TemplateData> templates) {
        boolean valid = true;
        for (BodyPressure pressure : BodyPressure.values()) {
            PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(pressure);
            if (penalty == null || !(penalty.softThreshold() > 0.0
                    && penalty.softThreshold() < penalty.hardThreshold())) {
                valid = false;
                FINDINGS.add(new Finding(Level.ERROR, "P4",
                        pressure.id() + " 软/硬阈值无效"));
                continue;
            }
            double previous = Double.NEGATIVE_INFINITY;
            for (double s = 0.0; s <= 6.0; s += 0.25) {
                var network = new com.arsenalgraft.body.BodySignalNetwork();
                writePressure(network, pressure, s);
                PressurePenaltySnapshot snapshot =
                        PlayerBodySignalRuntime.summarizePressurePenalties(network);
                double intensity = snapshot.totalIntensity();
                if (intensity + 1e-9 < previous) {
                    valid = false;
                    FINDINGS.add(new Finding(Level.ERROR, "P4",
                            pressure.id() + " 惩罚强度在 " + s + " 处回退"));
                    break;
                }
                previous = intensity;
            }
        }
        if (valid) {
            FINDINGS.add(new Finding(Level.INFO, "P4",
                    "4 压力惩罚强度单调非减,软/硬档有效"));
        }
    }

    // ==================== 工具 ====================

    private record TemplateData(String name, ModificationBodyProfile profile, int chipCost) {
    }

    private static List<TemplateData> loadTemplates(Path dir) {
        List<TemplateData> result = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject json = JsonParser.parseString(
                        Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                ModificationBodyProfile profile = json.has("body")
                        ? ModificationBodyProfile.fromJson(json.getAsJsonObject("body"))
                        : ModificationBodyProfile.EMPTY;
                int cost = json.has("chipCost") ? json.get("chipCost").getAsInt() : 1;
                result.add(new TemplateData(file.getFileName().toString().replace(".json", ""),
                        profile, cost));
            }
        } catch (Exception e) {
            FINDINGS.add(new Finding(Level.ERROR, "LOAD", "读取模板失败: " + e.getMessage()));
        }
        return result;
    }

    private static boolean dominates(TemplateData x, TemplateData y) {
        int xSignals = x.profile.listens().size() + x.profile.outputs().size();
        int ySignals = y.profile.listens().size() + y.profile.outputs().size();
        int xRelief = x.profile.governors().values().stream().mapToInt(Integer::intValue).sum();
        int yRelief = y.profile.governors().values().stream().mapToInt(Integer::intValue).sum();
        int xUsage = x.profile.resources().values().stream().mapToInt(Integer::intValue).sum();
        int yUsage = y.profile.resources().values().stream().mapToInt(Integer::intValue).sum();
        boolean noWorse = xSignals >= ySignals && xRelief >= yRelief
                && xUsage <= yUsage && x.chipCost <= y.chipCost;
        boolean strictly = xSignals > ySignals || xRelief > yRelief
                || xUsage < yUsage || x.chipCost < y.chipCost;
        return noWorse && strictly;
    }

    private static void writePressure(com.arsenalgraft.body.BodySignalNetwork network,
                                      BodyPressure pressure, double strength) {
        if (strength <= 0.0) {
            network.clear(pressure.signal());
            return;
        }
        if (pressure.signal().lifecycle() == com.arsenalgraft.body.BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(pressure.signal(), strength, "audit", pressure.id());
        } else {
            network.setState(pressure.signal(), strength, "audit", pressure.id());
        }
    }

    private static boolean hasError() {
        return FINDINGS.stream().anyMatch(f -> f.level() == Level.ERROR);
    }

    private static void report() {
        System.out.println("=== Arsenal Graft 战斗体系完备性判定 ===");
        for (Level level : List.of(Level.ERROR, Level.WARN, Level.INFO)) {
            for (Finding f : FINDINGS) {
                if (f.level() == level) {
                    System.out.printf("[%s] [%s] %s%n", level, f.code(), f.message());
                }
            }
        }
        System.out.println();
        System.out.println("=== 判定汇总 ===");
        for (String code : List.of("P1", "P2", "P3", "P4")) {
            boolean error = FINDINGS.stream().anyMatch(f -> f.code().equals(code) && f.level() == Level.ERROR);
            System.out.printf("  %s %s%n", code, error ? "FAIL" : "PASS");
        }
        System.out.println(hasError() ? "判定: 不完备(存在 ERROR 级缺陷)" : "判定: 完备");
    }
}
