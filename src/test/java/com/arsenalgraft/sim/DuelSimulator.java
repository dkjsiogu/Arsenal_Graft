package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;

import java.util.List;

/**
 * 简化决斗模拟：击杀时间 race。
 *
 * <p>把打桩 DPS、护甲减伤、防御循环（parry 减伤 + 技能盾 + heal + regen）折算成
 * "有效 DPS vs eHP"，双方同时互打，谁先清空对方 eHP 谁赢。输出 K×K 胜率矩阵。</p>
 */
public final class DuelSimulator {

    private DuelSimulator() {
    }

    /** 攻方 att 打守方 def 的击杀时间（tick），超限时返回 DUEL_TIME_LIMIT_TICKS。 */
    public static double timeToKill(BuildStats att, BuildStats def) {
        double armor = Math.min(0.8, def.armor() * SimConstants.ARMOR_DR_PER_POINT);
        double armorReduction = 1 - armor;

        // parry:只有 shield_arm 提供格挡,近战伤害占 MELEE_DAMAGE_FRACTION,被 40% 减伤
        double parryReduction = def.hasShield()
                ? SimConstants.MELEE_DAMAGE_FRACTION * 0.4 * 0.5
                : 0;
        double damageReduction = Math.max(0.1, armorReduction - parryReduction);

        // 有效 DPS = 攻方 dps × 守方减伤（决斗用单体 DPS；群战维度在 AoE 指标里）
        double effectiveDps = att.dps() * damageReduction;

        // 守方自愈吞吐 = regen + heal 技能 + 护盾技能(仅 shield_arm)
        double defHealHps = def.healHps() + def.shieldHps();

        double net = effectiveDps - defHealHps;
        if (net <= 0) {
            return SimConstants.DUEL_TIME_LIMIT_TICKS;
        }
        // eHP 缩放让 ttk 落到几十秒量级,防御件才看得出差别(否则一秒互秒)
        double scaledEhp = def.ehp() * SimConstants.DUEL_EHP_SCALE;
        double ttk = scaledEhp / net * 20; // 秒 → tick
        return Math.min(SimConstants.DUEL_TIME_LIMIT_TICKS, ttk);
    }

    /** 攻方 att 对守方 def 的胜率（sigmoid 平滑，避免"非 0 即 1"退化）。 */
    public static double winProbability(BuildStats att, BuildStats def) {
        double attTtk = timeToKill(att, def);
        double defTtk = timeToKill(def, att);
        double diff = defTtk - attTtk; // 正 = 我更快击杀对方
        return 1.0 / (1.0 + Math.exp(-diff / SimConstants.DUEL_SIGMOID_SCALE));
    }

    /** K×K 胜率矩阵：result[a][b] = a 对 b 的胜率(0..1)。 */
    public static double[][] winMatrix(List<BuildStats> builds) {
        int n = builds.size();
        double[][] matrix = new double[n][n];
        for (int a = 0; a < n; a++) {
            matrix[a][a] = 0.5;
            for (int b = a + 1; b < n; b++) {
                double p = winProbability(builds.get(a), builds.get(b));
                matrix[a][b] = p;
                matrix[b][a] = 1 - p;
            }
        }
        return matrix;
    }
}
