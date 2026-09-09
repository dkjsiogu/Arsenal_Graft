package com.arsenalgraft.sim;

import com.arsenalgraft.sim.BuildDpsModel.AmplifierStats;
import com.arsenalgraft.sim.BuildDpsModel.BuildStats;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 决斗胜率模型的**尺度无关性**。
 *
 * <p>这组测试针对一个已经发生过的问题:胜率原本用 ttk 的绝对差值配一个固定 sigmoid 尺度
 * (30 tick)。那个尺度隐含假设"ttk 在几十 tick 量级"。当构筑内容变化导致全局 DPS 缩放
 * (例如删掉平直乘区放大器后均值从数百落到数十),ttk 跨度变成几十到几百 tick,
 * 于是**任何**有意义的差距都饱和成必胜——"决斗主宰"警告常亮,却不再携带信息。</p>
 *
 * <p>比值模型修掉了它:整体缩放不改变任何一对构筑的胜率。这条性质必须被锁住,
 * 否则下次调数值时同样的问题会悄悄回来。</p>
 */
class DuelScaleInvarianceTest {

    @Test
    void equalBuildsAreAToss() {
        BuildStats a = build(100, 20);
        BuildStats b = build(100, 20);

        assertEquals(0.5D, DuelSimulator.winProbability(a, b), 1e-9);
    }

    @Test
    void winRateIsInvariantUnderGlobalDpsScaling() {
        // 同一对构筑,把双方 DPS 同时 ×10:相对强弱没变,胜率就不该变。
        double baseline = DuelSimulator.winProbability(build(120, 20), build(60, 20));
        double scaledUp = DuelSimulator.winProbability(build(1200, 20), build(600, 20));
        double scaledDown = DuelSimulator.winProbability(build(12, 20), build(6, 20));

        assertEquals(baseline, scaledUp, 1e-9,
                "整体 DPS ×10 不该改变胜率——这正是绝对差值模型做不到的");
        assertEquals(baseline, scaledDown, 1e-9,
                "整体 DPS ÷10 同样不该改变胜率");
    }

    @Test
    void twiceAsFastIsAdvantageNotCertainty() {
        // 快一倍应当是"明显优势"而不是"必胜"。旧模型在这里会给出接近 1.0,
        // 导致主宰判定失去分辨力。
        double p = DuelSimulator.winProbability(build(200, 20), build(100, 20));

        assertTrue(p > 0.65D && p < 0.85D,
                "快一倍应当落在明显优势区间(0.65~0.85),实际 " + p);
    }

    @Test
    void overwhelmingAdvantageStillApproachesCertainty() {
        // 但压倒性差距仍然要接近必胜,否则模型就分辨不出真正的主宰构筑了。
        double p = DuelSimulator.winProbability(build(2000, 20), build(25, 20));

        assertTrue(p > 0.95D, "80 倍 DPS 差距应当接近必胜,实际 " + p);
    }

    @Test
    void winProbabilityIsAntisymmetric() {
        BuildStats strong = build(300, 20);
        BuildStats weak = build(80, 24);

        double forward = DuelSimulator.winProbability(strong, weak);
        double backward = DuelSimulator.winProbability(weak, strong);

        assertEquals(1.0D, forward + backward, 1e-9, "a 胜 b 与 b 胜 a 的概率必须互补");
    }

    @Test
    void mutualStalemateIsADrawNotACoinFlipOnNoise() {
        // 双方都打不穿对方的自愈 → 都到限时 → 平局,而不是让浮点噪声决定。
        BuildStats tankA = new BuildStats(1, 0, 0, 1, 1, 1,
                20, 0, 500, false, 1, Set.of(), "tank", AmplifierStats.NONE, 1.0, 1.0);
        BuildStats tankB = new BuildStats(1, 0, 0, 1, 1, 1,
                20, 0, 500, false, 1, Set.of(), "tank", AmplifierStats.NONE, 1.0, 1.0);

        assertEquals(0.5D, DuelSimulator.winProbability(tankA, tankB), 1e-9);
    }

    @Test
    void passiveRegenerationStillDelaysDeathForParryingBuilds() {
        BuildStats attacker = build(100, 20);
        BuildStats shield = new BuildStats(1, 0, 0, 1, 1, 1,
                20, 4, 0, true, 1, Set.of(), "shield", AmplifierStats.NONE, 1.0, 1.0);
        BuildStats regeneratingShield = new BuildStats(1, 0, 0, 1, 1, 1,
                20, 4, 5, true, 1, Set.of(), "shield", AmplifierStats.NONE, 1.0, 1.0);

        assertTrue(DuelSimulator.timeToKill(attacker, regeneratingShield)
                > DuelSimulator.timeToKill(attacker, shield),
                "招架构筑也应受益于被动再生，不能走旧主动护盾预算分支忽略回血");
    }

    /** 只填决斗模型真正读的字段:近战 DPS 与 eHP,其余取中性值。 */
    private static BuildStats build(double dps, double ehp) {
        return new BuildStats(dps, 0, 0, dps, dps, 1,
                ehp, 0, 0, false, 1, Set.of(), "sig", AmplifierStats.NONE, 1.0, 1.0);
    }
}
