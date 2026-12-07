package com.arsenalgraft.rule;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 行为扩展点的**单一通道**约束——防止"规则语言"退化成第二个并存系统。
 *
 * <p>目标不是"零 Java"。真正的终态是职责分层:</p>
 * <ul>
 *   <li><b>Java = 原语</b>:必须碰世界的操作(扫实体、改方块、读位移、投递伤害),
 *       以注册的效果/条件/表达式暴露给规则语言;</li>
 *   <li><b>数据 = 策略</b>:何时触发、放多大、什么条件下——全部写规则。</li>
 * </ul>
 *
 * <p>当前 {@code OrganBehavior} / {@code BodyEventOrgan} 的实现类**同时**焊死了原语与策略,
 * 所以它们是要收敛掉的债。这个测试把这笔债变成一个**只能减少的清单**:</p>
 * <ul>
 *   <li>加一个新的行为类而不登记 → 红。新行为默认写规则,写 Java 必须显式登记并写理由。</li>
 *   <li>{@link #PENDING_MIGRATION} 的条数只能降不能升({@link #PENDING_CEILING} 是硬上限)。</li>
 *   <li>迁完一个就从清单里删掉,上限跟着降。清单空了 = 迁移完成。</li>
 * </ul>
 *
 * <p>叙事校准:pressure_forge.json / overlimit_echo.json / amplifier_pass.json 对应的行为
 * 从未以 Java 类存在过(仓库 git 历史核实),它们是<b>新增数据规则</b>而非"迁移"——
 * 因此 {@link #migratedBehavioursAreReallyGone()} 只对历史中真实存在过、现已删除的类
 * 做"确认已消失",不把不存在的类写进清单。</p>
 */
class BehaviorMigrationDebtTest {

    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
            .toAbsolutePath();

    /**
     * <b>原语</b>:必须留在 Java,因为它们做的是规则语言无法表达的世界操作。
     * 它们的长期形态是"被拆成注册效果 + 一条规则",但类本身不会消失。
     */
    private static final Set<String> PRIMITIVES = new TreeSet<>(List.of(
            // 世界改动 / 实体扫描
            "EarthVeinDrillSpine",   // 冲刺穿地形:分帧拆除方块
            "EchoCartographyEye",    // 回声测绘:扫描周边方块结构
            "TerritoryPleura",       // 领域胸膜:范围实体扫描
            "SnifferTurbinate",      // 嗅觉鼻甲:世界内容探测
            "RootWeaveAnchor",       // 根网锚定:环境方块判定
            "ReturnCompassSense",    // 归返罗盘:世界坐标记忆
            "WingMembraneScapula",   // 翼膜肩胛:飞行/位移控制
            "VibrationSense",        // 振动感知:无视线实体扫描
            "MoveEvent",             // 位移采样器:读玩家真实移动
            "ThreatPredictionSense", // 威胁预测:扫描在飞弹射物
            "GripStateSense",        // 握持状态:读物品栏
            "AetherPhaseEngine",     // 机械动力链源头:读已装引擎的**等级**换算输出功率。
                                     // 规则语言没有"读某个已装改造的等级"这个值表达式,
                                     // 与 GripStateSense 读物品栏同类——桥接能力层状态到黑板。
                                     // 若日后补上 {"modification_level": "<id>"} 表达式,这条可迁成数据规则。
            "CombatStanceSense",     // 战斗姿态:读玩家战斗状态
            "InstalledLoadSense",    // 安装负荷:从已装模板算压力基线
            "PhantomLimbLoom",       // 幻肢织机:实体/物品交互
            "TrialAdrenal",          // 试炼肾上腺:玩家状态效果
            "PneumaticLungSac",      // 气动肺囊:呼吸/水下状态
            "SilentVeil",            // 静默者:玩家三维位移采样(规则语言无"没有移动"判定)
            "TidalLung",             // 潮汐肺:读流体/降雨/天气(规则语言无环境判定)
            "OwlEye",                // 夜枭眼:读世界时间(规则语言无 dayTime 读数)
            "ArcaneWings",           // 大威能:魔能飞行(世界操作:改玩家飞行能力)
            "ArcaneSprint",          // 大威能:魔能加速(世界操作:修改移动速度属性)
            "EchoThroat",            // 事件总线重放桥:在 tick 阶段重放已吞入的跨事件快照
            "Synergy"                // 共鸣属性引擎:按已装模板标签动态施加/回收瞬态属性修饰器
    ));

    /**
     * <b>待迁移</b>:纯信号数学,没有碰世界,应当变成数据规则。
     * 迁一个删一行,并把 {@link #PENDING_CEILING} 减 1。
     */
    private static final Set<String> PENDING_MIGRATION = new TreeSet<>(List.of(
            "ArcaneEchoMembrane",
            "AssimilatedMyelin",
            "AtomizedLymph",
            "BloodReserve",
            "BoneClutch",
            "ChemicalLiverLobe",
            "CopperLampMemory",
            "FearEcho",
            "Governor",
            "GovernorAmplifier",
            "ImmuneMemoryGovernor",
            "LodestoneNavel",
            "MomentumBurnGland"
    ));

    /** 待迁移条数的硬上限。只能降。降到 0 = 行为层完全数据化。 */
    private static final int PENDING_CEILING = 13;

    private static final Pattern REGISTRATION =
            Pattern.compile("BodyOrganRegistry\\.register\\(new (?:[\\w.]+\\.)?(\\w+)Behavior\\(\\)\\)");
    private static final Pattern ANY_REGISTER_CALL =
            Pattern.compile("BodyOrganRegistry\\.register\\(");

    @Test
    void everyRegisteredBehaviourIsAccountedFor() {
        Set<String> registered = registeredBehaviours();
        int totalRegisterCalls = countRegisterCalls();
        assertEquals(totalRegisterCalls - 1, registered.size(),
                "BodyOrgans.java 中存在未被 REGISTRATION 正则识别的 BodyOrganRegistry.register(...) 调用（除 RuleDrivenOrganBehavior 桥接外）");
        Set<String> known = new LinkedHashSet<>(PRIMITIVES);
        known.addAll(PENDING_MIGRATION);

        Set<String> unlisted = new TreeSet<>(registered);
        unlisted.removeAll(known);
        assertTrue(unlisted.isEmpty(),
                "新增的行为类未登记: " + unlisted + "\n"
                        + "新行为默认应当写成数据规则(docs/rule-language.md)。确实需要 Java 时,"
                        + "把它加进 PRIMITIVES 并注明它做的是哪种世界操作;"
                        + "如果它只是信号数学,加进 PENDING_MIGRATION 并同步抬高上限——"
                        + "但那等于主动增加迁移债,应当先问清楚为什么不能写规则。");

        Set<String> stale = new TreeSet<>(known);
        stale.removeAll(registered);
        assertTrue(stale.isEmpty(),
                "清单里的行为已不再注册,应从清单删除(迁完了就把上限减掉): " + stale);
    }

    @Test
    void migrationDebtOnlyShrinks() {
        assertEquals(PENDING_CEILING, PENDING_MIGRATION.size(),
                "待迁移清单与上限不一致。迁完一个 → 删一行 + 上限减 1;"
                        + "如果是想往上加,先说明为什么这个行为不能写成规则。");
        assertTrue(PENDING_CEILING <= 13,
                "待迁移上限只能降不能升,当前 " + PENDING_CEILING);
    }

    @Test
    void migratedBehavioursAreReallyGone() {
        // 数据化实现的类必须真的从源码树消失,而不是留着不注册——留着就是第二套心智模型的种子。
        // 以下名字全部经 git 历史核实(git log --all --objects)真实存在过并被删除。
        // PressureForgeBehavior / OverlimitEchoBehavior / AmplifierPassOrgan 从未作为类存在过——
        // pressure_forge.json / overlimit_echo.json / amplifier_pass.json 是新增数据规则而非迁移,
        // 对它们的"确认已消失"是验证不存在类的缺席(空洞断言),故不在此列。
        List<String> migrated = List.of(
                "BloodRageGlandBehavior", "StoredImpactAttackModifier", "MechanicalHeatReactor",
                "ShieldParryModifier", "KineticStoreReactor", "ArcanePressureCastReactor",
                "InertialFlywheelMoveReactor");
        for (String name : migrated) {
            assertTrue(findSource(name).isEmpty(),
                    name + " 已数据化(类应删除),但源码仍在: " + findSource(name));
        }
    }

    private static Set<String> registeredBehaviours() {
        String source = read(ROOT.resolve("src/main/java/com/arsenalgraft/body/organ/BodyOrgans.java"));
        Set<String> names = new TreeSet<>();
        Matcher matcher = REGISTRATION.matcher(source);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static int countRegisterCalls() {
        String source = read(ROOT.resolve("src/main/java/com/arsenalgraft/body/organ/BodyOrgans.java"));
        int count = 0;
        Matcher matcher = ANY_REGISTER_CALL.matcher(source);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static List<Path> findSource(String simpleName) {
        Path java = ROOT.resolve("src/main/java");
        try (Stream<Path> files = Files.walk(java)) {
            return files.filter(path -> path.getFileName().toString().equals(simpleName + ".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
