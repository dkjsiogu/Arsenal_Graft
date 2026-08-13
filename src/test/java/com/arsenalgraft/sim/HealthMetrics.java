package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;
import com.arsenalgraft.synergy.SynergyRule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 战斗数值生态健康度指标——把"构筑多样性/无主宰/无死模板"翻译成可读数字。
 * 参考平衡文献：单主宰策略=红旗；N 个可行原型=健康；全部坍缩到纯伤害=多样性假象。
 */
public final class HealthMetrics {

    private HealthMetrics() {
    }

    public record BuildEntry(List<ModificationTemplate> build, BuildStats stats) {
    }

    public record Report(
            long totalBuilds, int topCount,
            int distinctTopSignatures, String topSignatures,
            double topGini, boolean hasDominantBuild,
            List<String> deadTemplates, int synergyReachable,
            int synergyTotal, String synergyDetail,
            double allGini, double meanDps, double maxDps, double minDps,
            String topDpsNames,
            AmplifierAggregates amplifiers,
            double topAmplifierDependence,   // 顶层中攻击乘区 ≥2 的构筑占比(0..1)
            double nonAmplifierDpsRatio) {   // 顶层最强的非放大器构筑 ÷ 顶层最强 DPS(0..1)
    }

    /**
     * 放大器生态聚合(深度构筑框架 §4 报告项):采样构筑中的放大器渗透/乘区分布/环检出。
     * 全部来自枚举采样(BuildDpsModel.evaluate 的 AmplifierStats),不直接触模板数据。
     */
    public record AmplifierAggregates(
            long amplifierBuilds,   // 采样中含放大器的构筑数
            long sampledBuilds,     // 采样构筑总数
            long amplifierEntries,  // 采样中放大器条目总数
            double totalMultMean,   // 采样总乘区均值(attack×cast;无放大器 = 1.0)
            double totalMultMax,    // 采样总乘区最大
            long cycleBuilds) {     // 采样中含强化环的构筑数

        public boolean hasAmplifiers() {
            return amplifierBuilds > 0;
        }

        /** 含放大器构筑占比(0..1)。 */
        public double amplifierBuildRatio() {
            return sampledBuilds > 0 ? (double) amplifierBuilds / sampledBuilds : 0;
        }

        /** 环检出构筑占比(0..1)。 */
        public double cycleBuildRatio() {
            return sampledBuilds > 0 ? (double) cycleBuilds / sampledBuilds : 0;
        }

        public static final AmplifierAggregates NONE = new AmplifierAggregates(0, 0, 0, 1.0, 1.0, 0);
    }

    /**
     * 从全量枚举（流式、只留 top-K）汇总健康度报告。
     * 枚举交给 caller 的 forEachBuild,这里维护有界 top 堆。
     */
    public static Report compute(int totalBuilds,
                                 List<BuildEntry> aoeTopEntries,
                                 List<BuildEntry> singleTopEntries,
                                 List<ModificationTemplate> allTemplates,
                                 List<SynergyRule> synergies,
                                 List<Double> dpsSample,
                                 AmplifierAggregates amplifiers) {
        // 顶层用绝对 top-N(TOP_BUILDS,默认 500)——5% 会稀释成十万级,几乎必全覆盖死模板
        int topCount = (int) Math.min(aoeTopEntries.size(),
                Math.min(SimConstants.TOP_BUILDS, Math.max(1, Math.round(totalBuilds * SimConstants.TOP_PERCENT))));
        List<BuildEntry> top = aoeTopEntries.subList(0, topCount);

        // 顶层签名多样性
        Set<String> topSignatures = new TreeSet<>();
        for (BuildEntry entry : top) {
            topSignatures.add(entry.stats().signature());
        }

        // 主宰检测:顶层内是否被单一构筑占绝对多数
        Map<String, Integer> signatureCount = new HashMap<>();
        for (BuildEntry entry : top) {
            signatureCount.merge(entry.stats().signature(), 1, Integer::sum);
        }
        int maxSigCount = signatureCount.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        boolean hasDominantBuild = maxSigCount > topCount * 0.5;

        // 死模板:AoE top 与单体 top 的并集都没出现才算死(双维度判定,不偏废)
        Set<String> usedInTop = new HashSet<>();
        for (BuildEntry entry : top) {
            for (ModificationTemplate template : entry.build()) {
                usedInTop.add(template.getId().getPath());
            }
        }
        int singleTopCount = Math.min(singleTopEntries.size(), topCount);
        for (BuildEntry entry : singleTopEntries.subList(0, singleTopCount)) {
            for (ModificationTemplate template : entry.build()) {
                usedInTop.add(template.getId().getPath());
            }
        }
        List<String> deadTemplates = new ArrayList<>();
        for (ModificationTemplate template : allTemplates) {
            if (!usedInTop.contains(template.getId().getPath())) {
                deadTemplates.add(template.getId().getPath());
            }
        }

        // 协同种子可达：某顶层签名的 tag 集合 ⊇ 规则的 requires
        int synergyReachable = 0;
        StringBuilder synergyDetail = new StringBuilder();
        List<Set<String>> topTagSets = new ArrayList<>();
        for (String sig : topSignatures) {
            Set<String> tags = new TreeSet<>();
            for (String tag : sig.split("\\+")) {
                if (!tag.isBlank()) {
                    tags.add(tag);
                }
            }
            topTagSets.add(tags);
        }
        for (SynergyRule rule : synergies) {
            boolean reachable = topTagSets.stream().anyMatch(tags -> tags.containsAll(rule.requires()));
            if (reachable) {
                synergyReachable++;
            }
            synergyDetail.append(rule.id().getPath()).append("=").append(reachable ? "可达" : "不可达").append("; ");
        }

        // Top 构筑 DPS 分布 Gini
        double topGini = gini(top.stream().mapToDouble(e -> e.stats().dps()).toArray());

        // 全量 DPS 采样 Gini + 均值
        double allGini = gini(dpsSample.stream().mapToDouble(Double::doubleValue).toArray());
        double meanDps = dpsSample.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double maxDps = dpsSample.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        double minDps = dpsSample.stream().mapToDouble(Double::doubleValue).min().orElse(0);

        // 顶层构筑名称(前 10 个签名)
        StringBuilder names = new StringBuilder();
        int shown = 0;
        for (BuildEntry entry : top) {
            if (shown++ >= 10) {
                break;
            }
            names.append(signatureName(entry)).append("; ");
        }
        // 顶层签名多样性 + 主宰仍用 AoE top(与排序一致)

        // 放大器依赖度:顶层里攻击/施法乘区 ≥2(明显靠放大器堆)的构筑占比。
        // 100% = 顶层全是放大器堆,其余玩法在顶配 DPS 上无立足之地(垄断信号)。
        int amplifierDependent = 0;
        double bestDps = 0, bestNonAmplifierDps = 0;
        for (BuildEntry entry : top) {
            double dps = entry.stats().dps();
            bestDps = Math.max(bestDps, dps);
            if (entry.stats().amplifier().attackMult() >= 2.0
                    || entry.stats().amplifier().castMult() >= 2.0) {
                amplifierDependent++;
            } else {
                bestNonAmplifierDps = Math.max(bestNonAmplifierDps, dps);
            }
        }
        double topAmplifierDependence = topCount > 0 ? (double) amplifierDependent / topCount : 0;
        double nonAmplifierDpsRatio = bestDps > 0 ? bestNonAmplifierDps / bestDps : 1.0;

        return new Report(totalBuilds, topCount, topSignatures.size(), String.join(", ", topSignatures),
                topGini, hasDominantBuild, deadTemplates, synergyReachable, synergies.size(),
                synergyDetail.toString(), allGini, meanDps, maxDps, minDps, names.toString(),
                amplifiers, topAmplifierDependence, nonAmplifierDpsRatio);
    }

    /** 构筑可读名:签名 + 件数 + AoE DPS。 */
    static String signatureName(BuildEntry entry) {
        return "[" + entry.build().size() + "件 " + entry.stats().signature() + " AoE="
                + String.format("%.1f", entry.stats().aoeDps()) + "]";
    }

    /** Gini 系数(0 = 完全均等,1 = 极端集中)。 */
    static double gini(double[] values) {
        if (values.length == 0) {
            return 0;
        }
        double[] sorted = java.util.Arrays.copyOf(values, values.length);
        java.util.Arrays.sort(sorted);
        double n = sorted.length;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += (2 * (i + 1) - n - 1) * sorted[i];
        }
        double mean = java.util.Arrays.stream(sorted).average().orElse(0);
        if (mean <= 0) {
            return 0;
        }
        return Math.max(0, sum / (n * n * mean));
    }
}
