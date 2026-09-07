package com.arsenalgraft.chrono;

import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * 以太相引擎的时间缓滞场核心(纯数学,不依赖 Minecraft 运行时)。
 *
 * <p>场强 = 1 / (1 + k × 距离²)。中心 1.0(时间全速),无穷远趋近 0,但不为负;
 * 距离 0 处不会除零。这个公式是"越靠近玩家一切越慢"的连续实现:
 * 没有硬边界,没有突然的"进入领域"跳变,远处物体缓慢逼近,中心附近几乎凝滞。</p>
 *
 * <p>对 Minecraft 的换算:
 * <ul>
 *   <li>timeScale ∈ (0,1]:实体每 tick 实际推进多少 tick。timeScale=0.5 → 两天 tick
 *       合并成一天;timeScale=0.1 → 每 10 tick 才动一次。</li>
 *   <li>tickSuppressionChance = 1 - timeScale:当前 tick 被"跳过"的概率,用于实体 tick 减频。</li>
 * </ul>
 * </p>
 */
public final class AetherPhaseTimeField {

    /** 默认作用半径(方块)。 */
    public static final double DEFAULT_RADIUS = 8.0;

    /** 默认时间强度:中心最慢倍率(0.05 = 中心时间流速为正常 5%,几乎凝滞)。 */
    public static final double DEFAULT_STRENGTH = 0.05;

    /** 默认最大减速倍率上限(0.01 = 中心最多慢到 1%,用于极近身)。 */
    public static final double MAX_STRENGTH_CAP = 1.0;

    private final double radius;
    private final double strength;

    public AetherPhaseTimeField(double radius, double strength) {
        this.radius = Math.max(0.5, radius);
        this.strength = Math.max(0.01, Math.min(MAX_STRENGTH_CAP, strength));
    }

    public AetherPhaseTimeField() {
        this(DEFAULT_RADIUS, DEFAULT_STRENGTH);
    }

    public double radius() {
        return radius;
    }

    /** 中心时间流速倍率(越小越慢)。 */
    public double strength() {
        return strength;
    }

    /**
     * 计算某点的场强倍率。
     *
     * @param centerX 玩家/引擎中心 X
     * @param centerY 玩家/引擎中心 Y
     * @param centerZ 玩家/引擎中心 Z
     * @param x 目标点 X
     * @param y 目标点 Y
     * @param z 目标点 Z
     * @return 时间流速倍率 (0, 1]。
     */
    public double scaleAt(double centerX, double centerY, double centerZ,
                          double x, double y, double z) {
        double dx = x - centerX;
        double dy = y - centerY;
        double dz = z - centerZ;
        double distSq = dx * dx + dy * dy + dz * dz;
        double radiusSq = radius * radius;
        if (distSq >= radiusSq) {
            return 1.0;
        }
        // 中心最慢 = strength;边界平滑回到 1.0。
        // 用平滑步长插值:scale = strength + (1-strength) * smoothstep(normalized)。
        // normalized=0 → strength;normalized=1 → 1.0。中间无硬边界跳变。
        double normalized = distSq / radiusSq;
        double t = normalized * normalized * (3.0 - 2.0 * normalized);
        return strength + (1.0 - strength) * t;
    }

    /**
     * 判断一个点是否在时间场内(与 {@link #scaleAt} 的边界一致)。
     */
    public boolean contains(double centerX, double centerY, double centerZ,
                            double x, double y, double z) {
        double dx = x - centerX;
        double dy = y - centerY;
        double dz = z - centerZ;
        double distSq = dx * dx + dy * dy + dz * dz;
        return distSq < radius * radius;
    }

    /** 按低差异序列分散 tick，避免线性取模把数千次冻结聚成连续区间。 */
    public static boolean shouldSuppressTick(long identity, long gameTick, double scale) {
        if (scale >= 1.0) return false;
        long phase = Math.floorMod(identity, 10_000L);
        long tick = Math.floorMod(gameTick, 10_000L);
        double sample = Math.floorMod(phase + tick * 6181L, 10_000L) / 10_000.0;
        return sample >= scale;
    }

    /** 供测试/调试直接算跳过的确定性值(不依赖随机)。 */
    public double suppressionChance(double scale) {
        return 1.0 - Math.max(0.0, Math.min(1.0, scale));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AetherPhaseTimeField that)) return false;
        return Double.compare(radius, that.radius) == 0
                && Double.compare(strength, that.strength) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(radius, strength);
    }

    @Override
    public String toString() {
        return "AetherPhaseTimeField{radius=" + radius + ", strength=" + strength + "}";
    }
}
