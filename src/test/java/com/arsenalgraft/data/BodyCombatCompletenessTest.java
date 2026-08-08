package com.arsenalgraft.data;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.PressurePenaltySnapshot;
import com.arsenalgraft.body.PressurePenaltyTable;
import com.arsenalgraft.body.organ.BodyOrganRegistry;
import com.arsenalgraft.body.organ.BodyOrgans;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.OrganBehavior;
import com.arsenalgraft.body.organ.PressurePenaltyBehavior;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 战斗体系完备性:压力回路闭合/构筑非支配/压力梯度/无死输出的结构性断言。
 *
 * <p>依据(Machinations 反馈回路判据 + 传递式平衡定理):闭合的惩罚回路 = 每个压力信号
 * 必有行为消费端;构筑体系成立 = 无严格支配(更强不许更便宜)、每个选项有存在理由。</p>
 */
class BodyCombatCompletenessTest {
    private static final Path MODIFICATION_DATA = Path.of(
            System.getProperty("arsenalgraft.projectDir", "."),
            "src/main/resources/data/arsenalgraft/arsenal_modifications");

    private static final List<ModificationTemplate> TEMPLATES = new ArrayList<>();

    /** 明确豁免的支配对:价值在 components/consumes 而非 body 契约的模板。
     * 本测试特征只量化 body 契约(信号/资源/governor/成本),这些模板的差异化玩法
     * 在 components(武器栏/盾牌/施法核/货币转换)上,body 契约近似是正常现象。 */
    private static final Set<String> DOMINANCE_ALLOWLIST = Set.of(
            "mechanical_arm",    // 3 格武器栏多武器玩法,被 combat_intelligence(自动索敌)在 body 契约上"支配"
            "shield_arm",        // 盾牌栏+护盾技能,被 combat_intelligence 在 body 契约上"支配"
            "arcane_extractor"   // 产压缩结构货币的转换器,被 hex_core_custom(施法核)在 body 契约上"支配"
    );

    /** 非压力信号在玩家侧的已知消费者(信号→消费器官/机制)。 */
    private static final Set<BodySignal> CONSUMED_BY_PLAYER = EnumSet.of(
            BodySignal.TARGET_LOCK,        // MagicTargetingController.recordTargetLock → 战斗目标
            BodySignal.THREAT_SCORE,       // 同上
            BodySignal.INCOMING_ATTACK,    // BodyDefenseSignalHandler / ThreatPrediction
            BodySignal.INCOMING_PROJECTILE,// 同上
            BodySignal.ATTACK_REQUEST,     // MechanicalLimbAttackSource / CombatIntelligenceController
            BodySignal.SECONDARY_ATTACK,   // MechanicalHeatReactor / StoredImpactFollowUp
            BodySignal.FREE_LIMB,          // MechanicalLimbAttackSource
            BodySignal.CAST_REQUEST,       // VoidAspectCastSource
            BodySignal.SPELL_CHANNEL_READY,// VoidAspectCastSource / recordSpellChannels
            BodySignal.SPELL_SIGNATURE,    // ArcanePressureCastReactor / EchoChamberCastReactor
            BodySignal.STORED_IMPACT,      // StoredImpactAttackModifier / consumeStoredImpact
            BodySignal.IMPACT_ABSORBED,    // ShieldParryModifier / KineticStoreReactor
            BodySignal.PARRY_REQUEST,      // ShieldParryModifier
            BodySignal.SIGNAL_VARIABLE,    // CopperLampMemoryBehavior
            BodySignal.DIAGNOSTIC_TRACE,   // CopperLampMemoryBehavior
            BodySignal.COOLING,            // GovernorBehavior 脉冲 → 客户端 HUD 反馈
            BodySignal.SUPPRESSION,        // 同上
            BodySignal.STABILIZING,        // 同上 + RiftRitualRuntime.stabilize
            BodySignal.KINETIC_OUTPUT,     // MechanicalSmashMineOrgan 货币
            BodySignal.BIOMASS,            // FleshDevourMineOrgan 货币
            BodySignal.PHASE_CHARGE,       // MagicPhaseExtractMineOrgan 货币
            BodySignal.GRIP_STATE,         // GripStateSenseBehavior → mechanical_arm 监听
            BodySignal.VIBRATION_MAP,      // VibrationSenseBehavior → variable_neural_stack 监听
            BodySignal.COMBAT_STANCE       // CombatStanceSenseBehavior → copper_lamp 锁存
    );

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
        BodyOrgans.bootstrap();
    }

    // ============ 压力回路闭合 ============

    @Test
    void everyPressureHasConsequenceConsumer() {
        // 压力信号的强制行为消费端 = 惩罚表;CONSEQUENCE 相位必须挂载压力惩罚行为。
        EnumSet<BodySignal> consequenceHandled = EnumSet.noneOf(BodySignal.class);
        for (OrganBehavior behavior : BodyOrganRegistry.forPhase(BodyTickPhase.CONSEQUENCE)) {
            if (behavior instanceof PressurePenaltyBehavior) {
                consequenceHandled.addAll(PressurePenaltyTable.handledPressureSignals());
            }
        }
        for (BodyPressure pressure : BodyPressure.values()) {
            assertTrue(PressurePenaltyTable.handles(pressure),
                    pressure.id() + " 无惩罚消费端(压力回路断开)");
            assertTrue(consequenceHandled.contains(pressure.signal()),
                    pressure.id() + " 未挂载到 CONSEQUENCE 相位惩罚行为");
        }
    }

    // ============ 构筑非支配 ============

    @Test
    void noTemplateIsParetoDominatedWithinRouteAndRole() {
        List<String> dominated = new ArrayList<>();
        for (ModificationTemplate x : TEMPLATES) {
            for (ModificationTemplate y : TEMPLATES) {
                if (x == y || DOMINANCE_ALLOWLIST.contains(x.getId().getPath())
                        || DOMINANCE_ALLOWLIST.contains(y.getId().getPath())) {
                    continue;
                }
                ModificationBodyProfile px = x.getBodyProfile();
                ModificationBodyProfile py = y.getBodyProfile();
                if (px.route() != py.route() || px.role() != py.role()) {
                    continue; // 不同路线/角色做不同工作,不算替代品
                }
                if (dominates(x, y)) {
                    dominated.add(x.getId().getPath() + " 支配 " + y.getId().getPath());
                }
            }
        }
        assertTrue(dominated.isEmpty(),
                "存在严格支配(免费午餐): " + dominated
                        + " — 更强不许更便宜,违反传递式平衡定理");
    }

    // ============ 压力梯度 ============

    @Test
    void everyPressureHasSoftAndHardTier() {
        for (BodyPressure pressure : BodyPressure.values()) {
            PressurePenaltyTable.Penalty penalty = PressurePenaltyTable.penalty(pressure);
            assertTrue(penalty != null, pressure.id() + " 缺惩罚定义");
            assertTrue(penalty.softThreshold() > 0.0
                            && penalty.softThreshold() < penalty.hardThreshold(),
                    pressure.id() + " 软/硬阈值无效: soft=" + penalty.softThreshold()
                            + " hard=" + penalty.hardThreshold());
        }
    }

    @Test
    void penaltyIntensityIsMonotonicInPressure() {
        for (BodyPressure pressure : BodyPressure.values()) {
            double previous = Double.NEGATIVE_INFINITY;
            for (double strength = 0.0; strength <= 6.0; strength += 0.25) {
                BodySignalNetwork network = new BodySignalNetwork();
                writePressure(network, pressure, strength);
                PressurePenaltySnapshot snapshot =
                        PlayerBodySignalRuntime.summarizePressurePenalties(network);
                double intensity = snapshot.totalIntensity();
                assertTrue(intensity + 1e-9 >= previous,
                        pressure.id() + " 惩罚强度在 " + strength + " 处回退: "
                                + previous + " -> " + intensity);
                previous = intensity;
            }
        }
    }

    // ============ 无死输出 ============

    @Test
    void everyDeclaredOutputHasPlayerSideConsumer() throws Exception {
        Set<BodySignal> consumers = EnumSet.copyOf(CONSUMED_BY_PLAYER);
        consumers.addAll(PressurePenaltyTable.handledPressureSignals());
        Set<String> missing = new TreeSet<>();
        for (ModificationTemplate template : TEMPLATES) {
            for (BodySignal signal : template.getBodyProfile().outputs()) {
                if (!consumers.contains(signal)) {
                    missing.add(signal.id() + " declared by " + template.getId().getPath());
                }
            }
        }
        assertTrue(missing.isEmpty(), "玩家侧无消费者的死输出: " + missing);
    }

    // ============ 回归:压力惩罚在流水线内生效 ============

    @Test
    void pressurePenaltyRunsInsideConsequencePhase() {
        assertTrue(BodyOrganRegistry.forPhase(BodyTickPhase.CONSEQUENCE).stream()
                        .anyMatch(behavior -> behavior instanceof PressurePenaltyBehavior),
                "PressurePenaltyBehavior 未注册到 CONSEQUENCE 相位");
        // 相位顺序:感知→中枢→执行→调节→后果→衰减。惩罚(后果)必须在 GOVERN(调节)之后,
        // 这样 Governor 先泄压,惩罚算的是泄压后的净压力。
        List<BodyTickPhase> order = java.util.Arrays.stream(BodyTickPhase.values()).toList();
        assertTrue(order.indexOf(BodyTickPhase.GOVERN) < order.indexOf(BodyTickPhase.CONSEQUENCE),
                "CONSEQUENCE 必须在 GOVERN 之后");
        assertTrue(order.indexOf(BodyTickPhase.CONSEQUENCE) < order.indexOf(BodyTickPhase.DECAY),
                "CONSEQUENCE 必须在 DECAY 之前");
    }

    // ============ 工具 ============

    private static boolean dominates(ModificationTemplate x, ModificationTemplate y) {
        ModificationBodyProfile px = x.getBodyProfile();
        ModificationBodyProfile py = y.getBodyProfile();
        int xSignals = px.listens().size() + px.outputs().size();
        int ySignals = py.listens().size() + py.outputs().size();
        int xRelief = px.governors().values().stream().mapToInt(Integer::intValue).sum();
        int yRelief = py.governors().values().stream().mapToInt(Integer::intValue).sum();
        int xUsage = px.resources().values().stream().mapToInt(Integer::intValue).sum();
        int yUsage = py.resources().values().stream().mapToInt(Integer::intValue).sum();
        int xCost = x.getChipCost();
        int yCost = y.getChipCost();

        boolean noWorse = xSignals >= ySignals && xRelief >= yRelief
                && xUsage <= yUsage && xCost <= yCost;
        boolean strictlyBetter = xSignals > ySignals || xRelief > yRelief
                || xUsage < yUsage || xCost < yCost;
        return noWorse && strictlyBetter;
    }

    private static void writePressure(BodySignalNetwork network, BodyPressure pressure, double strength) {
        if (strength <= 0.0) {
            network.clear(pressure.signal());
            return;
        }
        if (pressure.signal().lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(pressure.signal(), strength, "validation", pressure.id());
        } else {
            network.setState(pressure.signal(), strength, "validation", pressure.id());
        }
    }

    private static Map<BodySignal, Set<String>> declaredOutputs() throws Exception {
        Map<BodySignal, Set<String>> outputs = new EnumMap<>(BodySignal.class);
        try (var files = Files.list(MODIFICATION_DATA)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                JsonObject body = read(file).getAsJsonObject("body");
                if (body == null || !body.has("outputs") || !body.get("outputs").isJsonArray()) {
                    continue;
                }
                for (JsonElement element : body.getAsJsonArray("outputs")) {
                    BodySignal signal = BodySignal.fromId(element.getAsString());
                    outputs.computeIfAbsent(signal, ignored -> new TreeSet<>())
                            .add(file.getFileName().toString());
                }
            }
        }
        return outputs;
    }

    private static JsonObject read(Path file) throws java.io.IOException {
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
