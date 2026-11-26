package com.arsenalgraft.policy;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测试增长政策护栏 —— 「至少不允许暴力增长」的机器闸门。
 *
 * <p>2026-08-14 测试套件瘦身(711 → 676 方法,129 → 108 类)后立下的三条规矩:</p>
 *
 * <ol>
 *   <li><b>预算制</b>:测试类数与测试方法总数有硬上限。逼近上限时先合并/精简,
 *       而不是直接抬价——抬价必须在这里改常量并写理由。</li>
 *   <li><b>登记制</b>:任何未登记的新测试类直接红。新测试<b>默认进共享框架</b>
 *       (模板数据卫生 → {@code TemplateAuditTest};单模板规则场景 →
 *       {@code TemplateRuleScenarioTest};AutoShot 验收账本 → {@code RiftAutoShotValidationTest};
 *       布局几何验收 → {@code RiftLayoutAuditTest})。确需独立类(真正的新 Java 原语)时,
 *       把它加进 {@link #REGISTERED_CLASSES} 并写理由——登记动作本身就是一次人工审查。</li>
 *   <li><b>禁回潮</b>:被合并掉的专属测试形态(每模板一个专属规则测试类、每器官一个
 *       行为测试类、每验收对象一个 Validation 类、artAudit 门控的幻影覆盖)不得以新名字复活。
 *       它们要么进共享框架,要么登记并解释为什么非独立不可。</li>
 * </ol>
 *
 * <p>扫描基于 {@code src/test/java} 源文件(注解行计数),不是 JUnit 运行计数——
 * 它要管住的是"写测试的人",而不是"跑测试的人"。</p>
 */
class TestGrowthPolicyTest {

    // =====================================================================
    // 预算(改这里必须写理由)
    // =====================================================================

    /**
     * 测试类数上限。
     *
     * <p>2026-08-14 瘦身基线 108 类 + 7 个登记名额 = 旧预算 115。2026-10-16 与
     * {@link #TEST_METHOD_BUDGET} 同批重定（实测 114 类 ⇒ 预算 120），理由与复算方式
     * 见下方 2026-10-16 那段注释。</p>
     */
    static final int TEST_CLASS_BUDGET = 120;

    /**
     * 测试方法数上限。
     *
     * <p>2026-08-17:修复计数正则缺 MULTILINE 导致的恒绿后,首次真实计数 727
     * (旧预算 710 在闸门失效期间已被悄悄突破)。按"基线+5%"重定预算 765;
     * 抬价理由:超出的方法是闸门失效期间正常合入的回归测试,回删损失大于保留。</p>
     */
    // 2026-09-05：实机审查发现旧 762 项未覆盖的账本维度、卸载副作用、权限来源、
    // 缓存内存预算与山体往返边界。新增的是可失败的行为回归，不是模板重复校验；
    // 布局／AutoShot 仍复用共享测试。为本轮整改保留最多 48 个方法，类预算不提高。
    // 2026-09-21 全仓审计：实测 810/810 顶格、方法余量为零（整改期曾被迫合并断言腾名额）。
    // 当时未改预算，把两个选项交业主决定。
    //
    // 2026-10-16 业主指令下的重定（方法 810 → 850、类 114 → 120）。抬价前**先走完了合并路线**，
    // 且这次是可复算的：`node tools/audit-test-duplication.cjs` 扫全部 114 类 / 810 个方法，
    // 规范化后完全同形的只有 4 组、方法内 token 相似度 ≥0.90 的只有 8 对；逐对核对后**语义各不相同**
    // （例：`combatStanceGuardWhenTargetLocked` 管「锁定目标时不抬姿态」、`combatStanceRisesWithThreatScore`
    // 管「威胁分高时抬姿态」；`rejectsLargeCoreWhenVesselIsHidden` 与 `rejectsLargeCoreWhenSingleTowerDominates`
    // 是两条不同的拒绝理由）。它们共用形状，但不是同一行为的重复 ⇒ 参数化只会把「哪个行为坏了」
    // 从方法名里抹掉，换来 4 个名额，亏。
    // 零余量的代价已有两处实据：整改期被迫把断言并入既有方法腾名额（内腔场景、地脉钻脊场景），
    // 失败时只知道哪个方法红了、不知道哪条断言断了——这恰好违背预算制的本意（防暴力增长，不是逼人把测试写坏）。
    // 抬价规矩沿用本文件 2026-08-17 的先例，并补一条防滚雪球：预算 = **抬价时的实测值** + 5%（取整到 10），
    // 不得拿旧预算当基线。810 × 1.05 ≈ 850；114 × 1.05 ≈ 120。
    // 义务：下次触顶前先跑同一套审计脚本、把读数贴进本条注释，再决定合并还是抬价。
    static final int TEST_METHOD_BUDGET = 850;

    // =====================================================================
    // 共享框架:新测试的默认归属(新增共享框架也要登记到这里)
    // =====================================================================

    static final Set<String> SHARED_HARNESSES = Set.of(
            "TemplateAuditTest",
            "TemplateRuleScenarioTest",
            "RiftAutoShotValidationTest",
            "RiftLayoutAuditTest",
            "BodyPrimitiveScenarioTest",
            "BodyMovementPrimitiveTest"
    );

    // =====================================================================
    // 登记制:2026-08-14 瘦身基线后允许存在的全部测试类。
    // 新类必须出现在这里(或成为新的共享框架并同时登记),否则测试红。
    // =====================================================================

    static final Set<String> REGISTERED_CLASSES = Set.of(
            // 装备印记是新的物品持久原语，覆盖磨损、报价和属性合并；不按路线或装备拆类。
            "EquipmentGraftTest",
            "RangedWeaponComponentTest", // 真实兵器新增的锁定／资源门槛和实例冷却原语。
            // 独立世界描述是新增持久原语，覆盖冻结生成配置与身份隔离；实际存储生命周期由共享实机流程验证。
            "RealmRecordTest",
            // 三核共用的区段完成通知合并器；覆盖等待上传、迟到完成和退出清理，不按核心拆类。
            "ConquestTerrainVisibilityTest",
            // 三核心共用的旋转模型、细分碰撞和阶段缩放原语，不按路线或美术资源拆分。
            "CoreModelGeometryTest",
            // 维度账本是新的跨玩家持久原语，覆盖分数、产权分段、大额及永久缺失；不按资源拆类。
            "ConquestLedgerTest",
            // 飞行与疾走共用的属性来源／生命周期回归，避免每器官一个测试类。
            "BodyMovementPrimitiveTest",
            // 采矿三路线共享的时序和空间运动原语；不按单路线拆类。
            "MiningManifestEffectsTest",
            // 共享动画缓存的可达几何预算，不依赖图像存在或源代码字符串。
            "GraftFrameCacheTest",
            // 两种结构数据消费者的互斥路由及真实安装／停用状态门槛。
            "MountainContractTest",
            // 压缩数据编解码与相对坐标原语，独立于任何单模板规则。
            "MountainScannerTest",
            // 独立类理由:以太相「主观时间」换算是一条新的纯数学原语(同一时间倍率在
            // 两个参考系里互为倒数),被镜头/屏幕/世界三层渲染共用。它不属于任何模板或
            // 器官,塞不进 TemplateAuditTest 之类的共享框架;倒数关系与钳位若回归,
            // 三层视觉会同时错且极难在实机里定位,故保留独立断言。
            "AetherPhaseSubjectiveTimeTest",
            // 独立类理由:机械动力链的功率曲线标定点。"Lv3 带不动全部三支转化器、Lv4 能带动"
            // 决定了前期是否需要在转化器之间取舍;这条标定漂移时玩法会悄悄消失而不报错。
            "AetherPhaseEngineOutputTest",
            "AetherPhaseTimeFieldTest",
            "ArsenalCapabilitiesRespawnTest",
            "ArsenalHudRendererTest",
            "AttributeComponentTest",
            "AutoAttackComponentTest",
            "BehaviorMigrationDebtTest",
            "BodyCastDefendEventTest",
            "BodyEventDispatcherTest",
            "BodyHostCombatBrainTest",
            "BodyHostEntitySpecTest",
            "BodyHostModificationInventoryTest",
            "BodyHostProfileTest",
            "BodyInertiaSignalsTest",
            "BodyLoadAnalyzerTest",
            "BodyOrgansBootstrapTest",
            "BodySignalDiagnosticsTest",
            "BodySignalEventPacketTest",
            "BodySignalNetworkTest",
            "BodyThreatPredictionHandlerTest",
            "BodyTickPipelineTest",
            "BodyTuningLoaderTest",
            "BuildDpsModelAmplifierTest",
            "BuildDpsModelRuleAmplifierTest",
            "BuildIndexTest",
            "CatalogRouteLayoutTest",
            "ClientModificationCatalogTest",
            "CombatStanceSenseBehaviorTest",
            "CombatTargetingTest",
            "ComponentFactoryJsonTest",
            "CopperLampMemoryBehaviorTest",
            "DuelScaleInvarianceTest",
            "EchoThroatTest",
            "EffectComponentTest",
            "EnergyVfxPrimitivesTest",
            "GameplayLoopStateMachineTest",
            "GripStateSenseBehaviorTest",
            "GripTypeTest",
            "HealthMetricsTest",
            "HeterograftComponentLogicTest",
            "HexCoreComponentTest",
            "InstalledModificationSerializationTest",
            "InventoryComponentLogicTest",
            "IronsSpellsCompatTest",
            "LanguageCoverageTest",
            "MagicTargetingComponentTest",
            "MechanicalArmAnimationManagerTest",
            "MechanicalArmCuboidRendererTest",
            "MechanicalArmKinematicsTest",
            "MechanicalArmPartTemplateTest",
            "MigratedRulesLoadBearingTest",
            "MineTuningTest",
            "ModificationActionPacketTest",
            "ModificationComponentMenuTest",
            "ModificationDataLoaderTest",
            "ModificationRegistryTest",
            "MonsterPressureScalingTest",
            "MultiWeaponAttackHandlerTest",
            "OwlEyeBehaviorTest",
            "PacketCodecRoundTripTest",
            "PacketGuardTest",
            "PlayerBodySignalRuntimeTest",
            "PlayerModificationDataTest",
            "RegenComponentTest",
            "RiftAutoShotValidationTest",
            "RiftCoreModelValidationTest",
            "RiftCoreModularResourceTest",
            "RiftCorePartTemplateTest",
            "RiftCoreScaleValidationTest",
            "RiftCoreStyleSheetValidationTest",
            "RiftCuboidRendererTest",
            "RiftDebugPreviewStateTest",
            "RiftEnvironmentVisualsTest",
            "RiftLayoutAuditTest",
            "RiftPanelLayoutTest",
            "RiftRitualSnapshotTest",
            "RiftRitualSoundPlannerTest",
            "RiftRitualStateTest",
            "RiftRitualStructureTuningTest",
            "RuleDamageChainGuardTest",
            "RuleDamageLayerTest",
            "RuleEngineTest",
            "RuleLanguageTest",
            "RuleOrderingTest",
            "RuleParserTest",
            "RuntimeDocsBoundaryTest",
            "SecondaryWeaponAttributeHandlerTest",
            "SignalIconsTest",
            "SilentVeilBehaviorTest",
            "SlotCapacityTest",
            "SlotFilterTest",
            "SlotTypeAliasTest",
            "SlotTypeTest",
            "SurvivalProgressionDataTest",
            "SyncCatalogPacketTest",
            "SynergyBehaviorTest",
            "SynergyDataLoaderTest",
            "SynergyResolverTest",
            "TemplateAuditTest",
            "TemplateRuleScenarioTest",
            "TestGrowthPolicyTest",
            "TidalLungBehaviorTest",
            "VanillaSecondaryAttackExecutorTest",
            "VibrationSenseBehaviorTest",
            "VoidAspectBookInertiaTest",
            "VoidAspectCastingPoseTest",
            "VoidAspectComponentTest",
            "WeaponCooldownManagerTest",
            "WeaponSwingPacketTest"
    );

    // =====================================================================
    // 断言
    // =====================================================================

    @Test
    void testClassCountStaysWithinBudget() {
        int classes = testClasses().size();
        assertTrue(classes <= TEST_CLASS_BUDGET,
                "测试类数 " + classes + " 超过预算 " + TEST_CLASS_BUDGET
                        + "。先合并进共享框架(TemplateAuditTest / TemplateRuleScenarioTest / "
                        + "RiftAutoShotValidationTest / RiftLayoutAuditTest),确需新增类时"
                        + "把 TestGrowthPolicyTest.TEST_CLASS_BUDGET 抬高并写理由。");
    }

    @Test
    void testMethodCountStaysWithinBudget() {
        int methods = totalTestMethods();
        assertTrue(methods <= TEST_METHOD_BUDGET,
                "测试方法数 " + methods + " 超过预算 " + TEST_METHOD_BUDGET
                        + "。先精简重复断言,不要直接抬价;确需抬价时改常量并写理由。");
    }

    @Test
    void everyTestClassIsRegisteredOrShared() {
        Set<String> unregistered = new TreeSet<>();
        for (String className : testClasses()) {
            if (!REGISTERED_CLASSES.contains(className) && !SHARED_HARNESSES.contains(className)) {
                unregistered.add(className);
            }
        }
        assertTrue(unregistered.isEmpty(),
                "未登记的测试类: " + unregistered + "\n"
                        + "新测试默认进共享框架:"
                        + "模板数据卫生 → data/TemplateAuditTest;"
                        + "单模板规则场景 → rule/TemplateRuleScenarioTest;"
                        + "AutoShot 验收账本 → client/rift/RiftAutoShotValidationTest;"
                        + "布局几何验收 → client/gui/panel/RiftLayoutAuditTest。\n"
                        + "确需独立类(真正的新 Java 原语)时,把它加进"
                        + " TestGrowthPolicyTest.REGISTERED_CLASSES 并写理由——"
                        + "登记动作本身就是一次人工审查。禁止以新名字复活被合并掉的"
                        + "专属测试形态(每模板一个规则测试类 / 每器官一个行为测试类 /"
                        + "每验收对象一个 Validation 类 / artAudit 门控的幻影覆盖)。");
    }

    /**
     * dist 隔离闸门:非 client 包禁止编译期引用客户端类。
     *
     * <p>专用服务器上这会 NoClassDefFoundError。合法入口只有两处字符串反射
     * (ArsenalGraft.registerClient / ClientPacketBridge),不在本扫描范围;
     * 手写 Gson 的 ModificationDataLoader 等数据层历史上无违规,此测试防止回潮。</p>
     */
    @Test
    void commonPackagesMustNotReferenceClientClasses() {
        Path mainRoot = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath()
                .resolve("src/main/java");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(mainRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java")).toList()) {
                String relative = mainRoot.relativize(file).toString();
                // Windows 下 relativize 返回反斜杠路径,统一成斜杠再判断包前缀。
                if (relative.replace('\\', '/').contains("com/arsenalgraft/client/")) {
                    continue;
                }
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import com.arsenalgraft.client.")
                            || trimmed.startsWith("import net.minecraft.client.")) {
                        violations.add(relative + ": " + trimmed);
                    } else if (!trimmed.startsWith("//") && !trimmed.startsWith("*")
                            && trimmed.contains("net.minecraft.client.")) {
                        // 全限定名内联用法(import 之外的崩溃源);javadoc/注释行已跳过。
                        violations.add(relative + ": " + trimmed);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("扫不到主源码目录: " + mainRoot, e);
        }
        assertTrue(violations.isEmpty(),
                "common 代码出现客户端类引用(专用服会类加载崩溃):\n"
                        + String.join("\n", violations));
    }

    @Test
    void mainSourcesMustNotImportAwtOrContainValidationProbes() {
        Path mainRoot = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath()
                .resolve("src/main/java");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(mainRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java")).toList()) {
                String relative = mainRoot.relativize(file).toString().replace('\\', '/');
                String name = file.getFileName().toString();
                if (name.endsWith("Validation.java") || name.endsWith("ValidationSwitch.java")) {
                    violations.add("validation probe in src/main: " + relative);
                }
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import java.awt.")
                            || trimmed.startsWith("import javax.imageio.")
                            || (!trimmed.startsWith("//") && !trimmed.startsWith("*")
                            && trimmed.contains("java.awt.image.BufferedImage"))) {
                        violations.add("AWT/ImageIO reference in src/main: " + relative + ": " + trimmed);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("扫不到主源码目录: " + mainRoot, e);
        }
        assertTrue(violations.isEmpty(),
                "生产源集禁止出现 AWT/BufferedImage 依赖或自动化验收探针类:\n"
                        + String.join("\n", violations));
    }

    // =====================================================================
    // 扫描工具
    // =====================================================================

    private static final Path TEST_ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath()
            .resolve("src/test/java");

    // MULTILINE 必不可少:不带时 ^…$ 锚定整个文件字符串,对真实源文件永远匹配不到,
    // 计数恒为 0、断言恒绿——2026-08-17 审查发现该闸门已静默失效一段时间(实际 727 已超 710)。
    // 2026-10-09 框架审查:原写作 "\s",而 Java 15 起 \s 是合法转义=一个空格字符(不是正则空白类),
    // 于是这条正则实际是 "^ *@Test *$"——只认空格缩进,制表符缩进与行尾注释都数不到。
    // 与上面那次同属"静默削弱":当时靠所有测试都用 4 空格缩进侥幸成立。改回正则空白类 \\s。
    private static final Pattern TEST_ANNOTATION = Pattern.compile(
            "^\\s*@(Test|ParameterizedTest|RepeatedTest)\\s*$", Pattern.MULTILINE);

    /** 全部测试类简单名(按文件命名,不含目录)。 */
    private static List<String> testClasses() {
        try (Stream<Path> files = Files.walk(TEST_ROOT)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("Test.java"))
                    .map(path -> path.getFileName().toString().replace(".java", ""))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("扫不到测试目录: " + TEST_ROOT, e);
        }
    }

    /** 测试方法总数:按注解行计数(与 JUnit 运行计数一致,见瘦身基线 676)。 */
    private static int totalTestMethods() {
        int count = 0;
        try (Stream<Path> files = Files.walk(TEST_ROOT)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("Test.java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher matcher = TEST_ANNOTATION.matcher(source);
                while (matcher.find()) {
                    count++;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("读不到测试源码: " + TEST_ROOT, e);
        }
        return count;
    }
}
