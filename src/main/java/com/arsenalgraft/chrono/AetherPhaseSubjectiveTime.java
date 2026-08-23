package com.arsenalgraft.chrono;

/**
 * 以太相时间场的「主观时间」换算(纯数学,不依赖 Minecraft 运行时)。
 *
 * <p>时间场只有一条物理事实:场内实体的时间以倍率 {@code s ∈ (0,1]} 推进。
 * 但这条事实在两个参考系里长得完全不一样,而这正是本效果的表现核心:</p>
 *
 * <ul>
 *   <li><b>领域主人(observer)</b>:自己 s=1,别人 s&lt;1。他看到的是<b>世界变慢</b>——
 *       实体拖在过去、动作被拉长。观感强度 = 1 - s。</li>
 *   <li><b>被减速者(subject)</b>:自己 s&lt;1,世界 s=1。在他自己的时间刻度里,
 *       世界每过一个"他的 tick"就推进了 1/s 个世界 tick——他看到的是<b>世界在加速</b>:
 *       实体超前、跳帧、追不上。表观速率 = 1/s。</li>
 * </ul>
 *
 * <p>两者是同一件事的两个参考系,所以渲染层可以共用一套残影代码、只把方向取反:
 * observer 的残影<b>滞后</b>在实体身后(它们卡在过去),subject 的残影<b>超前</b>在
 * 运动方向前方(世界跑在你前面)。</p>
 */
public final class AetherPhaseSubjectiveTime {

    /**
     * 表观世界速率的上限。
     *
     * <p>1/s 在 s→0 时发散(默认场心 s=0.05 就已经是 20 倍),直接拿去驱动 FOV/残影
     * 会瞬间拉爆。8 倍是"明显异常但还能看清世界"的经验上限,超过就只是糊成一片。</p>
     */
    public static final double MAX_APPARENT_SPEED = 8.0;

    private AetherPhaseSubjectiveTime() {}

    /**
     * 领域主人视角的观感强度:世界相对自己慢了多少。
     *
     * @param worldScale 被观察实体的时间倍率 (0,1]
     * @return 0(毫无变化)~1(完全凝滞)
     */
    public static double observerIntensity(double worldScale) {
        return clamp01(1.0 - clampScale(worldScale));
    }

    /**
     * 被减速者视角的观感强度:世界相对自己快了多少,归一化到 0..1。
     *
     * <p>用表观速率而不是直接用 1-s:1-s 在 s=0.5 时只有 0.5,但此时世界在你眼里
     * 已经是 2 倍速了,观感应该明显。以 {@link #MAX_APPARENT_SPEED} 为满格做归一化,
     * 强度随"倍速"而不是随"损失比例"增长,更贴合实际观感。</p>
     *
     * @param ownScale 自己的时间倍率 (0,1]
     * @return 0(正常)~1(世界快到极限)
     */
    public static double subjectIntensity(double ownScale) {
        double speed = apparentWorldSpeed(ownScale);
        return clamp01((speed - 1.0) / (MAX_APPARENT_SPEED - 1.0));
    }

    /**
     * 世界在被减速者眼里的表观速率倍率。
     *
     * <p>自己以 s 倍速推进,世界以 1 倍速推进,故世界相对自己是 1/s 倍。
     * 结果钳在 [1, {@link #MAX_APPARENT_SPEED}]。</p>
     *
     * @param ownScale 自己的时间倍率 (0,1]
     * @return 表观倍率 [1, MAX_APPARENT_SPEED]
     */
    public static double apparentWorldSpeed(double ownScale) {
        double s = clampScale(ownScale);
        return Math.min(MAX_APPARENT_SPEED, 1.0 / s);
    }

    /**
     * 平均多少个世界 tick 才轮到被减速者动一次——「跳帧」的周期。
     *
     * <p>视角抖动用这个周期来对齐:每隔这么多 tick 给一次镜头顿挫,
     * 观感上就是"自己的时间在一格一格地跳",而不是均匀慢放。</p>
     *
     * @param ownScale 自己的时间倍率 (0,1]
     * @return ≥1 的周期(世界 tick 数)
     */
    public static double stutterPeriodTicks(double ownScale) {
        return Math.max(1.0, 1.0 / clampScale(ownScale));
    }

    /** 把时间倍率钳到 (0,1],避免除零与负值。 */
    private static double clampScale(double scale) {
        if (Double.isNaN(scale)) {
            return 1.0;
        }
        return Math.max(1.0 / MAX_APPARENT_SPEED, Math.min(1.0, scale));
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, v));
    }
}
