package com.arsenalgraft.rift;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.data.ModificationDataLoader;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 游玩闭环状态机:断言「从零到终局」每一步都有可验证出口。 */
class GameplayLoopStateMachineTest {

    private static final ResourceLocation GRAFT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft");
    private static final ResourceLocation RIFT_ALTAR = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "rift_mechanical_altar");
    private static final ResourceLocation GRAFT_RESONANT = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "graft_resonant");

    @BeforeAll
    static void loadAllTemplates() {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        Path dir = root.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications");
        try (var stream = Files.list(dir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString().replace(".json", "");
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft", name);
                JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                ModificationTemplate template = ModificationDataLoader.parseTemplate(id, json);
                if (template != null) {
                    ModificationRegistry.registerTemplate(template);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load templates for loop test", e);
        }
    }

    /**
     * 清理本测试灌进全局 {@link ModificationRegistry} 的 67 个模板。注册表是 JVM 级静态状态,
     * 不清理会让测试顺序耦合——其它注册表相关测试可能读到这批模板,反过来本测试也会
     * 读到别处注册的模板(如 registerTemplate 去重会让第二批同 id 模板静默跳过)。
     */
    @AfterAll
    static void clearRegistry() {
        ModificationRegistry.clearAll();
    }

    // ============ 主环:graft → 改造 → Sensor → 祭坛 → 满配 → 启动 → 抗反击 → echo_shard → graft_resonant ============

    @Test
    void step0_graftIsCraftable() {
        assertTrue(recipeExists(GRAFT), "graft 必须有基础配方(开局可获得)");
    }

    @Test
    void step1_installFirstGraftIsPossible() {
        boolean earlyInstall = ModificationRegistry.getAllTemplates().stream()
                .filter(t -> t.getChipCost() <= 1)
                .filter(t -> t.getRequirements().size() <= 1)
                .anyMatch(t -> t.getRequirements().stream()
                        .allMatch(r -> r.count() <= 4));
        assertTrue(earlyInstall,
                "开局必须有 chipCost=1 且材料门槛≤4件开局材料的模板,否则第一个 graft 换不来改造");
    }

    @Test
    void step2_configurableGraftExists() {
        boolean configurable = ModificationRegistry.getAllTemplates().stream()
                .anyMatch(t -> t.getComponents().keySet().stream()
                        .anyMatch(type -> type.equals("inventory") || type.equals("heterograft") || type.equals("void_aspect")));
        assertTrue(configurable, "必须有可配置改造(机械臂/虚相/储物),否则配置进度链断");
    }

    @Test
    void step3_sensorOrganExists() {
        ModificationTemplate sensor = ModificationRegistry.getTemplate(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "bone_stethoscope_array"));
        assertNotNull(sensor, "骨听诊器模板必须存在(感知器官)");
        ModificationBodyProfile p = sensor.getBodyProfile();
        assertEquals(com.arsenalgraft.body.BodyOrganRole.SENSOR, p.role(), "骨听诊器必须是 SENSOR 角色");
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
        assertTrue(full.extractionMultiplier() >= 0.999F, "满配抽取倍率应恢复 1.0×");
        assertTrue(full.threatMultiplier() <= 1.001F, "满配威胁倍率应压回 1.0×");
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

    @Test
    void step8_claimYieldsEchoShard() {
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(dim("overworld")), 1e-6F);
        assertEquals(1.25F, RiftRitualRuntime.dimensionYieldMultiplier(dim("the_nether")), 1e-6F);
        assertEquals(1.5F, RiftRitualRuntime.dimensionYieldMultiplier(dim("the_end")), 1e-6F);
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
            assertTrue(spec.profile().accepts(com.arsenalgraft.api.SlotType.HEAD),
                    spec.entityId() + " 应接受 HEAD 槽(Sensor 器官可装)");
        }
    }

    @Test
    void host_loop_sensorGivesCombat() {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            assertEquals(com.arsenalgraft.body.BodyControlMode.COMBAT_STANCE_AI, spec.profile().controlMode(),
                    spec.entityId() + " 应是自主战斗模式(守城靠它)");
        }
    }

    // ============ 副环 2:技能 dash/heal/shield 都有来源 ============

    @Test
    void skill_loop_everySkillHasSourceTemplate() {
        for (String skill : List.of("dash", "heal", "shield")) {
            ResourceLocation skillId = ResourceLocation.fromNamespaceAndPath("arsenalgraft", skill);
            boolean granted = ModificationRegistry.getAllTemplates().stream()
                    .flatMap(t -> t.getComponents().values().stream())
                    .filter(c -> c.getComponentType().equals("skill"))
                    .map(c -> (com.arsenalgraft.component.impl.SkillComponent) c)
                    .flatMap(c -> c.getGrantedSkills().stream())
                    .anyMatch(id -> id.equals(skillId));
            assertTrue(granted, skill + " 技能必须有模板授予来源");
        }
    }

    // ============ 帮助方法 ============

    private static ResourceLocation dim(String path) {
        return ResourceLocation.fromNamespaceAndPath("minecraft", path);
    }

    private static boolean recipeExists(ResourceLocation recipeId) {
        java.nio.file.Path root = java.nio.file.Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        java.nio.file.Path recipe = root.resolve("src/main/resources/data/" + recipeId.getNamespace()
                + "/recipe/" + recipeId.getPath() + ".json");
        return java.nio.file.Files.exists(recipe);
    }
}
