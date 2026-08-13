package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 潮汐肺行为的纯函数测试:环境折叠真值表 + 契约门控 + 磁盘上发布模板的契约锁定。
 *
 * <p>环境判定不能进规则语言(没有读流体/方块的算子),所以感知逻辑是
 * {@link TidalLungBehavior#evaluate} 这个 MC-free 纯函数,这里直接锁它的真值表;
 * 模板文件再锁"输出 tidal_flow + 内腔槽 + 低成本 + 低负载"的发布契约。</p>
 */
class TidalLungBehaviorTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();
    private static final Path TEMPLATE = ROOT.resolve(
            "src/main/resources/data/arsenalgraft/arsenal_modifications/tidal_lung.json");

    // ---- 纯函数:环境感知折叠 ----

    @Test
    void dryLandIsFullyInactive() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, false, false);

        assertFalse(state.waterBreathing(), "干燥环境不需要供氧");
        assertFalse(state.swimBoost(), "干燥环境没有游泳加速");
        assertEquals(0.0D, state.flow());
        assertFalse(state.active());
    }

    @Test
    void submergedGetsBreathingSwimAndFullFlow() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(true, true, false);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost());
        assertEquals(1.0D, state.flow(), "完全浸没 = 全潮汐强度");
    }

    @Test
    void surfaceSwimmingGetsSwimBoostButNoBreathing() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, true, false);

        assertFalse(state.waterBreathing(), "水面游泳不需要水下呼吸");
        assertTrue(state.swimBoost());
        assertEquals(0.0D, state.flow());
    }

    @Test
    void rainOnLandGetsBreathingButNoSwimBoost() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, false, true);

        assertTrue(state.waterBreathing(), "降雨 = 湿润环境,身体进入潮汐态");
        assertFalse(state.swimBoost(), "陆上降雨绝不套游泳加速(避免雨天走路加速)");
        assertEquals(0.6D, state.flow(), "仅降雨 = 半潮汐强度");
    }

    @Test
    void wadingInRainGetsBoth() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(false, true, true);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost(), "身体已入水,游泳加速生效");
        assertEquals(0.6D, state.flow());
    }

    @Test
    void submergedInRainStaysAtFullFlow() {
        TidalLungBehavior.TidalState state = TidalLungBehavior.evaluate(true, true, true);

        assertTrue(state.waterBreathing());
        assertTrue(state.swimBoost());
        assertEquals(1.0D, state.flow(), "浸没优先级最高,降雨不稀释强度");
    }

    // ---- 契约门控 ----

    @Test
    void contractGateRequiresDeclaredTidalFlowOutput() {
        ModificationBodyProfile tidal = profile(List.of(), List.of(BodySignal.TIDAL_FLOW));
        ModificationBodyProfile unrelated = profile(
                List.of(BodySignal.COMBAT_STANCE), List.of(BodySignal.THREAT_SCORE));

        assertTrue(TidalLungBehavior.matchesContract(List.of(tidal)));
        assertFalse(TidalLungBehavior.matchesContract(List.of(unrelated)));
    }

    // ---- 磁盘上发布的模板契约 ----

    @Test
    void shippedTemplateDeclaresTheTidalLungContract() throws IOException {
        String json = Files.readString(TEMPLATE, StandardCharsets.UTF_8);

        assertTrue(json.contains("\"slotType\": \"INTERNAL\""), "潮汐肺应占内腔槽");
        assertTrue(json.contains("\"maxInstallCount\": 1"));
        assertTrue(json.contains("\"chipCost\": 2"), "低槽位成本");
        assertTrue(json.contains("\"tidal_flow\""), "模板必须声明输出 tidal_flow(行为契约门槛)");
        assertTrue(json.contains("\"metabolic_load\": 1"), "低资源负载");
        assertTrue(json.contains("\"route\": \"survival\""), "环境适应流 = survival 路线");
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.SENSOR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }
}
