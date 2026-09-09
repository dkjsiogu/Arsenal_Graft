package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.AmplifierEntry;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.sim.BuildDpsModel.AmplifierStats;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 深度构筑模拟器对接单测(框架 §4):BuildDpsModel 乘区注入——
 * 乘区缺失默认 1.0(旧构筑零变化)、attack/cast 总线结算、主题类目经类目表映射、
 * 事件乘区封顶、强化环检出。全部用合成模板,不加载磁盘 JSON。
 */
class BuildDpsModelAmplifierTest {

    private static ModificationTemplate template(String id, ModificationBodyProfile profile) {
        return ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft", id))
                .slotType(SlotType.INTERNAL)
                .bodyProfile(profile)
                .build();
    }

    private static ModificationBodyProfile amplifier(Map<String, Double> amplifies, String selfClass) {
        return new ModificationBodyProfile(BodyRoute.GENERAL, BodyStage.MID, BodyOrganRole.SUPPORT,
                Map.of(), Map.of(), List.of(), List.of(), List.of(), amplifies, selfClass);
    }

    /** 无放大器构筑:乘区恒 ×1.0(旧构筑零变化)。 */
    @Test
    void noAmplifierBuildIsUnchanged() {
        BuildStats stats = BuildDpsModel.evaluate(List.of(template("regeneration_module", amplifier(Map.of(), ""))));
        assertEquals(0.0, stats.healHps(), "模板 ID 不应凭空授予旧主动治疗；再生来自实际组件");
        assertEquals(1.0, stats.amplifier().attackMult());
        assertEquals(1.0, stats.amplifier().castMult());
        assertEquals(1.0, stats.amplifier().totalMult());
        assertEquals(0, stats.amplifier().entryCount());
        assertFalse(stats.amplifier().cycle());
    }

    /** 多个同总线放大器乘算(框架 1.3^n):attack 总线 0.3×2 → ×1.69。 */
    @Test
    void sameBusAmplifiersMultiply() {
        AmplifierStats stats = BuildDpsModel.amplifierStats(List.of(
                template("amp_a", amplifier(Map.of("attack", 0.3), "")),
                template("amp_b", amplifier(Map.of("attack", 0.3), ""))));
        assertEquals(1.69, stats.attackMult(), 1e-9);
        assertEquals(1.0, stats.castMult(), 1e-9);
        assertEquals(2, stats.entryCount());
    }

    /** attack 总线乘区注入近战与 burst(stored_impact 是 ATTACK 的 bonus 路径),CAST 总线不受影响。 */
    @Test
    void attackBusMultipliesMeleeAndBurst() {
        // kinetic_reservoir id 触发 stored_impact(评价公式),无 amplifies = 基线
        BuildStats baseline = BuildDpsModel.evaluate(List.of(template("kinetic_reservoir", amplifier(Map.of(), ""))));
        assertTrue(baseline.burstDps() > 0);

        BuildStats boosted = BuildDpsModel.evaluate(
                List.of(template("kinetic_reservoir", amplifier(Map.of("attack", 0.5), ""))));

        assertEquals(baseline.meleeDps() * 1.5, boosted.meleeDps(), 1e-9);
        assertEquals(baseline.burstDps() * 1.5, boosted.burstDps(), 1e-9);
        assertEquals(baseline.spellDps(), boosted.spellDps(), 1e-9); // CAST 总线不命中
    }

    /** 主题类目经类目表映射:kinetic(默认 buses attack/mine)→ attack 总线。 */
    @Test
    void thematicCategoryMapsViaClassTable() {
        AmplifierStats stats = BuildDpsModel.amplifierStats(List.of(
                template("kinetic_resonator", amplifier(Map.of("kinetic", 0.3), ""))));
        assertEquals(1.3, stats.attackMult(), 1e-9);
        assertEquals(1.0, stats.castMult(), 1e-9);
    }

    /** 未注册类目永不命中总线(与运行时 categoryHits 一致)。 */
    @Test
    void unknownCategoryNeverHits() {
        AmplifierStats stats = BuildDpsModel.amplifierStats(List.of(
                template("mystery_organ", amplifier(Map.of("nonexistent_class", 0.9), ""))));
        assertEquals(1.0, stats.attackMult(), 1e-9);
        assertEquals(1.0, stats.castMult(), 1e-9);
        assertEquals(1, stats.entryCount()); // 条目仍进 solver,只是总线不命中
    }

    /** 事件乘区封顶 ≤ AMP_EVENT_CAP:两个类目各自顶到 AMP_CLASS_CAP 后相乘仍被事件层再封一次。 */
    @Test
    void eventMultiplierCapsAtEventCap() {
        // 7× attack rate 1.0 → M_attack=2^7=128 → 类目封顶;kinetic 同理 128。
        // 两者都在 ATTACK 总线结算 → 128×128=16384 → 恰好顶到事件封顶。
        List<ModificationTemplate> amps = List.of(
                template("a1", amplifier(Map.of("attack", 1.0), "")),
                template("a2", amplifier(Map.of("attack", 1.0), "")),
                template("a3", amplifier(Map.of("attack", 1.0), "")),
                template("a4", amplifier(Map.of("attack", 1.0), "")),
                template("a5", amplifier(Map.of("attack", 1.0), "")),
                template("a6", amplifier(Map.of("attack", 1.0), "")),
                template("a7", amplifier(Map.of("attack", 1.0), "")),
                template("k1", amplifier(Map.of("kinetic", 1.0), "")),
                template("k2", amplifier(Map.of("kinetic", 1.0), "")),
                template("k3", amplifier(Map.of("kinetic", 1.0), "")),
                template("k4", amplifier(Map.of("kinetic", 1.0), "")),
                template("k5", amplifier(Map.of("kinetic", 1.0), "")),
                template("k6", amplifier(Map.of("kinetic", 1.0), "")),
                template("k7", amplifier(Map.of("kinetic", 1.0), "")));
        AmplifierStats stats = BuildDpsModel.amplifierStats(amps);
        assertEquals(SimConstants.AMP_EVENT_CAP, stats.attackMult(), 1e-9);
    }

    /** 环检出:自环(selfClass=kinetic 且 amplifies kinetic)与跨类环都检出,无环不误报。 */
    @Test
    void cycleDetection() {
        AmplifierEntry selfLoop = new AmplifierEntry("kinetic", 0.3, "kinetic", 1);
        assertTrue(BuildDpsModel.hasAmplifierCycle(List.of(selfLoop)));
        assertTrue(BuildDpsModel.amplifierStats(List.of(
                template("self_loop", amplifier(Map.of("kinetic", 0.3), "kinetic")))).cycle());

        AmplifierEntry ringA = new AmplifierEntry("amplifier", 0.4, "kinetic", 1);
        AmplifierEntry ringB = new AmplifierEntry("kinetic", 0.3, "amplifier", 1);
        assertTrue(BuildDpsModel.hasAmplifierCycle(List.of(ringA, ringB)));
        assertTrue(BuildDpsModel.amplifierStats(List.of(
                template("ring_a", amplifier(Map.of("amplifier", 0.4), "kinetic")),
                template("ring_b", amplifier(Map.of("kinetic", 0.3), "amplifier")))).cycle());

        AmplifierEntry flat = new AmplifierEntry("attack", 0.3, "", 1);
        assertFalse(BuildDpsModel.hasAmplifierCycle(List.of(flat)));
        assertFalse(BuildDpsModel.amplifierStats(List.of(
                template("flat_amp", amplifier(Map.of("attack", 0.3), "")))).cycle());
    }

    /**
     * 求解器乘区命中全部六总线(运行时 amplifier_pass 语义):amplifier 元类目
     * buses=全部六总线,routes=空=任意路线——它乘 DEFEND 的吸收量与 MOVE 的蓄能,
     * 不止 attack/cast。早先模拟器只结算 attack/cast,放大器堆的防御被系统性低估。
     */
    @Test
    void amplifierCategoryHitsAllSixBuses() {
        Map<String, Double> solved = BuildDpsModel.solveEntries(List.of(
                template("relay", amplifier(Map.of("amplifier", 0.3), "governor"))));

        for (String bus : java.util.List.of("attack", "cast", "defend", "mine", "place", "move")) {
            assertTrue(BuildDpsModel.solverBusMult(solved, bus) > 1.0,
                    "amplifier 元类目应命中 " + bus + " 总线(与 amplifier_classes.json 一致)");
        }
    }

    /** 防御总线乘区(招架吸收量)现在包含求解器乘区:带 relay 的构筑 defenseMult > 1。 */
    @Test
    void defenseMultIncludesSolverMultiplier() {
        BuildStats withRelay = BuildDpsModel.evaluate(List.of(
                template("shield_arm", amplifier(Map.of(), "")),
                template("relay", amplifier(Map.of("amplifier", 0.3), "governor"))));
        BuildStats withoutRelay = BuildDpsModel.evaluate(List.of(
                template("shield_arm", amplifier(Map.of(), ""))));

        assertTrue(withRelay.defenseMult() > withoutRelay.defenseMult(),
                "DEFEND 总线应吃到放大器乘区(运行时 amplifier_pass 挂在 defend)");
    }

    /** MOVE 总线乘区(位移蓄能)包含求解器乘区:带 relay 的构筑 moveMult > 1。 */
    @Test
    void moveMultIncludesSolverMultiplier() {
        BuildStats withRelay = BuildDpsModel.evaluate(List.of(
                template("inertial_flywheel_spine", amplifier(Map.of(), "")),
                template("relay", amplifier(Map.of("amplifier", 0.3), "governor"))));
        BuildStats withoutRelay = BuildDpsModel.evaluate(List.of(
                template("inertial_flywheel_spine", amplifier(Map.of(), ""))));

        assertTrue(withRelay.moveMult() > withoutRelay.moveMult(),
                "MOVE 总线应吃到放大器乘区(位移蓄能经 stored_impact 抬爆发)");
    }
}
