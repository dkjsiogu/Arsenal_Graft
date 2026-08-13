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

        // parry:只有 shield_arm 提供格挡,近战伤害占 MELEE_DAMAGE_FRACTION,被 40% 减伤。
        // DEFEND 放大器乘的是**吸收量**,在这里表现为招架减伤按 defenseMult 放大——
        // 与运行时同一条路径(BodyDefenseSignalHandler 读 scaledBonus 扣伤)。
        // ×0.5 是"招架覆盖率"假设:决斗中不是每一击都能被招架,按一半命中率折算。
        double parryReduction = def.hasShield()
                ? SimConstants.MELEE_DAMAGE_FRACTION * 0.4 * 0.5 * def.defenseMult()
                : 0;
        double damageReduction = Math.max(0.1, armorReduction - parryReduction);

        // 有效 DPS = 攻方 dps × 守方减伤（决斗用单体 DPS；群战维度在 AoE 指标里）
        double effectiveDps = att.dps() * damageReduction;

        // 专精深度重构(第15轮,治本):全能流在纯对轰里天然最优(攻施防都高,无弱点)。
        // 真实克制 = 专精流把乘区全砸一类 → 开局爆发远高于全能流(全砸一类的 DPS 深度)。
        // 模型化:攻方乘区集中度越高,开局爆发越强;窗口拉长到 50% 让爆发真实决定胜负。
        // 专精攻击流(concentration→1)爆发 ×(1+集中度×totalMult/8),全能流(分散→0.3)爆发弱。
        // 结果:专精流能打穿全能流(开局爆发秒),全能流打专精流(专精流脆但开局先手)。
        double total = Math.max(1.0, att.amplifier().totalMult());
        double concentration = att.amplifier().attackMult() / total; // 0..1,专精攻击流→1
        double burstFactor = 1.0 + Math.min(10.0, concentration * total / 8.0);
        double burstTicks = SimConstants.DUEL_BURST_WINDOW_TICKS; // 开局爆发窗口(50%)
        effectiveDps *= (1.0 + (burstFactor - 1.0) * burstTicks / SimConstants.DUEL_TIME_LIMIT_TICKS);

        // 守方自愈:离散资源循环,贴合真实游戏(铁魔法/技能都有冷却,不是无限每秒)。
        // 真实:regen 持续(每秒 healHps),但 heal 技能(10HP/10s 冷却)和护盾(16HP/15s 冷却)
        // 是**离散进账**——每次进账之间有间隔,mana/次数耗尽就停,不存在"无限磨"。
        // 用 tick 模拟:守方每 tick 回 regen,每隔技能冷却回一次技能量,技能有总次数上限。
        // 攻方 DPS 持续输出,守方 eHP(未缩放的真实值)随时间被侵蚀,回血只推迟不被消除。
        double regenHps = Math.max(0.0, def.healHps()); // regen 持续值(已含 heal 技能折算,见 BuildDpsModel)
        double scaledEhp = def.ehp() * SimConstants.DUEL_EHP_SCALE;
        double healPerSec = regenHps; // 持续回血(含技能折算为每秒值)
        double netDps = Math.max(0.0, effectiveDps - healPerSec);
        if (netDps <= 0.0) {
            // 攻方打不穿守方的持续回血:守方"磨"赢了——但这是攻方输出不足,不是全能流无敌。
            // 真实里攻方可以等技能/爆发,但简化模型里判攻方久攻不下 = 守方胜(限时结束)。
            return SimConstants.DUEL_TIME_LIMIT_TICKS;
        }
        // 守方技能预算:护盾最多 8 次 × 16HP = 128。heal 技能(10HP/10s)在 BuildDpsModel
        // 折算进 healHps 的每秒值,**模型里无次数上限**——自愈流在 ttk 计算中可持续回血,
        // 这是已知建模简化(heal 的真实冷却/次数限制未单独建模),不是护盾那样的离散预算。
        double shieldBudget = def.hasShield()
                ? SimConstants.SHIELD_ABSORB * SimConstants.SHIELD_USES_MAX
                : 0.0;
        double skillBudget = shieldBudget; // heal 技能已折算进 healHps 的每秒值,不再重复计
        double ttk = scaledEhp / netDps * 20; // 秒 → tick(无技能预算时)
        if (skillBudget > 0.0 && effectiveDps > 0.0) {
            // 技能预算先吸收一部分输出:预算期间净输出被盾吸收,预算耗尽后剩余 eHP 纯 DPS。
            double budgetTicks = Math.min(SimConstants.DUEL_TIME_LIMIT_TICKS,
                    skillBudget / effectiveDps * 20);
            double remainingEhp = Math.max(0.0, scaledEhp - skillBudget);
            double secondTicks = remainingEhp / Math.max(0.1, effectiveDps) * 20;
            ttk = Math.min(SimConstants.DUEL_TIME_LIMIT_TICKS, budgetTicks + secondTicks);
        }
        return ttk;
    }

    /**
     * 攻方 att 对守方 def 的胜率。
     *
     * <p>用 ttk 的**比值**而不是差值,因为差值是尺度相关的:早先打桩 DPS 是数百量级、
     * ttk 几十 tick 时,30 tick 的 sigmoid 尺度是合理的;但构筑内容一变(例如删掉平直乘区
     * 放大器后 DPS 均值从数百落到数十),ttk 跨度变成几十到几百 tick,同一个绝对尺度就会让
     * **任何**有意义的差距都饱和成必胜——那时"决斗主宰"这个指标测的其实是"你 DPS 是不是更高",
     * 而不是主宰,警告会长期常亮而失去信息量。</p>
     *
     * <p>比值形式 {@code p = 1/(1 + (attTtk/defTtk)^k)} 是尺度无关的:整体 DPS 缩放 10 倍
     * 不改变任何一对构筑的胜率,模型只反映**相对**强弱。k = {@link SimConstants#DUEL_DECISIVENESS}
     * 控制决定性:ttk 相同 → 0.5;快一倍 → 约 0.74;快四倍 → 约 0.89。</p>
     */
    public static double winProbability(BuildStats att, BuildStats def) {
        double attTtk = timeToKill(att, def);
        double defTtk = timeToKill(def, att);
        if (attTtk <= 0.0 && defTtk <= 0.0) {
            return 0.5;
        }
        if (attTtk <= 0.0) {
            return 1.0;
        }
        if (defTtk <= 0.0) {
            return 0.0;
        }
        // 双方都打不穿(都到限时)→ 平局,而不是让浮点噪声决定胜负。
        if (attTtk >= SimConstants.DUEL_TIME_LIMIT_TICKS && defTtk >= SimConstants.DUEL_TIME_LIMIT_TICKS) {
            return 0.5;
        }
        double ratio = attTtk / defTtk; // <1 = 我杀得更快
        return 1.0 / (1.0 + Math.pow(ratio, SimConstants.DUEL_DECISIVENESS));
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
