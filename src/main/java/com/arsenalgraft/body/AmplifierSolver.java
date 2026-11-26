package com.arsenalgraft.body;

import com.arsenalgraft.combat.CombatTuning;

import javax.annotation.Nonnull;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 深度构筑的纯函数求解器(无 Minecraft 依赖,可单测):给定已装放大器的条目,
 * 迭代求解每个类目的乘区 M_K。
 *
 * <pre>
 *   r_eff⁰(i) = r(i) × growth^(L-1)                       # 等级缩放(当前恒 L=1)
 *   第 d 轮:  r_effᵈ(i) = r_eff⁰(i) × Π_{j 强化 i} (1 + r_effᵈ⁻¹(j) × δ)   # δ=0.6 深度衰减
 *   最终:     M_K = Π_{i 目标为 K} (1 + r_eff⁴(i)),clamp ≤ AMP_CLASS_CAP(20.0)
 * </pre>
 *
 * 强化关系(j 强化 i)⟺ i 的类目 ∈ {amplifier} ∪ {j 的 selfClass}:
 * <ul>
 *   <li>目标类目为 amplifier 的放大器被所有已装放大器强化(放大器的放大器,环的枢纽);</li>
 *   <li>j 声明 selfClass=K 时,目标类目为 K 的放大器被 j 强化(跨类强化环的入口)。</li>
 * </ul>
 *
 * 防失控:速率解析层 (0,1.0]、深度 δ·r&lt;1 收敛、类目乘区 ≤ 20.0、事件乘区 ≤ 256.0(在
 * {@link com.arsenalgraft.body.event.BodyEvent#multiply(double)} 处封顶)。
 */
public final class AmplifierSolver {

    private AmplifierSolver() {
    }

    /**
     * 求解:输入条目列表,输出 类目 → 乘区 M_K(所有值 clamp ≤ AMP_CLASS_CAP)。
     * 空输入/全无效输入返回空表(没有任何乘区命中事件)。
     */
    @Nonnull
    public static Map<String, Double> solve(@Nonnull List<AmplifierEntry> entries) {
        Map<String, Double> multipliers = new LinkedHashMap<>();
        if (entries.isEmpty()) {
            return multipliers;
        }
        int n = entries.size();

        // r_eff⁰(i) = r(i) × growth^(L-1)(等级化;L=1 时即 r)。所有轮次都在这个缩放后的
        // 基准上叠加强化乘积——等级缩放不被后续轮次稀释。
        double[] base = new double[n];
        for (int i = 0; i < n; i++) {
            AmplifierEntry entry = entries.get(i);
            base[i] = entry.rate() * Math.pow(CombatTuning.AMP_GROWTH, entry.level() - 1);
        }
        double[] effective = base.clone();

        // 第 d 轮:r_effᵈ(i) = r_eff⁰(i) × Π_{j 强化 i} (1 + r_effᵈ⁻¹(j) × δ)
        for (int d = 0; d < CombatTuning.AMP_MAX_DEPTH; d++) {
            double[] next = new double[n];
            for (int i = 0; i < n; i++) {
                double product = 1.0;
                for (int j = 0; j < n; j++) {
                    if (strengthens(entries.get(j), entries.get(i))) {
                        product *= 1.0 + effective[j] * CombatTuning.AMP_DEPTH_DECAY;
                    }
                }
                double value = base[i] * product;
                // 防御:退化池(如 8 条全目标 amplifier)在深度迭代里可能溢出;保持上一轮值继续收敛。
                next[i] = Double.isFinite(value) ? value : effective[i];
            }
            effective = next;
        }

        // 最终:M_K = Π_{i 目标为 K} (1 + r_eff⁴(i)),clamp ≤ AMP_CLASS_CAP
        for (int i = 0; i < n; i++) {
            String category = entries.get(i).category();
            double contribution = 1.0 + effective[i];
            multipliers.merge(category, contribution, (a, b) -> a * b);
        }
        double classCap = com.arsenalgraft.config.ArsenalConfig.amplifierClassCap();
        multipliers.replaceAll((category, value) -> Math.min(classCap, value));
        return multipliers;
    }

    /**
     * j 强化 i ⟺ i 的类目 ∈ {amplifier} ∪ {j 的 selfClass}。
     * 注意:关系只取决于被强化者 i 的目标类目与强化者 j 的 selfClass——强化者 j 自己强化什么
     * 不参与判定,这正是"任何放大器都参与强化 amplifier 池"的元规则来源。
     */
    private static boolean strengthens(@Nonnull AmplifierEntry j, @Nonnull AmplifierEntry i) {
        if (CombatTuning.AMP_CATEGORY.equals(i.category())) {
            return true;
        }
        String selfClass = j.selfClass();
        return !selfClass.isEmpty() && selfClass.equals(i.category());
    }
}
