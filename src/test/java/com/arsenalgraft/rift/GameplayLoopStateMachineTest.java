package com.arsenalgraft.rift;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyControlMode;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.component.ComponentFactory;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.support.TemplateTestSupport;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 游玩闭环状态机:断言「从零到终局」每一步都有可验证出口。
 *
 * <p>模板数据统一走 {@link TemplateTestSupport}(不再向全局
 * {@link com.arsenalgraft.api.ModificationRegistry} 灌模板——那是测试顺序污染源)。
 * 维度产权、分产和永久缺失的边界归 ConquestLedgerTest，这里保留主线入口。</p>
 */
class GameplayLoopStateMachineTest {

    private static final ResourceLocation GRAFT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft");
    private static final ResourceLocation RIFT_ALTAR = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "rift_mechanical_altar");
    private static final ResourceLocation GRAFT_RESONANT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft_resonant");

    // ============ 主环:graft → 改造 → 三核心 → 阶段首胜 → 持续供给 → 材料回投 ============

    @Test
    void step0_graftIsCraftable() {
        assertTrue(recipeExists(GRAFT), "graft 必须有基础配方(开局可获得)");
    }

    @Test
    void step1_installFirstGraftIsPossible() {
        boolean earlyInstall = TemplateTestSupport.loadAllTemplates().stream()
                .filter(t -> t.getChipCost() <= 1)
                .filter(t -> t.getRequirements().size() <= 1)
                .anyMatch(t -> t.getRequirements().stream()
                        .allMatch(r -> r.count() <= 4));
        assertTrue(earlyInstall,
                "开局必须有 chipCost=1 且材料门槛≤4件开局材料的模板,否则第一个 graft 换不来改造");
    }

    @Test
    void step2_configurableGraftExists() {
        boolean configurable = TemplateTestSupport.loadAllTemplates().stream()
                .anyMatch(t -> t.getComponents().keySet().stream()
                        .anyMatch(type -> type.equals("inventory") || type.equals("heterograft") || type.equals("void_aspect")));
        assertTrue(configurable, "必须有可配置改造(机械臂/虚相/储物),否则配置进度链断");
    }

    @Test
    void step3_sensorOrganExists() {
        ModificationTemplate sensor = TemplateTestSupport.loadTemplate("bone_stethoscope_array");
        ModificationBodyProfile p = sensor.getBodyProfile();
        assertEquals(BodyOrganRole.SENSOR, p.role(), "骨听诊器必须是 SENSOR 角色");
        assertTrue(p.outputs().contains(BodySignal.TARGET_LOCK), "Sensor 必须能输出 target_lock(形成战斗闭环)");
    }

    @Test
    void step4_altarIsCraftable() {
        assertTrue(recipeExists(RIFT_ALTAR), "裂隙祭坛必须有配方");
    }

    @Test
    void conquestVictoryUnlocksPermanentSupplyAndCannotSkipStages() {
        var data = new com.arsenalgraft.rift.conquest.ConquestSavedData();
        var player = java.util.UUID.randomUUID();
        var dimension = ResourceLocation.withDefaultNamespace("overworld");
        assertFalse(data.victory(dimension, 2, List.of(player)));
        assertTrue(data.victory(dimension, 1, List.of(player)));
        var iron = ResourceLocation.withDefaultNamespace("iron_ingot");
        long award = data.account(player).count(iron);
        for (int i = 0; i < 1200; i++) data.tick(java.util.Set.of(player));
        data.settleAll();
        assertTrue(data.account(player).count(iron) > award);
    }

    @Test
    void step9_graftResonantIsTheEndgameLoop() {
        assertTrue(recipeExists(GRAFT_RESONANT), "graft_resonant 必须有配方(echo_shard 回投)");
    }

    // ============ 副环 1:宿主 适配器→部署→装Sensor→守城 ============

    @Test
    void host_loop_adapterCraftableForEachHost() {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            ResourceLocation adapter = ResourceLocation.fromNamespaceAndPath(
                    "arsenalgraft", spec.entityId() + "_adapter");
            assertTrue(recipeExists(adapter), spec.entityId() + " 必须有适配器配方(生存生成入口)");
        }
    }

    @Test
    void host_loop_deploymentNodeAcceptsSensorProfile() {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            assertTrue(spec.profile().accepts(SlotType.HEAD),
                    spec.entityId() + " 应接受 HEAD 槽(Sensor 器官可装)");
        }
    }

    @Test
    void host_loop_sensorGivesCombat() {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            assertEquals(BodyControlMode.COMBAT_STANCE_AI, spec.profile().controlMode(),
                    spec.entityId() + " 应是自主战斗模式(守城靠它)");
        }
    }

    @Test
    void utilityGraftsRemainUsableWithoutActiveSkillsOrRetiredIntegration() {
        assertFalse(ComponentFactory.isRegistered("skill"));
        assertNotNull(TemplateTestSupport.loadTemplate("speed_boost").getComponent("attribute"));
        assertNotNull(TemplateTestSupport.loadTemplate("regeneration_module").getComponent("regen"));
        assertNotNull(TemplateTestSupport.loadTemplate("shield_arm").getComponent("inventory"));
        for (String id : List.of("arcane_warframe", "heterograft_six_arms",
                "hex_core_neural_link", "neural_interface")) {
            assertTrue(TemplateTestSupport.loadTemplate(id).hasRequiredMods(), id + " 不依赖已退场的集成");
        }
        for (ModificationTemplate template : TemplateTestSupport.loadAllTemplates()) {
            assertFalse(template.getComponents().containsKey("skill"), template.getId().toString());
            assertFalse(template.getRequiredMods().contains("axiomcore"), template.getId().toString());
        }
    }

    // ============ 帮助方法 ============

    private static boolean recipeExists(ResourceLocation recipeId) {
        return TemplateTestSupport.recipeExists(recipeId.getNamespace(), recipeId.getPath());
    }
}
