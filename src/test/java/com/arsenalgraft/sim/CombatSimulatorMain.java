package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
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

    /** 全量 DPS 采样步长(Gini/均值用,不必全存)。 */
    private static final int SAMPLE_EVERY = 50;

    private CombatSimulatorMain() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Arsenal Graft 战斗模拟器 ===");
        McBootstrap.ensureBootstrap();

        List<ModificationTemplate> templates = SimDataLoader.loadTemplates();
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
        List<Double> dpsSample = new ArrayList<>();
        long[] count = {0};
        BuildEnumerator enumerator = new BuildEnumerator(templates);
        enumerator.forEachBuild(build -> {
            count[0]++;
            BuildStats stats = BuildDpsModel.evaluate(build);
            if (count[0] % SAMPLE_EVERY == 0) {
                dpsSample.add(stats.dps());
            }
            aoeTopHeap.add(new BuildEntry(build, stats));
            singleTopHeap.add(new BuildEntry(build, stats));
            if (aoeTopHeap.size() > TOP_K) {
                aoeTopHeap.poll();
            }
            if (singleTopHeap.size() > TOP_K) {
                singleTopHeap.poll();
            }
        });
        long totalBuilds = count[0];
        System.out.println("合法构筑总数: " + totalBuilds);

        List<BuildEntry> aoeTopEntries = new ArrayList<>(aoeTopHeap);
        aoeTopEntries.sort(Comparator.comparingDouble((BuildEntry e) -> -e.stats().aoeDps()));
        List<BuildEntry> singleTopEntries = new ArrayList<>(singleTopHeap);
        singleTopEntries.sort(Comparator.comparingDouble((BuildEntry e) -> -e.stats().dps()));

        // 2) 决斗胜率矩阵(代表构筑采样,按 AoE 价值)
        List<BuildStats> duelBuilds = sampleDuelBuilds(aoeTopEntries);
        System.out.println("决斗代表构筑: " + duelBuilds.size() + " 个");
        double[][] winMatrix = DuelSimulator.winMatrix(duelBuilds);

        // 3) 健康度报告(死模板用两 top 并集判定)
        Report report = HealthMetrics.compute(
                (int) totalBuilds, aoeTopEntries, singleTopEntries,
                templates, SimDataLoader.synergies(), dpsSample);

        // 4) 输出
        String md = renderMarkdown(report, duelBuilds, winMatrix);
        Path out = Path.of(System.getProperty("arsenalgraft.projectDir", ""),
                "build", "combat-sim-report.md");
        Files.writeString(out, md, StandardCharsets.UTF_8);
        System.out.println("report written: " + out.toAbsolutePath());
        System.out.println(renderAsciiSummary(report, duelBuilds));
    }

    /** 采样决斗代表构筑:优先不同签名,再按 DPS 分层补足到 K。 */
    private static List<BuildStats> sampleDuelBuilds(List<BuildEntry> topEntries) {
        int k = SimConstants.DUEL_SAMPLE_SIZE;
        List<BuildStats> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (BuildEntry entry : topEntries) {
            if (result.size() >= k) {
                break;
            }
            if (seen.add(entry.stats().signature())) {
                result.add(entry.stats());
            }
        }
        // 按 DPS 分层补足(低 DPS 端也有代表)
        for (int i = topEntries.size() - 1; i >= 0 && result.size() < k; i--) {
            BuildEntry entry = topEntries.get(i);
            if (seen.add(entry.stats().signature())) {
                result.add(entry.stats());
            }
        }
        return result;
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
        System.out.printf("  melee=%.1f spell=%.1f burst=%.1f | total DPS=%.1f AoE=%.1f(%d targets) | eHP=%.1f armor=%.1f heal=%.1f shield=%.1f flows=%.1f%n",
                stats.meleeDps(), stats.spellDps(), stats.burstDps(),
                stats.dps(), stats.aoeDps(), (int) stats.targets(), stats.ehp(),
                stats.armor(), stats.healHps(), stats.shieldHps(), stats.flows());
        System.out.println("  signature: " + stats.signature());
    }

    /** 控制台 ASCII 摘要(避免 Windows 控制台 GBK 中文乱码;完整中文报告看文件)。 */
    private static String renderAsciiSummary(Report r, List<BuildStats> duelBuilds) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== COMBAT SIM SUMMARY ===\n");
        sb.append("total builds        : ").append(r.totalBuilds()).append("\n");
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
        sb.append("duel sample size    : ").append(duelBuilds.size()).append("\n");
        return sb.toString();
    }

    private static String renderMarkdown(Report r, List<BuildStats> duelBuilds, double[][] winMatrix) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Arsenal Graft 战斗系统模拟报告\n\n");
        sb.append("> 自动生成（`./gradlew runCombatSimulator`）。数值是模型不是真值——")
          .append("武器伤害/施法 DPS/持续惩罚是假设（见 docs/combat-simulator.md），")
          .append("真实数字来自代码。用途：评估构筑多样性与平衡健康度，不是直接证明好玩。\n\n");

        sb.append("## 一、总览\n\n");
        sb.append("| 指标 | 值 | 解读 |\n|---|---|---|\n");
        sb.append("| 合法构筑总数 | ").append(r.totalBuilds()).append(" | 槽位容量+全局上限约束下的可装组合 |\n");
        sb.append("| 顶层构筑数(绝对 top-N) | ")
          .append(r.topCount()).append(" | 报告聚焦这群(≤500) |\n");
        sb.append("| 顶层不同原型签名 | ").append(r.distinctTopSignatures()).append(" | ")
          .append(r.distinctTopSignatures() >= 4 ? "多样,健康" : "偏少,警惕坍缩").append(" |\n");
        sb.append("| 单一主宰构筑 | ").append(r.hasDominantBuild() ? "是 ⚠️" : "否").append(" | ")
          .append(r.hasDominantBuild() ? "某原型占顶半以上,须平衡" : "无单原型霸榜").append(" |\n");
        sb.append("| 顶层 DPS Gini | ").append(String.format("%.3f", r.topGini())).append(" | ")
          .append(r.topGini() < 0.35 ? "分布均匀" : "集中,警惕强主宰").append(" |\n");
        sb.append("| 全量 DPS Gini | ").append(String.format("%.3f", r.allGini())).append(" | ")
          .append(r.allGini() < 0.5 ? "整体均匀" : "严重不均").append(" |\n");
        sb.append("| 全量 DPS 均值/最大/最小 | ")
          .append(String.format("%.1f / %.1f / %.1f", r.meanDps(), r.maxDps(), r.minDps()))
          .append(" | 落差大=死区多 |\n");
        sb.append("| 协同种子可达 | ").append(r.synergyReachable()).append("/").append(r.synergyTotal())
          .append(" | ").append(r.synergyReachable() == r.synergyTotal() ? "全部可达" : "有不可达,排查").append(" |\n");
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
        if (duelBuilds.size() <= 40) {
            sb.append("```\n");
            for (int a = 0; a < duelBuilds.size(); a++) {
                sb.append(String.format("%2d", a)).append(" ");
                for (int b = 0; b < duelBuilds.size(); b++) {
                    sb.append(winMatrix[a][b] > 0.5 ? "W" : (winMatrix[a][b] < 0.5 ? "L" : "-"));
                }
                sb.append("\n");
            }
            sb.append("```\n");
        } else {
            sb.append("(矩阵过大,只统计) ");
            double avgWinRate = 0;
            for (int a = 0; a < duelBuilds.size(); a++) {
                for (int b = 0; b < duelBuilds.size(); b++) {
                    avgWinRate += winMatrix[a][b];
                }
            }
            avgWinRate /= (duelBuilds.size() * duelBuilds.size());
            sb.append(String.format("平均胜率 %.1f%%", avgWinRate * 100)).append("\n\n");
        }
        return sb.toString();
    }
}
