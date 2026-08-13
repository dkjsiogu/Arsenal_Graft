package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.SlotCapacity;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;
import com.arsenalgraft.sim.HealthMetrics.BuildEntry;
import com.arsenalgraft.sim.HealthMetrics.Report;
import com.arsenalgraft.support.McBootstrap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * 战斗模拟器 CLI 入口。运行：./gradlew runCombatSimulator
 *
 * <p>流程：加载真实模板+协同 → 流式枚举全部合法构筑 → 打桩 DPS 排行（top-K）→
 * 决斗胜率矩阵（代表构筑）→ 健康度报告 → 写 build/combat-sim-report.md。</p>
 */
public final class CombatSimulatorMain {

    /** top-K 保留条数(报告只用 TOP_PERCENT,但多留余量看分布)。 */
    private static final int TOP_K = 2000;

    /** 采样枚举上限:30 件×72 模板空间 ~10^20,采样前 300 万即均匀代表生态。 */
    private static final long MAX_SAMPLED_BUILDS = 1_000_000L;

    /** 全量 DPS 采样步长(Gini/均值用,不必全存)。 */
    private static final int SAMPLE_EVERY = 50;

    private CombatSimulatorMain() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Arsenal Graft 战斗模拟器 ===");
        McBootstrap.ensureBootstrap();

        List<ModificationTemplate> templates = SimDataLoader.loadTemplates();
        // 等级化展开(深度构筑 §4.3):levelable 模板 → id_lvL 虚拟模板(chipCost×L、
        // amplifies 按 growth^(L-1) 缩放)。默认关闭——运行时 upgradeModification 未落地,
        // 玩家拿不到等级放大器,模拟器默认模拟玩家玩得到的游戏;
        // -PsimLeveled 显式开启设计预演(报告头部会标注)。
        templates = LeveledTemplateFactory.expand(templates);
        if (Boolean.getBoolean("arsenalgraft.sim.levels")) {
            System.out.println("[模式] 等级化预演:开启(-PsimLeveled),构筑可含 lv2-5 放大器");
        } else {
            System.out.println("[模式] 当前真实:等级化关闭(upgradeModification 未落地),无 lv>1 放大器");
        }
        SimDataLoader.applySynergies();
        System.out.println("加载模板 " + templates.size() + " 个,协同规则 "
                + SimDataLoader.synergies().size() + " 条");

        // 玩家玩法:--evaluate 机械臂,机械臂 评估指定构筑 DPS
        //         --duel "构筑A | 构筑B" 直接对战,输出胜率
        for (int i = 0; i < args.length; i++) {
            if ("--duel".equals(args[i]) && i + 1 < args.length) {
                duel(templates, args[i + 1]);
                return;
            }
            if ("--evaluate".equals(args[i]) && i + 1 < args.length) {
                evaluate(templates, args[i + 1]);
                return;
            }
        }

        // 1) 枚举 + 打分,维护 AoE top 和单体 top 两个堆 + 抽样
        PriorityQueue<BuildEntry> aoeTopHeap = new PriorityQueue<>(
                Comparator.comparingDouble((BuildEntry e) -> e.stats().aoeDps()));
        PriorityQueue<BuildEntry> singleTopHeap = new PriorityQueue<>(
                Comparator.comparingDouble((BuildEntry e) -> e.stats().dps()));
        // 决斗代表 reservoir：全量均匀采样,覆盖坦克/纯施法/玻璃炮等非顶尖构筑
        List<BuildEntry> duelReservoir = new ArrayList<>();
        java.util.Random rnd = new java.util.Random(SimConstants.DUEL_RESERVOIR_SEED);
        long[] reservoirCount = {0};
        List<Double> dpsSample = new ArrayList<>();
        // 放大器生态采样(深度构筑 §4 报告项):与 dpsSample 同节奏,统计渗透/乘区/环。
        List<Double> ampMultSample = new ArrayList<>();
        long[] ampBuilds = {0}, ampEntries = {0}, ampCycles = {0};
        long[] count = {0};
        BuildEnumerator enumerator = new BuildEnumerator(templates);
        // 30 件 × 72 模板合法空间 ~10^20,全量遍历跑不完 → 采样前 N 个(DFS 前段已跨槽位多样)。
        enumerator.forEachBuildSampled(build -> {
            // 芯片预算:超出玩家可负担的 graft 总成本,构筑不合法(真实稀缺,非惩罚)。
            // 此前忽略 chipCost,全堆 10 件免费 → 决斗 96% 碾压;预算下必须择优。
            if (chipCost(build) > SimConstants.CHIP_BUDGET) {
                return;
            }
            count[0]++;
            BuildStats stats = BuildDpsModel.evaluate(build);
            if (count[0] % SAMPLE_EVERY == 0) {
                dpsSample.add(stats.dps());
                var amp = stats.amplifier();
                ampMultSample.add(amp.totalMult());
                if (amp.entryCount() > 0) {
                    ampBuilds[0]++;
                }
                ampEntries[0] += amp.entryCount();
                if (amp.cycle()) {
                    ampCycles[0]++;
                }
            }
            aoeTopHeap.add(new BuildEntry(build, stats));
            singleTopHeap.add(new BuildEntry(build, stats));
            if (aoeTopHeap.size() > TOP_K) {
                aoeTopHeap.poll();
            }
            if (singleTopHeap.size() > TOP_K) {
                singleTopHeap.poll();
            }
            // reservoir:第 n 个构筑以 RES/n 概率进池(替换随机槽)
            long n = reservoirCount[0]++;
            BuildEntry entry = new BuildEntry(build, stats);
            if (n < SimConstants.DUEL_RESERVOIR_SIZE) {
                duelReservoir.add(entry);
            } else if (rnd.nextInt((int) n + 1) < SimConstants.DUEL_RESERVOIR_SIZE) {
                duelReservoir.set(rnd.nextInt(SimConstants.DUEL_RESERVOIR_SIZE), entry);
            }
        }, MAX_SAMPLED_BUILDS);
        long totalBuilds = count[0];
        System.out.println("采样构筑数(上限 " + MAX_SAMPLED_BUILDS + "): " + totalBuilds);

        List<BuildEntry> aoeTopEntries = new ArrayList<>(aoeTopHeap);
        aoeTopEntries.sort(Comparator.comparingDouble((BuildEntry e) -> -e.stats().aoeDps()));
        List<BuildEntry> singleTopEntries = new ArrayList<>(singleTopHeap);
        singleTopEntries.sort(Comparator.comparingDouble((BuildEntry e) -> -e.stats().dps()));

        // 2) 决斗胜率矩阵(代表构筑:reservoir 池先剔除地板构筑,再画像多样化工挑 K)
        double floorDps = median(dpsSample) * SimConstants.DUEL_FLOOR_MULTIPLIER;
        List<BuildEntry> viableReservoir = duelViable(duelReservoir, floorDps);
        System.out.printf("决斗 reservoir 池 %d 个,剔除地板后 %d 个(DPS≥%.0f),reservoir 均值 %.0f 中位 %.0f 最大 %.0f%n",
                duelReservoir.size(), viableReservoir.size(), floorDps,
                dpsSample.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                median(dpsSample),
                dpsSample.stream().mapToDouble(Double::doubleValue).max().orElse(0));
        List<BuildEntry> duelBuilds = sampleDuelBuilds(viableReservoir);
        System.out.println("决斗代表构筑: " + duelBuilds.size() + " 个");
        double[][] winMatrix = DuelSimulator.winMatrix(
                duelBuilds.stream().map(BuildEntry::stats).toList());

        // 3) 健康度报告(死模板用两 top 并集判定)
        HealthMetrics.AmplifierAggregates ampAgg = new HealthMetrics.AmplifierAggregates(
                ampBuilds[0], ampMultSample.size(), ampEntries[0],
                ampMultSample.stream().mapToDouble(Double::doubleValue).average().orElse(1.0),
                ampMultSample.stream().mapToDouble(Double::doubleValue).max().orElse(1.0),
                ampCycles[0]);
        Report report = HealthMetrics.compute(
                (int) totalBuilds, aoeTopEntries, singleTopEntries,
                templates, SimDataLoader.synergies(), dpsSample, ampAgg);

        // 4) 输出(HEAT 关 = noheat 版写独立文件,避免两版互相覆盖)
        String md = renderMarkdown(report, duelBuilds, winMatrix);
        System.out.println("=== 决斗主宰模板清单 ===");
        for (int a = 0; a < duelBuilds.size(); a++) {
            double avgWin = averageWin(winMatrix, a);
            if (avgWin > 0.65) {
                System.out.println("主宰[" + a + "] 胜率" + String.format("%.0f%%", avgWin * 100)
                        + " 模板: " + templateIds(duelBuilds.get(a)));
            }
        }
        // 默认(当前真实,heat 关)写主报告;heat 设计预演写 -heat 版,避免覆盖。
        String file = SimConstants.HEAT_ENABLED
                ? "combat-sim-report-heat.md" : "combat-sim-report.md";
        Path out = Path.of(System.getProperty("arsenalgraft.projectDir", ""),
                "build", file);
        Files.writeString(out, md, StandardCharsets.UTF_8);
        System.out.println("report written: " + out.toAbsolutePath());
        System.out.println(renderAsciiSummary(report, duelBuilds));
    }

    /** 剔除地板构筑(DPS < floor 的残废组法/半成品,只会被全堆流无脑碾压,稀释克制关系)。 */
    private static List<BuildEntry> duelViable(List<BuildEntry> pool, double floorDps) {
        List<BuildEntry> viable = new ArrayList<>();
        for (BuildEntry entry : pool) {
            if (entry.stats().dps() >= floorDps) {
                viable.add(entry);
            }
        }
        return viable;
    }

    /**
     * 采样决斗代表构筑：从可行池做画像多样化工。
     * 每轮取与已选集合画像距离最小的未选构筑,贪心选最"远"的,让坦克/玻璃炮/
     * 纯施法都有代表,测得出克制关系而非全堆变体互殴。
     */
    private static List<BuildEntry> sampleDuelBuilds(List<BuildEntry> pool) {
        if (pool.size() <= 2) {
            return pool;
        }
        int k = SimConstants.DUEL_SAMPLE_SIZE;
        if (pool.size() <= k) {
            return pool;
        }
        // 锚点 = 两端极端(DPS 最高 / eHP 最高),避免全挤在中间
        List<BuildEntry> result = new ArrayList<>();
        BuildEntry maxDps = pool.get(0), maxEhp = pool.get(0);
        for (BuildEntry entry : pool) {
            if (entry.stats().dps() > maxDps.stats().dps()) {
                maxDps = entry;
            }
            if (entry.stats().ehp() > maxEhp.stats().ehp()) {
                maxEhp = entry;
            }
        }
        result.add(maxDps);
        result.add(maxEhp);
        boolean[] used = new boolean[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            used[i] = pool.get(i) == maxDps || pool.get(i) == maxEhp;
        }
        while (result.size() < k) {
            int bestIdx = -1;
            double bestMinDist = -1;
            for (int i = 0; i < pool.size(); i++) {
                if (used[i]) {
                    continue;
                }
                double minDist = Double.MAX_VALUE;
                for (BuildEntry entry : result) {
                    minDist = Math.min(minDist, portraitDist(pool.get(i).stats(), entry.stats()));
                }
                if (minDist > bestMinDist) {
                    bestMinDist = minDist;
                    bestIdx = i;
                }
            }
            if (bestIdx < 0) {
                break;
            }
            used[bestIdx] = true;
            result.add(pool.get(bestIdx));
        }
        return result;
    }

    /** 构筑画像距离:归一化的 DPS / eHP / 施法占比三维欧氏距离。 */
    private static double portraitDist(BuildStats a, BuildStats b) {
        double total = a.dps() + b.dps() + 1;
        double dpsDim = (a.dps() - b.dps()) / total;
        double totalEhp = a.ehp() + b.ehp() + 1;
        double ehpDim = (a.ehp() - b.ehp()) / totalEhp;
        double aSpellRatio = a.dps() > 0 ? a.spellDps() / a.dps() : 0;
        double bSpellRatio = b.dps() > 0 ? b.spellDps() / b.dps() : 0;
        double ratioDim = aSpellRatio - bSpellRatio;
        return Math.sqrt(dpsDim * dpsDim + ehpDim * ehpDim + ratioDim * ratioDim);
    }

    /** 一条构筑的芯片总成本(每件模板 chipCost 之和;0 成本模板也允许,但数量受件数上限约束)。 */
    private static double chipCost(List<ModificationTemplate> build) {
        double total = 0.0;
        for (ModificationTemplate template : build) {
            total += template.getChipCost();
        }
        return total;
    }

    /** 中位数(决斗地板过滤用)。 */
    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compareTo);
        int n = sorted.size();
        if (n == 0) {
            return 0;
        }
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    /** 两条构筑对战:--duel "构筑A ;; 构筑B"(用 ;; 分隔避免 shell 管道符冲突)。 */
    private static void duel(List<ModificationTemplate> templates, String spec) {
        String[] parts = spec.split(";;");
        if (parts.length != 2) {
            System.out.println("usage: --duel \"buildA ;; buildB\"");
            return;
        }
        BuildStats a = parseBuild(templates, parts[0].trim());
        BuildStats b = parseBuild(templates, parts[1].trim());
        if (a == null || b == null) {
            return;
        }
        System.out.println("=== DUEL ===");
        System.out.printf("  A: %s  DPS=%.1f eHP=%.1f armor=%.1f heal=%.1f shield=%.1f flows=%.1f%n",
                parts[0].trim(), a.dps(), a.ehp(), a.armor(), a.healHps(), a.shieldHps(), a.flows());
        System.out.printf("  B: %s  DPS=%.1f eHP=%.1f armor=%.1f heal=%.1f shield=%.1f flows=%.1f%n",
                parts[1].trim(), b.dps(), b.ehp(), b.armor(), b.healHps(), b.shieldHps(), b.flows());
        double pA = DuelSimulator.winProbability(a, b);
        System.out.printf("  A 对 B 胜率: %.0f%% | A 击杀 B 需 %.0f tick | B 击杀 A 需 %.0f tick%n",
                pA * 100, DuelSimulator.timeToKill(a, b), DuelSimulator.timeToKill(b, a));
    }

    private static BuildStats parseBuild(List<ModificationTemplate> templates, String spec) {
        Map<String, ModificationTemplate> byId = new HashMap<>();
        for (ModificationTemplate template : templates) {
            byId.put(template.getId().getPath(), template);
        }
        List<ModificationTemplate> build = new ArrayList<>();
        for (String id : spec.split(",")) {
            ModificationTemplate template = byId.get(id.trim());
            if (template == null) {
                System.out.println("unknown template: " + id.trim());
                return null;
            }
            build.add(template);
        }
        return BuildDpsModel.evaluate(build);
    }

    /** 评估一条指定构筑(逗号分隔的模板 id),打印打桩 stats。 */
    private static void evaluate(List<ModificationTemplate> templates, String spec) {
        Map<String, ModificationTemplate> byId = new HashMap<>();
        for (ModificationTemplate template : templates) {
            byId.put(template.getId().getPath(), template);
        }
        List<ModificationTemplate> build = new ArrayList<>();
        for (String id : spec.split(",")) {
            ModificationTemplate template = byId.get(id.trim());
            if (template == null) {
                System.out.println("unknown template: " + id.trim());
                return;
            }
            build.add(template);
        }
        BuildStats stats = BuildDpsModel.evaluate(build);
        System.out.println("build: " + spec);
        String legality = legalityReport(build);
        System.out.println("  " + legality);
        // 协同激活清单:装的标签满足哪些协同规则(玩家视角的"这构筑为什么强")
        java.util.Set<String> tags = new java.util.HashSet<>();
        for (ModificationTemplate template : build) {
            tags.addAll(template.getTags());
        }
        java.util.List<String> activeSynergies = new java.util.ArrayList<>();
        for (com.arsenalgraft.synergy.SynergyRule rule : SimDataLoader.synergies()) {
            if (tags.containsAll(rule.requires())) {
                activeSynergies.add(rule.id().getPath());
            }
        }
        if (!activeSynergies.isEmpty()) {
            System.out.println("  协同激活: " + String.join(", ", activeSynergies));
        }
        // 规则乘区明细(模板自带的条件放大器;共享规则 amplifier_pass 已并入 solverBusMult)
        StringBuilder ruleMults = new StringBuilder();
        appendRuleMult(ruleMults, "attack", BuildDpsModel.ruleMultiplier(build, "attack", "mechanical"));
        appendRuleMult(ruleMults, "cast", BuildDpsModel.ruleMultiplier(build, "cast", "magic"));
        appendRuleMult(ruleMults, "defend", BuildDpsModel.ruleMultiplier(build, "defend", "general"));
        appendRuleMult(ruleMults, "move", BuildDpsModel.ruleMultiplier(build, "move", "mechanical"));
        if (ruleMults.length() > 0) {
            System.out.println("  规则乘区: " + ruleMults);
        }
        System.out.printf("  melee=%.1f spell=%.1f burst=%.1f | total DPS=%.1f AoE=%.1f(%d targets) | eHP=%.1f armor=%.1f heal=%.1f shield=%.1f flows=%.1f%n",
                stats.meleeDps(), stats.spellDps(), stats.burstDps(),
                stats.dps(), stats.aoeDps(), (int) stats.targets(), stats.ehp(),
                stats.armor(), stats.healHps(), stats.shieldHps(), stats.flows());
        System.out.printf("  amplifier: attack x%.2f cast x%.2f entries=%d cycle=%s%n",
                stats.amplifier().attackMult(), stats.amplifier().castMult(),
                stats.amplifier().entryCount(), stats.amplifier().cycle() ? "yes" : "no");
        System.out.println("  signature: " + stats.signature());
    }

    private static void appendRuleMult(StringBuilder sb, String bus, double mult) {
        if (mult > 1.001) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(bus).append(" ×").append(String.format("%.2f", mult));
        }
    }

    /**
     * 构筑合法性报告:芯片预算/槽位容量/数量上限/单模板上限。
     * 玩家工具必须诚实——评估一个玩家装不出来的构筑还要给它看数值,是误导。
     */
    private static String legalityReport(List<ModificationTemplate> build) {
        int spent = 0;
        java.util.EnumMap<SlotType, Integer> used = new java.util.EnumMap<>(SlotType.class);
        java.util.List<String> violations = new java.util.ArrayList<>();
        for (ModificationTemplate template : build) {
            spent += template.getChipCost();
            SlotType slot = template.getSlotType();
            used.merge(slot, 1, Integer::sum);
            long same = build.stream().filter(t -> t.getId().equals(template.getId())).count();
            if (same > template.getMaxInstallCount()) {
                violations.add(template.getId().getPath() + " 超 maxInstallCount("
                        + template.getMaxInstallCount() + ")");
            }
        }
        if (build.size() > SimConstants.MAX_INSTALLS) {
            violations.add("件数 " + build.size() + " > 上限 " + SimConstants.MAX_INSTALLS);
        }
        if (spent > SimConstants.CHIP_BUDGET) {
            violations.add("芯片 " + spent + " > 预算 " + (int) SimConstants.CHIP_BUDGET);
        }
        for (Map.Entry<SlotType, Integer> entry : used.entrySet()) {
            int cap = SlotCapacity.effectiveCapacity(entry.getKey(), build);
            if (entry.getValue() > cap) {
                violations.add(entry.getKey() + " " + entry.getValue() + "/" + cap);
            }
        }
        String slots = used.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue() + "/"
                        + SlotCapacity.effectiveCapacity(e.getKey(), build))
                .sorted().collect(java.util.stream.Collectors.joining(" "));
        if (violations.isEmpty()) {
            return "合法: 芯片 " + spent + "/" + (int) SimConstants.CHIP_BUDGET
                    + ", 槽位 " + slots;
        }
        return "⚠ 非法(玩家装不出来): " + String.join("; ", violations)
                + " | 芯片 " + spent + "/" + (int) SimConstants.CHIP_BUDGET + ", 槽位 " + slots;
    }

    /** 控制台 ASCII 摘要(避免 Windows 控制台 GBK 中文乱码;完整中文报告看文件)。 */
    private static String renderAsciiSummary(Report r, List<BuildEntry> duelBuilds) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== COMBAT SIM SUMMARY ===\n");
        sb.append("sampled builds      : ").append(r.totalBuilds()).append("\n");
        sb.append("top builds analyzed : ").append(r.topCount()).append("\n");
        sb.append("distinct prototypes : ").append(r.distinctTopSignatures())
          .append(" (healthy if >=4)\n");
        sb.append("dominant build      : ").append(r.hasDominantBuild() ? "YES (risk)" : "no").append("\n");
        sb.append("top dps gini        : ").append(String.format("%.3f", r.topGini()))
          .append(" (healthy if <0.35)\n");
        sb.append("all dps gini        : ").append(String.format("%.3f", r.allGini())).append("\n");
        sb.append("mean/max/min dps    : ")
          .append(String.format("%.1f / %.1f / %.1f", r.meanDps(), r.maxDps(), r.minDps())).append("\n");
        sb.append("synergy reachable   : ").append(r.synergyReachable()).append("/")
          .append(r.synergyTotal()).append("\n");
        sb.append("dead templates      : ").append(r.deadTemplates().size()).append(" -> ")
          .append(String.join(",", r.deadTemplates())).append("\n");
        sb.append("amplifier builds    : ").append(r.amplifiers().amplifierBuilds()).append("/")
          .append(r.amplifiers().sampledBuilds())
          .append(String.format(" (%.1f%%)", r.amplifiers().amplifierBuildRatio() * 100))
          .append(", entries=").append(r.amplifiers().amplifierEntries())
          .append(String.format(", totalMult mean=%.2f max=%.2f", r.amplifiers().totalMultMean(),
                  r.amplifiers().totalMultMax()))
          .append(", cycle builds=").append(r.amplifiers().cycleBuilds()).append("\n");
        sb.append("duel sample size    : ").append(duelBuilds.size()).append("\n");
        return sb.toString();
    }

    /** 一个决斗代表对全体的平均胜率。 */
    private static double averageWin(double[][] winMatrix, int a) {
        double sum = 0;
        for (int b = 0; b < winMatrix.length; b++) {
            if (a != b) {
                sum += winMatrix[a][b];
            }
        }
        return winMatrix.length > 1 ? sum / (winMatrix.length - 1) : 0.5;
    }

    /** 一个构筑的模板 id 清单(逗号连接),让报告能看到"最强到底装了什么"。 */
    private static String templateIds(BuildEntry entry) {
        StringBuilder sb = new StringBuilder();
        for (ModificationTemplate template : entry.build()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(template.getId().getPath());
        }
        return sb.toString();
    }

    private static String renderMarkdown(Report r, List<BuildEntry> duelBuilds, double[][] winMatrix) {
        // 决斗主宰检测:某构筑对全体代表平均胜率 >65% = 对战主宰
        double[] duelAvgWin = new double[duelBuilds.size()];
        for (int a = 0; a < duelBuilds.size(); a++) {
            duelAvgWin[a] = averageWin(winMatrix, a);
        }
        int best = 0, worst = 0, second = -1;
        for (int a = 0; a < duelBuilds.size(); a++) {
            if (duelAvgWin[a] > duelAvgWin[best]) {
                second = best;
                best = a;
            } else if (second < 0 || (a != best && duelAvgWin[a] > duelAvgWin[second])) {
                second = a;
            }
            if (duelAvgWin[a] < duelAvgWin[worst]) {
                worst = a;
            }
        }
        // 对顶层对决:最强构筑对平均胜率最高的前 8 个代表的胜率。
        // 对全体 91% 但只对顶层 64% = 压制中游、顶端有克制(健康);对顶层也 85%+ = 顶端无解。
        List<Integer> ranked = new java.util.ArrayList<>();
        for (int a = 0; a < duelBuilds.size(); a++) {
            ranked.add(a);
        }
        ranked.sort((x, y) -> Double.compare(duelAvgWin[y], duelAvgWin[x]));
        int topK = Math.min(8, ranked.size());
        double bestVsTop = 0;
        int topCount = 0;
        for (int k = 0; k < topK; k++) {
            int t = ranked.get(k);
            if (t != best) {
                bestVsTop += winMatrix[best][t];
                topCount++;
            }
        }
        bestVsTop = topCount > 0 ? bestVsTop / topCount : 0.5;
        // 主宰判定(2026-08-14 收紧):对全体平均 >65% **且** 对顶层8强 >65% 才算真主宰。
        // 打中游 91% 但打同行只有 64% = 顶端有克制,不是主宰;两个都 >65% 才是顶端无解。
        boolean hasDuelDominance = duelAvgWin[best] > 0.65 && bestVsTop > 0.65;

        StringBuilder sb = new StringBuilder();
        sb.append("# Arsenal Graft 战斗系统模拟报告\n\n");
        sb.append("> 自动生成（`./gradlew runCombatSimulator`）。数值是模型不是真值——")
          .append("武器伤害/施法 DPS/持续惩罚是假设（见 docs/combat-simulator.md），")
          .append("真实数字来自代码。用途：评估构筑多样性与平衡健康度，不是直接证明好玩。\n");
        sb.append(">\n> 模式：")
          .append(SimConstants.HEAT_ENABLED ? "HEAT 开（设计意图模型）" : "HEAT 关（当前真实）")
          .append(" × ")
          .append(Boolean.getBoolean("arsenalgraft.sim.levels")
                  ? "等级化预演（-PsimLeveled，构筑可含 lv2-5 放大器）"
                  : "当前真实（等级化关闭，upgradeModification 未落地）")
          .append("\n\n");

        sb.append("## 一、总览\n\n");
        sb.append("| 指标 | 值 | 解读 |\n|---|---|---|\n");
        sb.append("| 采样构筑数 | ").append(r.totalBuilds()).append(" | 100万随机采样(合法空间约10^20,全量跑不完);含槽位/预算/数量约束 |\n");
        sb.append("| 顶层构筑数(绝对 top-N) | ")
          .append(r.topCount()).append(" | 报告聚焦这群(≤500) |\n");
        sb.append("| 顶层不同原型签名 | ").append(r.distinctTopSignatures()).append(" | ")
          .append(r.distinctTopSignatures() >= 4 ? "多样,健康" : "偏少,警惕坍缩").append(" |\n");
        sb.append("| 单一主宰构筑 | ").append(r.hasDominantBuild() ? "是 ⚠️" : "否").append(" | ")
          .append(r.hasDominantBuild() ? "某原型占顶半以上,须平衡" : "无单原型霸榜").append(" |\n");
        sb.append("| 决斗主宰 | ").append(hasDuelDominance ? "是 ⚠️" : "否").append(" | ")
          .append(hasDuelDominance
                  ? String.format("最强 %.0f%% vs 第二 %.0f%%(差距 %.0f%%);对顶层8强 %.0f%%",
                          duelAvgWin[best] * 100, duelAvgWin[second] * 100,
                          (duelAvgWin[best] - duelAvgWin[second]) * 100, bestVsTop * 100)
                  : String.format("最强代表平均胜率 %.0f%%,对战多元", duelAvgWin[best] * 100))
          .append(" |\n");
        sb.append("| 顶层 DPS Gini | ").append(String.format("%.3f", r.topGini())).append(" | ")
          .append(r.topGini() < 0.35 ? "分布均匀" : "集中,警惕强主宰").append(" |\n");
        sb.append("| 全量 DPS Gini | ").append(String.format("%.3f", r.allGini())).append(" | ")
          .append(r.allGini() < 0.5 ? "整体均匀" : "严重不均").append(" |\n");
        sb.append("| 全量 DPS 均值/最大/最小 | ")
          .append(String.format("%.1f / %.1f / %.1f", r.meanDps(), r.maxDps(), r.minDps()))
          .append(" | 落差大=死区多 |\n");
        sb.append("| 协同种子可达 | ").append(r.synergyReachable()).append("/").append(r.synergyTotal())
          .append(" | ").append(r.synergyReachable() == r.synergyTotal() ? "全部可达" : "有不可达,排查").append(" |\n");
        sb.append("| 含放大器构筑(采样) | ")
          .append(String.format("%.1f%%", r.amplifiers().amplifierBuildRatio() * 100)).append(" (")
          .append(r.amplifiers().amplifierBuilds()).append("/").append(r.amplifiers().sampledBuilds())
          .append(") | 深度构筑渗透率 |\n");
        sb.append("| 放大器条目数(采样) | ").append(r.amplifiers().amplifierEntries())
          .append(" | 平均每构筑 ")
          .append(String.format("%.2f", r.amplifiers().sampledBuilds() > 0
                  ? (double) r.amplifiers().amplifierEntries() / r.amplifiers().sampledBuilds() : 0))
          .append(" 条 |\n");
        sb.append("| 总乘区分布(采样) | 均值 ")
          .append(String.format("%.2f", r.amplifiers().totalMultMean())).append(" / 最大 ")
          .append(String.format("%.2f", r.amplifiers().totalMultMax()))
          .append(" | 放大器叠乘强度(attack×cast;无放大器=1.0) |\n");
        sb.append("| 强化环检出(采样) | ").append(r.amplifiers().cycleBuilds()).append(" 个构筑")
          .append(" | 跨类强化回边(自环计入),solve 内 δ 衰减收敛 |\n");
        sb.append("| 顶层放大器依赖度 | ")
          .append(String.format("%.0f%%", r.topAmplifierDependence() * 100))
          .append(" | 顶层中攻击/施法乘区≥2 的构筑占比;越高越依赖放大器堆 |\n");
        sb.append("| 非放大器构筑强度比 | ")
          .append(String.format("%.0f%%", r.nonAmplifierDpsRatio() * 100))
          .append(" | 顶层最强的非放大器构筑 ÷ 顶层最强 DPS;越低=垄断越狠 |\n");
        sb.append("\n");

        sb.append("## 二、协同种子\n\n").append(r.synergyDetail()).append("\n\n");

        sb.append("## 三、顶层构筑\n\n").append(r.topDpsNames()).append("\n\n");

        sb.append("## 四、死模板(Top 内零出现)\n\n");
        if (r.deadTemplates().isEmpty()) {
            sb.append("无——所有模板都进了顶层构筑。\n\n");
        } else {
            sb.append(String.join(", ", r.deadTemplates())).append("\n\n");
        }

        sb.append("## 五、决斗胜率矩阵(代表构筑)\n\n");
        sb.append("```\n");
        for (int a = 0; a < duelBuilds.size(); a++) {
            sb.append(String.format("%2d", a)).append(" ");
            for (int b = 0; b < duelBuilds.size(); b++) {
                sb.append(winMatrix[a][b] > 0.5 ? "W" : (winMatrix[a][b] < 0.5 ? "L" : "-"));
            }
            sb.append("\n");
        }
        sb.append("```\n");

        sb.append("\n**代表构筑清单**(索引 → 构筑 → 模板):\n\n");
        for (int a = 0; a < duelBuilds.size(); a++) {
            sb.append(String.format("`%2d` %s (平均胜率 %.0f%%)\n    `%s`\n\n",
                    a, duelBuilds.get(a).stats().signature(), duelAvgWin[a] * 100,
                    templateIds(duelBuilds.get(a))));
        }

        sb.append("\n**决斗主宰检测**: ");
        if (hasDuelDominance) {
            sb.append(String.format("⚠️ 有——`%d` %s 对全体代表平均胜率 %.0f%%(>65%%)%n",
                    best, duelBuilds.get(best).stats().signature(), duelAvgWin[best] * 100));
            sb.append(String.format("    模板: `%s`%n", templateIds(duelBuilds.get(best))));
        } else {
            sb.append(String.format("无——最强代表 `%d` %s 平均胜率 %.0f%%%n",
                    best, duelBuilds.get(best).stats().signature(), duelAvgWin[best] * 100));
        }
        sb.append(String.format("最弱代表 `%d` %s 平均胜率 %.0f%%%n%n",
                worst, duelBuilds.get(worst).stats().signature(), duelAvgWin[worst] * 100));
        return sb.toString();
    }
}
