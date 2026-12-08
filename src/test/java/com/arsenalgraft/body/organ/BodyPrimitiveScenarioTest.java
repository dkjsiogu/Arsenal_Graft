package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.support.TemplateTestSupport;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 器官行为原语的**共享主场**(取代 7 个专属测试类:OwlEye / TidalLung / SilentVeil /
 * VibrationSense / CombatStance / GripState / CopperLamp)。
 *
 * <p>为什么合并:这七个类共享同一骨架——纯函数真值表 + 契约门槛(唯一签名匹配)+
 * 磁盘模板锁,各自重复 profile 构造与模板路径解析。断言逐条继承自原专属类,
 * 真值表(时间窗口/环境折叠/静止阈值/锁存状态机)是器官存在意义的锁,一字未删。</p>
 *
 * <p>{@code EchoThroatTest} 留在 {@code body.event.organ}(EchoThroatBehavior 是包私有,
 * 跨包无法访问);新行为原语测试默认加在这里(见 TestGrowthPolicyTest)。</p>
 */
class BodyPrimitiveScenarioTest {

    // =====================================================================
    // OwlEye 夜枭眼:夜晚时间判定 + 威胁基线写/清
    // =====================================================================

    @Test
    void owlEyeNightWindowBoundariesAreInclusiveStartExclusiveEnd() {
        // 13000(19:00)含,23000(05:00)不含。
        assertTrue(OwlEyeBehavior.isNight(13000L), "13000 是夜晚起点(含)");
        assertFalse(OwlEyeBehavior.isNight(12999L), "12999 还是黄昏");
        assertTrue(OwlEyeBehavior.isNight(22999L), "22999 仍是夜晚");
        assertFalse(OwlEyeBehavior.isNight(23000L), "23000 进入黎明(不含)");
    }

    @Test
    void owlEyeDayHoursAreNotNight() {
        assertFalse(OwlEyeBehavior.isNight(0L), "0 = 06:00 白天");
        assertFalse(OwlEyeBehavior.isNight(6000L), "6000 = 正午");
        assertFalse(OwlEyeBehavior.isNight(12000L), "12000 = 18:00 黄昏");
    }

    @Test
    void owlEyeNightMidpointIsNight() {
        assertTrue(OwlEyeBehavior.isNight(18000L), "18000 = 午夜");
    }

    @Test
    void owlEyeDayTimeWrapsAcrossMidnightBoundary() {
        // 世界日时间跨天累计:24000 + 13000 = 第二天夜晚起点。
        assertTrue(OwlEyeBehavior.isNight(37000L), "37000 回绕后仍是夜晚");
        assertTrue(OwlEyeBehavior.isNight(61000L), "61000 = 24000*2 + 13000 回绕后是夜晚");
    }

    @Test
    void owlEyeNegativeDayTimeWrapsWithFloorMod() {
        // Math.floorMod 而不是 %:-1 → 23999(黎明后),-11000 → 13000(夜晚起点)。
        assertFalse(OwlEyeBehavior.isNight(-1L), "-1 回绕到 23999,不是夜晚");
        assertTrue(OwlEyeBehavior.isNight(-11000L), "-11000 回绕到 13000,是夜晚");
    }

    @Test
    void owlEyeContractGateRequiresTheOwlEyeUniquePair() {
        ModificationBodyProfile owlEye = owlProfile(
                List.of(BodySignal.VIBRATION_MAP), List.of(BodySignal.THREAT_SCORE))
                .withBehavior(OwlEyeBehavior.BEHAVIOR_ID);
        ModificationBodyProfile sameSignalsNoId = owlProfile(
                List.of(BodySignal.VIBRATION_MAP), List.of(BodySignal.THREAT_SCORE));
        ModificationBodyProfile stethoscope = owlProfile(
                List.of(BodySignal.INCOMING_ATTACK), List.of(BodySignal.THREAT_SCORE));
        ModificationBodyProfile neuralStack = owlProfile(
                List.of(BodySignal.VIBRATION_MAP), List.of(BodySignal.DIAGNOSTIC_TRACE));
        ModificationBodyProfile crowded = owlProfile(
                List.of(BodySignal.VIBRATION_MAP, BodySignal.COMBAT_STANCE),
                List.of(BodySignal.THREAT_SCORE));

        assertTrue(OwlEyeBehavior.matchesContract(List.of(owlEye)), "owl_eye 显式行为标识应命中");
        assertFalse(OwlEyeBehavior.matchesContract(List.of(sameSignalsNoId)), "无显式标识不应按信号误命中");
        assertFalse(OwlEyeBehavior.matchesContract(List.of(stethoscope)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of(neuralStack)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of(crowded)));
        assertFalse(OwlEyeBehavior.matchesContract(List.of()));
    }

    @Test
    void owlEyeNightWritesThreatFloorWhenAbsent() {
        BodySignalNetwork network = new BodySignalNetwork();

        OwlEyeBehavior.applyThreatFloor(network, true);

        BodySignalValue value = network.read(BodySignal.THREAT_SCORE).orElseThrow();
        assertEquals(0.25D, value.strength());
        assertEquals("owl_eye", value.source());
    }

    @Test
    void owlEyeNightDoesNotClobberRealThreatAssessment() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.THREAT_SCORE, 0.8D, "magic_targeting", "target:42");

        OwlEyeBehavior.applyThreatFloor(network, true);

        BodySignalValue value = network.read(BodySignal.THREAT_SCORE).orElseThrow();
        assertEquals(0.8D, value.strength(), "已有真实威胁不应被基线顶掉");
        assertEquals("magic_targeting", value.source(), "已有真实威胁的溯源不应被改写");
    }

    @Test
    void owlEyeDawnClearsOnlyOwnContribution() {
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

    @Test
    void owlEyeShippedTemplateMatchesTheJavaContract() {
        JsonObject template = TemplateTestSupport.templateJson("owl_eye");

        assertEquals("HEAD", template.get("slotType").getAsString(), "夜枭眼是眼睛,占头部槽位");
        assertEquals(1, template.get("maxInstallCount").getAsInt());
        assertEquals(2, template.get("chipCost").getAsInt(), "chipCost 2 = 早期低存在感定价");
        assertFalse(template.has("requiresAxiomCore"));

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

    // =====================================================================
    // TidalLung 潮汐肺:环境感知折叠真值表
    // =====================================================================

    @Test
    void tidalLungDryLandIsFullyInactive() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, false, false);

        assertFalse(state.waterBreathing(), "干燥环境不需要供氧");
        assertFalse(state.swimBoost(), "干燥环境没有游泳加速");
        assertEquals(0.0D, state.flow());
        assertFalse(state.active());
    }

    @Test
    void tidalLungSubmergedGetsBreathingSwimAndFullFlow() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(true, true, false);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost());
        assertEquals(1.0D, state.flow(), "完全浸没 = 全潮汐强度");
    }

    @Test
    void tidalLungSurfaceSwimmingGetsSwimBoostButNoBreathing() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, true, false);

        assertFalse(state.waterBreathing(), "水面游泳不需要水下呼吸");
        assertTrue(state.swimBoost());
        assertEquals(0.0D, state.flow());
    }

    @Test
    void tidalLungRainOnLandGetsBreathingButNoSwimBoost() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, false, true);

        assertTrue(state.waterBreathing(), "降雨 = 湿润环境,身体进入潮汐态");
        assertFalse(state.swimBoost(), "陆上降雨绝不套游泳加速(避免雨天走路加速)");
        assertEquals(0.6D, state.flow(), "仅降雨 = 半潮汐强度");
    }

    @Test
    void tidalLungWadingInRainGetsBoth() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, true, true);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost(), "身体已入水,游泳加速生效");
        assertEquals(0.6D, state.flow());
    }

    @Test
    void tidalLungSubmergedInRainStaysAtFullFlow() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(true, true, true);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost());
        assertEquals(1.0D, state.flow(), "浸没优先级最高,降雨不稀释强度");
    }

    @Test
    void tidalLungContractGateRequiresDeclaredTidalFlowOutput() {
        ModificationBodyProfile tidal = tidalProfile(List.of(), List.of(BodySignal.TIDAL_FLOW));
        ModificationBodyProfile unrelated = tidalProfile(
                List.of(BodySignal.COMBAT_STANCE), List.of(BodySignal.THREAT_SCORE));

        assertTrue(TidalLungBehavior.matchesContract(List.of(tidal)));
        assertFalse(TidalLungBehavior.matchesContract(List.of(unrelated)));
    }

    @Test
    void tidalLungShippedTemplateDeclaresTheTidalLungContract() {
        String json = TemplateTestSupport.templateJsonRaw("tidal_lung");

        assertTrue(json.contains("\"slotType\": \"INTERNAL\""), "潮汐肺应占内腔槽");
        assertTrue(json.contains("\"maxInstallCount\": 1"));
        assertTrue(json.contains("\"chipCost\": 2"), "低槽位成本");
        assertTrue(json.contains("\"tidal_flow\""), "模板必须声明输出 tidal_flow(行为契约门槛)");
        assertTrue(json.contains("\"metabolic_load\": 1"), "低资源负载");
        assertTrue(json.contains("\"route\": \"survival\""), "环境适应流 = survival 路线");
    }

    // =====================================================================
    // SilentVeil 静默者:静止判定 + 蓄能/抽干 + 黑板写入
    // =====================================================================

    @Test
    void silentVeilZeroDisplacementIsStill() {
        assertTrue(SilentVeilBehavior.isStill(0.0D));
        assertEquals(0.0D, SilentVeilBehavior.displacement(0.0D, 0.0D, 0.0D), 0.0001);
    }

    @Test
    void silentVeilSneakingStaysStill() {
        // 潜行 1.295 m/s ≈ 0.065 格/tick < 0.10 阈值:静默者认定"没动"。
        double sneakDisp = SilentVeilBehavior.displacement(0.065D, 0.0D, 0.0D);
        assertTrue(SilentVeilBehavior.isStill(sneakDisp));
    }

    @Test
    void silentVeilWalkingBreaksStillness() {
        // 步行 4.317 m/s ≈ 0.216 格/tick ≥ 0.10 阈值:破静。
        double walkDisp = SilentVeilBehavior.displacement(0.216D, 0.0D, 0.0D);
        assertFalse(SilentVeilBehavior.isStill(walkDisp));
        assertFalse(SilentVeilBehavior.isShattering(walkDisp));
    }

    @Test
    void silentVeilSprintingShatters() {
        // 冲刺 5.612 m/s ≈ 0.281 格/tick ≥ 0.24 阈值:破面纱。
        double sprintDisp = SilentVeilBehavior.displacement(0.281D, 0.0D, 0.0D);
        assertTrue(SilentVeilBehavior.isShattering(sprintDisp));
    }

    @Test
    void silentVeilFallingCountsAsMovement() {
        // 坠落是纵向位移,三维判定必须抓住它(横向为 0)。
        double fallDisp = SilentVeilBehavior.displacement(0.0D, 0.4D, 0.0D);
        assertFalse(SilentVeilBehavior.isStill(fallDisp));
    }

    @Test
    void silentVeilStandingStillChargesTowardCap() {
        assertEquals(SilentVeilBehavior.STILL_GAIN, SilentVeilBehavior.nextStored(0.0D, 0.0D), 0.0001);
        assertEquals(SilentVeilBehavior.MAX_STORED,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED - 0.1D, 0.0D), 0.0001);
        // 封顶后不再溢出。
        assertEquals(SilentVeilBehavior.MAX_STORED,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED, 0.0D), 0.0001);
    }

    @Test
    void silentVeilWalkingDrainsSteadily() {
        // 满蓄能被步行抽干:DRAIN_BASE/tick。
        double walkDisp = 0.216D;
        assertEquals(SilentVeilBehavior.MAX_STORED - SilentVeilBehavior.DRAIN_BASE,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED, walkDisp), 0.0001);
    }

    @Test
    void silentVeilSprintingDrainsFractionOrFlatWhicheverIsLarger() {
        double sprintDisp = 0.281D;
        // 满蓄能 14:0.4 * 14 = 5.6 > 固定 4,按比例抽。
        assertEquals(14.0D - 14.0D * SilentVeilBehavior.SHATTER_FRACTION,
                SilentVeilBehavior.nextStored(14.0D, sprintDisp), 0.0001);
        // 低蓄能 3:0.4 * 3 = 1.2 < 固定 4,按固定量抽。
        assertEquals(0.0D, SilentVeilBehavior.nextStored(3.0D, sprintDisp), 0.0001);
    }

    @Test
    void silentVeilDrainNeverGoesNegative() {
        assertEquals(0.0D, SilentVeilBehavior.nextStored(0.3D, 0.216D), 0.0001);
        assertEquals(0.0D, SilentVeilBehavior.nextStored(0.0D, 0.5D), 0.0001);
        // 大额外部蓄能(飞轮/招架叠加)也按比例抽,不会抽成负数。
        assertEquals(20.0D - 20.0D * SilentVeilBehavior.SHATTER_FRACTION,
                SilentVeilBehavior.nextStored(20.0D, 0.5D), 0.0001);
    }

    @Test
    void silentVeilWriteStoresChargeWithSilentVeilSource() {
        BodySignalNetwork network = new BodySignalNetwork();

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(0.0D, 0.0D));

        BodySignalValue stored = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        assertEquals(SilentVeilBehavior.STILL_GAIN, stored.strength(), 0.0001);
        assertEquals(SilentVeilBehavior.SOURCE, stored.source());
    }

    @Test
    void silentVeilWriteAccumulatesOnTopOfOtherWriters() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.0D, "inertial_flywheel", null);

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(2.0D, 0.0D));

        assertEquals(2.0D + SilentVeilBehavior.STILL_GAIN,
                network.read(BodySignal.STORED_IMPACT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void silentVeilWritePreservesSourceWhenDraining() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 5.0D, "inertial_flywheel", null);

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(5.0D, 0.216D));

        BodySignalValue stored = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        assertEquals(4.0D, stored.strength(), 0.0001);
        // 抽干只减量,不改写归属——溯源语义与 BuiltinSignalEffects.consume 一致。
        assertEquals("inertial_flywheel", stored.source());
    }

    @Test
    void silentVeilWriteClearsWhenDrainedToZero() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 1.0D, "silent_veil", null);

        SilentVeilBehavior.write(network, 0.0D);

        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void silentVeilContractGateRequiresVeilProfile() {
        ModificationBodyProfile veil = veilProfile(
                List.of(BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.STORED_IMPACT))
                .withBehavior(SilentVeilBehavior.BEHAVIOR_ID);
        ModificationBodyProfile sameSignalsNoId = veilProfile(
                List.of(BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.STORED_IMPACT));
        ModificationBodyProfile noReservoir = veilProfile(
                List.of(BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of());
        ModificationBodyProfile otherReservoir = veilProfile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT));

        assertTrue(SilentVeilBehavior.matchesContract(List.of(veil)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of(sameSignalsNoId)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of(noReservoir)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of(otherReservoir)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of()));
    }

    // =====================================================================
    // VibrationSense 振动感知:聚合数学 + record 写入
    // =====================================================================

    @Test
    void vibrationNearbyThreatAggregatesAboveMinimum() {
        // 独立期望值(不再在测试里重算生产公式):单威胁 1 格远 → 0.18。
        assertEquals(0.18D, VibrationSenseBehavior.aggregateThreats(List.of(1.0D)), 0.0001);
    }

    @Test
    void vibrationOverlappingThreatsStackTowardMaximum() {
        double strength = VibrationSenseBehavior.aggregateThreats(List.of(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D));

        assertEquals(1.0D, strength, 0.0001);
    }

    @Test
    void vibrationNoThreatsClearsVibration() {
        assertEquals(0.0D, VibrationSenseBehavior.aggregateThreats(List.of()));
    }

    @Test
    void vibrationRecordClearsOnZeroStrength() {
        BodySignalNetwork network = new BodySignalNetwork();
        VibrationSenseBehavior.record(network, 0.0D);

        assertFalse(network.has(BodySignal.VIBRATION_MAP));
    }

    @Test
    void vibrationRecordWritesSourceAndStrength() {
        BodySignalNetwork network = new BodySignalNetwork();

        VibrationSenseBehavior.record(network, 0.6D);

        assertEquals("player_vibration", network.read(BodySignal.VIBRATION_MAP).orElseThrow().source());
        assertEquals(0.6D, network.read(BodySignal.VIBRATION_MAP).orElseThrow().strength());
    }

    @Test
    void vibrationContractGateRequiresDeclaredVibrationOutput() {
        ModificationBodyProfile stethoscope = sensorProfile(
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.VIBRATION_MAP, BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE,
                        BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE, BodySignal.NEURAL_OVERLOAD));
        ModificationBodyProfile noVibration = sensorProfile(
                List.of(BodySignal.TARGET_LOCK), List.of(BodySignal.THREAT_SCORE));

        assertTrue(VibrationSenseBehavior.matchesContract(List.of(stethoscope)));
        assertFalse(VibrationSenseBehavior.matchesContract(List.of(noVibration)));
    }

    // =====================================================================
    // CombatStance 战斗姿态:解析真值表 + record
    // =====================================================================

    @Test
    void combatStanceIdleWithoutTargetOrThreat() {
        BodySignalNetwork network = new BodySignalNetwork();

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.1, stance, 0.0001);
    }

    @Test
    void combatStanceGuardWhenTargetLocked() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 0.0, "magic_targeting", "entity:7");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.7, stance, 0.0001);
    }

    @Test
    void combatStanceRisesWithThreatScore() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 1.0, "magic_targeting", "entity:7");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(1.0, stance, 0.0001);
    }

    @Test
    void combatStanceThreatenedWhenIncomingAttackPulse() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.INCOMING_ATTACK, 2.5, "magic_targeting", "entity:husk");

        double stance = CombatStanceSenseBehavior.resolveStance(network);

        assertEquals(0.9, stance, 0.0001);
    }

    @Test
    void combatStanceContractGateRequiresDeclaredStanceOutput() {
        ModificationBodyProfile stance = stanceProfile(
                List.of(BodySignal.NEURAL_OVERLOAD), List.of(BodySignal.COMBAT_STANCE));
        ModificationBodyProfile noStance = stanceProfile(
                List.of(BodySignal.NEURAL_OVERLOAD), List.of(BodySignal.HEAT));

        assertTrue(CombatStanceSenseBehavior.matchesContract(List.of(stance)));
        assertFalse(CombatStanceSenseBehavior.matchesContract(List.of(noStance)));
    }

    @Test
    void combatStanceProducedStanceFeedsCopperLampGuardLatch() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.TARGET_LOCK, 1.0, "magic_targeting", "entity:7");
        network.setState(BodySignal.THREAT_SCORE, 0.5, "magic_targeting", "entity:7");

        CombatStanceSenseBehavior.record(network);

        assertEquals("player_combat_state", network.read(BodySignal.COMBAT_STANCE).orElseThrow().source());
        assertEquals(0.85, network.read(BodySignal.COMBAT_STANCE).orElseThrow().strength(), 0.0001);
    }

    // =====================================================================
    // GripState 握持状态:record 写/清
    // =====================================================================

    @Test
    void gripStateRecordsOccupiedGripCount() {
        BodySignalNetwork network = new BodySignalNetwork();

        GripStateSenseBehavior.record(network, 3);

        assertEquals("player_grip", network.read(BodySignal.GRIP_STATE).orElseThrow().source());
        assertEquals(3.0, network.read(BodySignal.GRIP_STATE).orElseThrow().strength());
    }

    @Test
    void gripStateEmptyHandsClearGripState() {
        BodySignalNetwork network = new BodySignalNetwork();

        GripStateSenseBehavior.record(network, 2);
        GripStateSenseBehavior.record(network, 0);

        assertFalse(network.has(BodySignal.GRIP_STATE));
    }

    @Test
    void gripStateContractGateRequiresDeclaredGripOutput() {
        ModificationBodyProfile grip = gripProfile(
                List.of(BodySignal.ATTACK_REQUEST), List.of(BodySignal.GRIP_STATE));
        ModificationBodyProfile noGrip = gripProfile(
                List.of(BodySignal.ATTACK_REQUEST), List.of(BodySignal.HEAT));

        assertTrue(GripStateSenseBehavior.matchesContract(List.of(grip)));
        assertFalse(GripStateSenseBehavior.matchesContract(List.of(noGrip)));
    }

    @Test
    void gripStateActiveGripSensorsConsumeTheProducedSignal() {
        BodySignalNetwork network = new BodySignalNetwork();
        // mechanical_arm 契约:监听 grip_state 输出 free_limb/secondary_attack/heat。
        ModificationBodyProfile mechanicalArm = gripProfile(
                List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST, BodySignal.GRIP_STATE,
                        BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));

        GripStateSenseBehavior.record(network, 2);

        assertEquals("player_grip", network.read(BodySignal.GRIP_STATE).orElseThrow().source());
        assertTrue(mechanicalArm.listens().contains(BodySignal.GRIP_STATE));
    }

    // =====================================================================
    // CopperLamp 铜灯记忆:四态锁存 + 过载闪焰
    // =====================================================================

    @Test
    void copperLampLatchesCombatStanceIntoReadableTrace() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("copper_lamp_memory", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().source());
        assertEquals("guard", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().source());
        assertEquals("oxidation:fresh", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.STABILIZING).size());
        assertEquals("guard", network.pulses(BodySignal.STABILIZING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);

        CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void copperLampOverloadCreatesFlareSideEffect() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                4.0, "validation", "entity:husk");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.COOLING).size());
        assertEquals("flare", network.pulses(BodySignal.COOLING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().source());
        assertEquals("flare", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().subject());
    }

    @Test
    void copperLampDoesNotOverwriteExternalHeatPressure() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.addDecayingState(BodySignal.HEAT, 6.0, "body_load", "heat");
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals("body_load", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(6.0, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(2, network.pulses(BodySignal.COOLING).size());
    }

    @Test
    void copperLampRequiresFullBodyContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile traceOnly = copperProfile(
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.DIAGNOSTIC_TRACE, BodySignal.STABILIZING)
        );
        CopperLampMemoryBehavior behavior = new CopperLampMemoryBehavior();

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(traceOnly));

        assertFalse(behavior.matches(BodyContext.detached(network, List.of(traceOnly))));
        assertTrue(behavior.matches(BodyContext.detached(network, List.of(copperLampProfile()))));
        assertEquals(0, emitted);
        assertFalse(network.has(BodySignal.SIGNAL_VARIABLE));
        assertFalse(network.has(BodySignal.DIAGNOSTIC_TRACE));
        assertEquals(0, network.pulses(BodySignal.STABILIZING).size());
    }

    @Test
    void copperLampLatchesSleepOnFaintStance() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.1, "combat_intelligence", null);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("sleep", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals("oxidation:fresh", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.SUPPRESSION).size());
        assertEquals("sleep", network.pulses(BodySignal.SUPPRESSION).getFirst().subject());
        assertFalse(network.has(BodySignal.HEAT));
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    @Test
    void copperLampLatchesCruiseBetweenSleepAndGuard() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.4, "combat_intelligence", null);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("cruise", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.SUPPRESSION).size());
        assertFalse(network.has(BodySignal.HEAT));
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    @Test
    void copperLampClearsItsOverloadWhenBodyCalmsDown() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                4.0, "validation", "entity:husk");
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));
        assertTrue(network.has(BodySignal.NEURAL_OVERLOAD));

        network.endTick(0.25);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(0, emitted);
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    // ==================== 共享工具 ====================

    private static boolean contains(JsonArray array, String value) {
        for (JsonElement element : array) {
            if (element.getAsString().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static ModificationBodyProfile profile(BodyRoute route, BodyStage stage, BodyOrganRole role,
                                                   List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(route, stage, role, Map.of(), Map.of(), listens, outputs);
    }

    private static ModificationBodyProfile owlProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.HYBRID, BodyStage.EARLY, BodyOrganRole.SENSOR, listens, outputs);
    }

    private static ModificationBodyProfile tidalProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.SURVIVAL, BodyStage.MID, BodyOrganRole.SENSOR, listens, outputs);
    }

    private static ModificationBodyProfile veilProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.MECHANICAL, BodyStage.LATE, BodyOrganRole.RESERVOIR, listens, outputs);
    }

    private static ModificationBodyProfile sensorProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.SURVIVAL, BodyStage.MID, BodyOrganRole.SENSOR, listens, outputs);
    }

    private static ModificationBodyProfile stanceProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.HYBRID, BodyStage.MID, BodyOrganRole.GOVERNOR, listens, outputs);
    }

    private static ModificationBodyProfile gripProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.MECHANICAL, BodyStage.MID, BodyOrganRole.ACTUATOR, listens, outputs);
    }

    private static ModificationBodyProfile copperProfile(List<BodySignal> listens, List<BodySignal> outputs) {
        return profile(BodyRoute.SURVIVAL, BodyStage.MID, BodyOrganRole.RESERVOIR, listens, outputs);
    }

    private static ModificationBodyProfile copperLampProfile() {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.RESERVOIR,
                Map.of(BodyResource.STRUCTURAL_LOAD, 2, BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK,
                        BodySignal.HEAT, BodySignal.REJECTION, BodySignal.ARCANE_PRESSURE,
                        BodySignal.NEURAL_OVERLOAD),
                List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE,
                        BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING,
                        BodySignal.HEAT, BodySignal.NEURAL_OVERLOAD)
        );
    }

    // =====================================================================
    // 契约唯一性:三个历史遗留的宽松契约(H5 同族)必须只命中自己的模板
    // =====================================================================

    @Test
    void assimilatedMyelinContractOnlyMatchesItsOwnUniqueSignature() {
        ModificationBodyProfile myelin = profile(BodyRoute.HYBRID, BodyStage.LATE,
                BodyOrganRole.SUPPORT, List.of(BodySignal.COMBAT_STANCE), List.of())
                .withBehavior(AssimilatedMyelinBehavior.BEHAVIOR_ID);
        ModificationBodyProfile sameShapeNoId = profile(BodyRoute.HYBRID, BodyStage.LATE,
                BodyOrganRole.SUPPORT, List.of(BodySignal.COMBAT_STANCE), List.of());
        ModificationBodyProfile copperLamp = copperLampProfile();
        ModificationBodyProfile ironwire = profile(BodyRoute.MECHANICAL, BodyStage.MID,
                BodyOrganRole.SUPPORT, List.of(BodySignal.INCOMING_ATTACK, BodySignal.COMBAT_STANCE), List.of());

        assertTrue(AssimilatedMyelinBehavior.matchesContract(List.of(myelin)));
        assertFalse(AssimilatedMyelinBehavior.matchesContract(List.of(sameShapeNoId)));
        assertFalse(AssimilatedMyelinBehavior.matchesContract(List.of(copperLamp)));
        assertFalse(AssimilatedMyelinBehavior.matchesContract(List.of(ironwire)));
        assertFalse(AssimilatedMyelinBehavior.matchesContract(List.of()));
        assertFalse(ImmuneMemoryGovernorBehavior.matchesContract(List.of(copperLamp)));
        assertTrue(ImmuneMemoryGovernorBehavior.matchesContract(
                List.of(copperLamp.withBehavior(ImmuneMemoryGovernorBehavior.BEHAVIOR_ID))));
    }

    @Test
    void momentumBurnGlandContractOnlyMatchesItsOwnUniqueSignature() {
        ModificationBodyProfile burn = profile(BodyRoute.MECHANICAL, BodyStage.MID,
                BodyOrganRole.CONVERTER, List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT))
                .withBehavior(MomentumBurnGlandBehavior.BEHAVIOR_ID);
        ModificationBodyProfile sameShapeNoId = profile(BodyRoute.MECHANICAL, BodyStage.MID,
                BodyOrganRole.CONVERTER, List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT));
        ModificationBodyProfile arm = profile(BodyRoute.MECHANICAL, BodyStage.MID,
                BodyOrganRole.ACTUATOR,
                List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST,
                        BodySignal.GRIP_STATE, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));
        ModificationBodyProfile six = profile(BodyRoute.HETEROGRAFT, BodyStage.LATE,
                BodyOrganRole.ACTUATOR,
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.GRIP_STATE, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT,
                        BodySignal.REJECTION));

        assertTrue(MomentumBurnGlandBehavior.matchesContract(List.of(burn)));
        assertFalse(MomentumBurnGlandBehavior.matchesContract(List.of(sameShapeNoId)));
        assertFalse(MomentumBurnGlandBehavior.matchesContract(List.of(arm)));
        assertFalse(MomentumBurnGlandBehavior.matchesContract(List.of(six)));
        assertFalse(MomentumBurnGlandBehavior.matchesContract(List.of()));
    }

    @Test
    void earthVeinDrillSpineContractGateAndThrottleSentinels() {
        ModificationBodyProfile drill = profile(BodyRoute.MECHANICAL, BodyStage.ENDGAME,
                BodyOrganRole.CONVERTER, List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.REJECTION))
                .withBehavior(EarthVeinDrillSpineBehavior.BEHAVIOR_ID);
        ModificationBodyProfile sameShapeNoId = profile(BodyRoute.MECHANICAL, BodyStage.ENDGAME,
                BodyOrganRole.CONVERTER, List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.REJECTION));
        ModificationBodyProfile six = profile(BodyRoute.HETEROGRAFT, BodyStage.LATE,
                BodyOrganRole.ACTUATOR,
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.GRIP_STATE, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT,
                        BodySignal.REJECTION));

        assertTrue(EarthVeinDrillSpineBehavior.matchesContract(List.of(drill)));
        assertFalse(EarthVeinDrillSpineBehavior.matchesContract(List.of(sameShapeNoId)));
        assertFalse(EarthVeinDrillSpineBehavior.matchesContract(List.of(six)));
        assertFalse(EarthVeinDrillSpineBehavior.matchesContract(List.of()));

        // 节流:缺键=从未钻过 ⇒ 第一次必须放行。哨兵若用 Long.MIN_VALUE,gameTime - Long.MIN_VALUE
        // 溢出成负数、判据恒真 ⇒ 遁地一次都不触发(2026-10-14 修;同款缺陷 2026-10-10 在 RootWeaveAnchorBehavior)。
        assertTrue(EarthVeinDrillSpineBehavior.burrowReady(1000L, null),
                "从未钻过时必须放行第一次");
        assertFalse(EarthVeinDrillSpineBehavior.burrowReady(1000L, 998L));
        assertTrue(EarthVeinDrillSpineBehavior.burrowReady(1000L, 996L));
        assertTrue(EarthVeinDrillSpineBehavior.burrowReady(1000L, 1L));

        assertNoMinValueThrottleSentinels();
    }

    /** 复发闸门:身体包内禁止用 Long.MIN_VALUE 当 getOrDefault 缺省值——它与 gameTime 相减必然溢出。 */
    private static void assertNoMinValueThrottleSentinels() {
        Path bodyRoot = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath()
                .resolve("src/main/java/com/arsenalgraft/body");
        List<String> violations = new ArrayList<>();
        int scanned = 0;
        try (Stream<Path> files = Files.walk(bodyRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".java")).toList()) {
                scanned++;
                String relative = bodyRoot.relativize(file).toString();
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) {
                        continue;
                    }
                    if (trimmed.contains("getOrDefault") && trimmed.contains("Long.MIN_VALUE")) {
                        violations.add(relative + ": " + trimmed);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("扫不到身体源码目录: " + bodyRoot, e);
        }
        assertTrue(scanned > 50, "身体源码扫描面过小,闸门可能空跑: " + scanned + " 个文件");
        assertTrue(violations.isEmpty(),
                "身体节流哨兵用了 Long.MIN_VALUE(gameTime 相减溢出、判据恒真):\n"
                        + String.join("\n", violations));
    }
}
