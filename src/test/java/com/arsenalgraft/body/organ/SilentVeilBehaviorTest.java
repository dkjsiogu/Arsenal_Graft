package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 静默者蓄能器的纯函数测试:静止判定、蓄能/抽干/破面纱的数值、黑板写入的共存与溯源语义。
 * 全部用例跑 {@link SilentVeilBehavior} 的静态纯函数与包内写入辅助,不碰 Minecraft 实体。
 */
class SilentVeilBehaviorTest {

    // ==================== 位移判定 ====================

    @Test
    void zeroDisplacementIsStill() {
        assertTrue(SilentVeilBehavior.isStill(0.0D));
        assertEquals(0.0D, SilentVeilBehavior.displacement(0.0D, 0.0D, 0.0D), 0.0001);
    }

    @Test
    void sneakingStaysStill() {
        // 潜行 1.295 m/s ≈ 0.065 格/tick < 0.10 阈值:静默者认定"没动"。
        double sneakDisp = SilentVeilBehavior.displacement(0.065D, 0.0D, 0.0D);
        assertTrue(SilentVeilBehavior.isStill(sneakDisp));
    }

    @Test
    void walkingBreaksStillness() {
        // 步行 4.317 m/s ≈ 0.216 格/tick ≥ 0.10 阈值:破静。
        double walkDisp = SilentVeilBehavior.displacement(0.216D, 0.0D, 0.0D);
        assertFalse(SilentVeilBehavior.isStill(walkDisp));
        assertFalse(SilentVeilBehavior.isShattering(walkDisp));
    }

    @Test
    void sprintingShatters() {
        // 冲刺 5.612 m/s ≈ 0.281 格/tick ≥ 0.24 阈值:破面纱。
        double sprintDisp = SilentVeilBehavior.displacement(0.281D, 0.0D, 0.0D);
        assertTrue(SilentVeilBehavior.isShattering(sprintDisp));
    }

    @Test
    void fallingCountsAsMovement() {
        // 坠落是纵向位移,三维判定必须抓住它(横向为 0)。
        double fallDisp = SilentVeilBehavior.displacement(0.0D, 0.4D, 0.0D);
        assertFalse(SilentVeilBehavior.isStill(fallDisp));
    }

    // ==================== 蓄能数值 ====================

    @Test
    void standingStillChargesTowardCap() {
        assertEquals(SilentVeilBehavior.STILL_GAIN, SilentVeilBehavior.nextStored(0.0D, 0.0D), 0.0001);
        assertEquals(SilentVeilBehavior.MAX_STORED,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED - 0.1D, 0.0D), 0.0001);
        // 封顶后不再溢出。
        assertEquals(SilentVeilBehavior.MAX_STORED,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED, 0.0D), 0.0001);
    }

    @Test
    void walkingDrainsSteadily() {
        // 满蓄能被步行抽干:DRAIN_BASE/tick。
        double walkDisp = 0.216D;
        assertEquals(SilentVeilBehavior.MAX_STORED - SilentVeilBehavior.DRAIN_BASE,
                SilentVeilBehavior.nextStored(SilentVeilBehavior.MAX_STORED, walkDisp), 0.0001);
    }

    @Test
    void sprintingDrainsFractionOrFlatWhicheverIsLarger() {
        double sprintDisp = 0.281D;
        // 满蓄能 14:0.4 * 14 = 5.6 > 固定 4,按比例抽。
        assertEquals(14.0D - 14.0D * SilentVeilBehavior.SHATTER_FRACTION,
                SilentVeilBehavior.nextStored(14.0D, sprintDisp), 0.0001);
        // 低蓄能 3:0.4 * 3 = 1.2 < 固定 4,按固定量抽。
        assertEquals(0.0D, SilentVeilBehavior.nextStored(3.0D, sprintDisp), 0.0001);
    }

    @Test
    void drainNeverGoesNegative() {
        assertEquals(0.0D, SilentVeilBehavior.nextStored(0.3D, 0.216D), 0.0001);
        assertEquals(0.0D, SilentVeilBehavior.nextStored(0.0D, 0.5D), 0.0001);
        // 大额外部蓄能(飞轮/招架叠加)也按比例抽,不会抽成负数。
        assertEquals(20.0D - 20.0D * SilentVeilBehavior.SHATTER_FRACTION,
                SilentVeilBehavior.nextStored(20.0D, 0.5D), 0.0001);
    }

    // ==================== 黑板写入 ====================

    @Test
    void writeStoresChargeWithSilentVeilSource() {
        BodySignalNetwork network = new BodySignalNetwork();

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(0.0D, 0.0D));

        BodySignalValue stored = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        assertEquals(SilentVeilBehavior.STILL_GAIN, stored.strength(), 0.0001);
        assertEquals(SilentVeilBehavior.SOURCE, stored.source());
    }

    @Test
    void writeAccumulatesOnTopOfOtherWriters() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 2.0D, "inertial_flywheel", null);

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(2.0D, 0.0D));

        assertEquals(2.0D + SilentVeilBehavior.STILL_GAIN,
                network.read(BodySignal.STORED_IMPACT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void writePreservesSourceWhenDraining() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 5.0D, "inertial_flywheel", null);

        SilentVeilBehavior.write(network, SilentVeilBehavior.nextStored(5.0D, 0.216D));

        BodySignalValue stored = network.read(BodySignal.STORED_IMPACT).orElseThrow();
        assertEquals(4.0D, stored.strength(), 0.0001);
        // 抽干只减量,不改写归属——溯源语义与 BuiltinEffects.consume 一致。
        assertEquals("inertial_flywheel", stored.source());
    }

    @Test
    void writeClearsWhenDrainedToZero() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.STORED_IMPACT, 1.0D, "silent_veil", null);

        SilentVeilBehavior.write(network, 0.0D);

        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    // ==================== 契约门控 ====================

    @Test
    void contractGateRequiresVeilProfile() {
        ModificationBodyProfile veil = profile(
                List.of(BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.STORED_IMPACT));
        // 听威胁但不出蓄能(壁垒核心型)。
        ModificationBodyProfile noReservoir = profile(
                List.of(BodySignal.INCOMING_ATTACK, BodySignal.INCOMING_PROJECTILE),
                List.of());
        // 出蓄能但听的契约不同(动能蓄压器:只听 impact_absorbed)。
        ModificationBodyProfile otherReservoir = profile(
                List.of(BodySignal.IMPACT_ABSORBED),
                List.of(BodySignal.STORED_IMPACT));

        assertTrue(SilentVeilBehavior.matchesContract(List.of(veil)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of(noReservoir)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of(otherReservoir)));
        assertFalse(SilentVeilBehavior.matchesContract(List.of()));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.MECHANICAL,
                BodyStage.LATE,
                BodyOrganRole.RESERVOIR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
