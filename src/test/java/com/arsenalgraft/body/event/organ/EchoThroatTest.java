package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 回声咽喉行为锁:延迟重放的两半(事件吞入 + tick 重放)的纯函数、契约门槛,
 * 以及磁盘上发布的 {@code echo_throat.json} 模板与行为之间的契约一致性。
 *
 * <p>纯函数直测(VibrationSenseBehaviorTest 风格),模板用
 * {@code ModificationBodyProfile.fromJson} 从磁盘读(BloodRageGlandMigrationTest 的
 * "守发布数据不守副本"口径)——谁改坏了阈值、换了契约签名、或者改了资源代价,这里就会红。</p>
 */
class EchoThroatTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/echo_throat.json");

    // ==================== 条件:呛喉判定 ====================

    @Test
    void canGripAllowsNormalArcanePressure() {
        assertTrue(EchoThroatBehavior.canGrip(0.0D));
        assertTrue(EchoThroatBehavior.canGrip(4.9D));
    }

    @Test
    void canGripRejectsFloodedThroatAtThreshold() {
        assertFalse(EchoThroatBehavior.canGrip(5.0D));
        assertFalse(EchoThroatBehavior.canGrip(7.0D));
    }

    // ==================== 行为:吞入与重放 ====================

    @Test
    void swallowPayloadCapsAtEight() {
        assertEquals(0.0D, EchoThroatBehavior.swallowPayload(0.0D), 0.0001);
        assertEquals(3.0D, EchoThroatBehavior.swallowPayload(3.0D), 0.0001);
        assertEquals(8.0D, EchoThroatBehavior.swallowPayload(8.0D), 0.0001);
        assertEquals(8.0D, EchoThroatBehavior.swallowPayload(12.0D), 0.0001);
    }

    @Test
    void replayIsFortyPercentOfSwallow() {
        assertEquals(0.0D, EchoThroatBehavior.replayAmount(0.0D), 0.0001);
        assertEquals(2.0D, EchoThroatBehavior.replayAmount(5.0D), 0.0001);
        assertEquals(3.2D, EchoThroatBehavior.replayAmount(8.0D), 0.0001);
    }

    @Test
    void replayWindowFiresExactlyAtExpiry() {
        assertFalse(EchoThroatBehavior.shouldReplay(29L, 30L));
        assertTrue(EchoThroatBehavior.shouldReplay(30L, 30L));
        assertTrue(EchoThroatBehavior.shouldReplay(100L, 30L));
    }

    @Test
    void staleEchoIsDroppedAfterGraceWindow() {
        // 30 + 60 宽限:第 89 tick 仍可重放,第 90 tick 起判陈旧丢弃。
        assertFalse(EchoThroatBehavior.isStale(89L, 30L));
        assertTrue(EchoThroatBehavior.isStale(90L, 30L));
        assertFalse(EchoThroatBehavior.isStale(30L, 30L));
    }

    @Test
    void replayAddsSignatureAndPressureWithEchoThroatSource() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.setState(BodySignal.SPELL_SIGNATURE, 3.0D, "void_aspect", "zombie");
        EchoThroatBehavior.Pending pending = new EchoThroatBehavior.Pending(5.0D, 30L, "zombie");

        EchoThroatBehavior.replayInto(network, pending);

        BodySignalValue signature = network.read(BodySignal.SPELL_SIGNATURE).orElseThrow();
        assertEquals(5.0D, signature.strength(), 0.0001, "3.0 原签名 + 2.0 回声(5×0.4)");
        assertEquals(EchoThroatBehavior.SOURCE, signature.source());
        assertEquals("zombie", signature.subject());

        BodySignalValue pressure = network.read(BodySignal.ARCANE_PRESSURE).orElseThrow();
        assertEquals(2.0D, pressure.strength(), 0.0001, "回声压力 = 重放量");
        assertEquals(EchoThroatBehavior.SOURCE, pressure.source());
        assertEquals("zombie", pressure.subject());
    }

    @Test
    void replayIsAdditiveOverNewCastSignature() {
        BodySignalNetwork network = new BodySignalNetwork();
        // 重放前玩家又施了一次法:签名已被新施法覆盖为 4。
        network.setState(BodySignal.SPELL_SIGNATURE, 4.0D, "void_aspect", "skeleton");

        EchoThroatBehavior.replayInto(network, new EchoThroatBehavior.Pending(5.0D, 30L, "skeleton"));

        assertEquals(6.0D, network.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength(), 0.0001,
                "重放累加在最新签名之上,不覆盖新施法");
    }

    @Test
    void gripCostConsumesPressurePreservingSource() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 3.0D, "void_aspect", "zombie");

        EchoThroatBehavior.consumePressure(network, EchoThroatBehavior.GRIP_COST);

        BodySignalValue pressure = network.read(BodySignal.ARCANE_PRESSURE).orElseThrow();
        assertEquals(2.5D, pressure.strength(), 0.0001);
        assertEquals("void_aspect", pressure.source());
        assertEquals("zombie", pressure.subject());
    }

    @Test
    void gripCostClearsPressureWhenExhausted() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.addDecayingState(BodySignal.ARCANE_PRESSURE, 0.3D, "void_aspect", null);

        EchoThroatBehavior.consumePressure(network, EchoThroatBehavior.GRIP_COST);

        assertFalse(network.has(BodySignal.ARCANE_PRESSURE), "扣光即清除");
    }

    // ==================== 契约门槛 ====================

    @Test
    void contractGateMatchesOnlyTheEchoThroatSignature() {
        ModificationBodyProfile throat = profile(BodyRoute.MAGIC, BodyStage.MID, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE),
                List.of(BodySignal.SPELL_SIGNATURE));
        assertTrue(EchoThroatBehavior.matchesContract(List.of(throat)));

        // 回响腔:同一角色但只监听 spell_signature,输出还带奥压 → 不该误激活咽喉。
        ModificationBodyProfile echoChamber = profile(BodyRoute.MAGIC, BodyStage.MID, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
        assertFalse(EchoThroatBehavior.matchesContract(List.of(echoChamber)));

        // 奥术回响膜:同样听签名+奥压,但角色是 converter 且无输出 → 不该误激活。
        ModificationBodyProfile membrane = profile(BodyRoute.MAGIC, BodyStage.MID, BodyOrganRole.CONVERTER,
                List.of(BodySignal.ARCANE_PRESSURE, BodySignal.SPELL_SIGNATURE),
                List.of());
        assertFalse(EchoThroatBehavior.matchesContract(List.of(membrane)));

        // 空身体:不匹配。
        assertFalse(EchoThroatBehavior.matchesContract(List.of(ModificationBodyProfile.EMPTY)));
    }

    // ==================== 发布模板 ====================

    @Test
    void shippedTemplateDeclaresTheContractAndCosts() throws Exception {
        JsonObject json = JsonParser.parseString(
                Files.readString(TEMPLATE, StandardCharsets.UTF_8)).getAsJsonObject();
        ModificationBodyProfile profile = ModificationBodyProfile.fromJson(json.getAsJsonObject("body"));

        assertEquals(BodyRoute.MAGIC, profile.route());
        assertEquals(BodyStage.MID, profile.stage());
        assertEquals(BodyOrganRole.RESERVOIR, profile.role());
        assertEquals(List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE), profile.listens());
        assertEquals(List.of(BodySignal.SPELL_SIGNATURE), profile.outputs());
        assertEquals(2, profile.resources().getOrDefault(BodyResource.ARCANE_STABILITY, 0),
                "奥术回声的代价:arcane_stability 资源");

        assertEquals("INTERNAL", json.get("slotType").getAsString());
        assertEquals(1, json.get("maxInstallCount").getAsInt());
        assertEquals(2, json.get("chipCost").getAsInt());
        assertTrue(EchoThroatBehavior.matchesContract(List.of(profile)),
                "发布模板的契约签名必须让行为门槛命中——行为与数据脱节就是这里红");
    }

    private static ModificationBodyProfile profile(BodyRoute route, BodyStage stage, BodyOrganRole role,
                                                   List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(route, stage, role, Map.of(), Map.of(), listens, outputs);
    }
}
