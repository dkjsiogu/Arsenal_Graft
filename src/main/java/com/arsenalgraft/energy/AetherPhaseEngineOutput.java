package com.arsenalgraft.energy;

/**
 * 以太相引擎的输出功率曲线——「无限能量 ≠ 无限功率」。
 *
 * <p>以太相引擎是永动机:能量池无限,永不枯竭。但它的<b>瞬时输出功率</b>有限,
 * 而机械路线的成长轴就是不断把这个上限抬高({@link #outputFor})。</p>
 *
 * <p>本类只剩这条曲线:功率的<b>分配</b>由身体信号黑板承担——引擎每 tick 把输出写成
 * {@code aether_power}(STATE,不累积),转化器按规则优先级依次取用。曾经在这里的
 * 「申报-结算」账本已被黑板取代,删掉了,避免两套并行的功率系统。</p>
 *
 * <p>取用顺序由规则 {@code priority} 显式指定而非模板 id 的字母序:供电不足时
 * 谁先取、谁挨饿是设计决定,必须可解释。</p>
 */
public final class AetherPhaseEngineOutput {

    /**
     * Lv1 引擎的基础输出功率(单位/tick)。
     *
     * <p>刻意低于{@link #ALL_CONVERTERS_DEMAND}:Lv1 引擎带不动全部转化器,
     * 必须在"装哪几支"之间做取舍,或者去升级引擎。</p>
     */
    public static final double BASE_OUTPUT = 6.0;

    /** 每级输出功率的增长倍率。Lv1..Lv5 = 6.0 / 8.4 / 11.8 / 16.5 / 23.0。 */
    public static final double OUTPUT_GROWTH = 1.4;

    /**
     * 「三支转化器同时满载」的参考功率,用于标定成长曲线该在第几级打满。
     *
     * <p>三支转化器满载共需 4.0+5.0+3.0 = 12.0。Lv3(11.76)差一点点带不动全部三支,
     * Lv4(16.46)有 37% 余量。也就是说前期你必须<b>选</b>装哪几支转化器,
     * Lv4 之后才能全开——这就是"提高输出功率"这条成长轴的玩法内容。</p>
     */
    public static final double ALL_CONVERTERS_DEMAND = 12.0;

    private AetherPhaseEngineOutput() {}

    /**
     * 引擎在指定等级下的输出功率。
     *
     * @param engineLevel 已安装引擎的等级;0 或负数表示没装引擎,输出为 0
     */
    public static double outputFor(int engineLevel) {
        if (engineLevel <= 0) {
            return 0.0;
        }
        return BASE_OUTPUT * Math.pow(OUTPUT_GROWTH, engineLevel - 1);
    }
}
