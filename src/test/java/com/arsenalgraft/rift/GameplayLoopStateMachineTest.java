package com.arsenalgraft.rift;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyControlMode;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.component.impl.SkillComponent;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.support.TemplateTestSupport;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 游玩闭环状态机:断言「从零到终局」每一步都有可验证出口。
 *
 * <p>模板数据统一走 {@link TemplateTestSupport}(不再向全局
 * {@link com.arsenalgraft.api.ModificationRegistry} 灌模板——那是测试顺序污染源)。
 * 纯函数数值断言(满配倍率/维度产率)归 {@code RiftRitualStructureTuningTest},这里只留叙事步。</p>
 */
class GameplayLoopStateMachineTest {

    private static final ResourceLocation GRAFT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft");
    private static final ResourceLocation RIFT_ALTAR = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "rift_mechanical_altar");
    private static final ResourceLocation GRAFT_RESONANT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft_resonant");

    // ============ 主环:graft → 改造 → Sensor → 祭坛 → 满配 → 启动 → 抗反击 → echo_shard → graft_resonant ============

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
    void step5_strongholdCanBeComplete() {
        RiftRitualStructure full = new RiftRitualStructure(25, 13, 1, 4, 4, 2, 1, 1);
        assertTrue(full.completeStronghold(), "标准满配(25占地+13节点)必须判为 completeStronghold");
        // 满配倍率=1.0× 的数值断言归 RiftRitualStructureTuningTest,这里只留叙事步。
    }

    @Test
    void step6_startTransitionsToRunning() {
        assertTrue(RiftRitualRuntime.acceptsBacklashDamage(RiftRitualPhase.PRIMING),
                "PRIMING 应接受反击(启动即有威胁)");
        assertTrue(RiftRitualRuntime.acceptsBacklashDamage(RiftRitualPhase.RUNNING),
                "RUNNING 应接受反击");
    }

    @Test
    void step7_backlashDamageScalesWithPhase() {
        float priming = RiftRitualRuntime.applyBacklashDamage(0.0F, RiftRitualPhase.PRIMING, 2);
        float running = RiftRitualRuntime.applyBacklashDamage(0.0F, RiftRitualPhase.RUNNING, 2);
        float strained = RiftRitualRuntime.applyBacklashDamage(0.0F, RiftRitualPhase.STRAINED, 2);
        assertTrue(running > priming, "RUNNING 反击应比 PRIMING 强");
        assertTrue(strained > running, "STRAINED 反击应比 RUNNING 强");
    }

    // step8(领取产率 1.0/1.25/1.5)的数值断言归 RiftRitualStructureTuningTest.dimensionYieldFollowsRiskLadder,
    // 叙事从抗反击直接走到产出回投,不再重复同一张产率表。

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

    // ============ 副环 2:技能 dash/heal/shield 都有来源 ============

    @Test
    void skill_loop_everySkillHasSourceTemplate() {
        for (String skill : List.of("dash", "heal", "shield")) {
            ResourceLocation skillId = ResourceLocation.fromNamespaceAndPath("arsenalgraft", skill);
            boolean granted = TemplateTestSupport.loadAllTemplates().stream()
                    .flatMap(t -> t.getComponents().values().stream())
                    .filter(c -> c.getComponentType().equals("skill"))
                    .map(c -> (SkillComponent) c)
                    .flatMap(c -> c.getGrantedSkills().stream())
                    .anyMatch(id -> id.equals(skillId));
            assertTrue(granted, skill + " 技能必须有模板授予来源");
        }
    }

    // ============ 帮助方法 ============

    private static boolean recipeExists(ResourceLocation recipeId) {
        return TemplateTestSupport.recipeExists(recipeId.getNamespace(), recipeId.getPath());
    }
}
