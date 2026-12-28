package com.arsenalgraft.client.renderer;

/**
 * 动作节奏与缓动曲线工具：提供蓄力前摇、重力加速、弹性过冲、冲击顿挫与翼拍次级延迟数学解。
 *
 * <p>统一消除线性匀速插值带来的漂浮感，确保砸山、刀波、偏转盾、处决与光翼都具有清晰的重心与爆发节奏。</p>
 */
public final class VfxEasings {

    private VfxEasings() {}

    public static float clamp01(float t) {
        return t <= 0.0F ? 0.0F : (t >= 1.0F ? 1.0F : t);
    }

    /** 急爆发后优雅滑停：用于冲击波、刀波出鞘与护盾扩散。 */
    public static float easeOutQuart(float raw) {
        float t = clamp01(raw);
        float inv = 1.0F - t;
        return 1.0F - inv * inv * inv * inv;
    }

    /** 蓄力后猛然加速：用于天降砸山重力坠落与吸山空间坍缩。 */
    public static float easeInCubic(float raw) {
        float t = clamp01(raw);
        return t * t * t;
    }

    /** 极速末段突刺：用于断头台垂直劈落。 */
    public static float easeInQuart(float raw) {
        float t = clamp01(raw);
        return t * t * t * t;
    }

    /** 带可控过冲的弹性锁定：用于蜂窝偏转盾弹出、空间裂隙显山与翅膀展开。 */
    public static float easeOutBack(float raw, float overshoot) {
        float t = clamp01(raw);
        float c3 = overshoot + 1.0F;
        float x = t - 1.0F;
        return 1.0F + c3 * x * x * x + overshoot * x * x;
    }

    /** 平滑呼吸曲线（头尾速度为 0）。 */
    public static float smoothStep(float raw) {
        float t = clamp01(raw);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * 砸山触地瞬间弹性压扁系数：先在顿挫期猛压到 0.68，再短暂回弹到 0.90 随后稳定。
     * 赋予山体坠地时的千钧重量感。
     */
    public static float impactSquashY(float raw) {
        float t = clamp01(raw);
        if (t < 0.16F) {
            return 1.0F - 0.32F * easeOutQuart(t / 0.16F);
        }
        if (t < 0.42F) {
            float k = (t - 0.16F) / 0.26F;
            return 0.68F + 0.24F * easeOutBack(k, 1.1F);
        }
        return 0.92F;
    }

    /**
     * 带 Hitstop 顿挫的消散曲线：在 [0, holdEnd] 保持峰值 1.0 制造视觉停顿，之后按平方平滑收尾。
     */
    public static float holdThenFade(float raw, float holdEnd) {
        float t = clamp01(raw);
        if (t <= holdEnd) return 1.0F;
        float rest = clamp01((t - holdEnd) / Math.max(1e-4F, 1.0F - holdEnd));
        float inv = 1.0F - rest;
        return inv * inv;
    }

    /**
     * 翼拍主周期曲线：下拍更有力（稍快）、抬翼更舒缓，带 phaseDelay 实现外翼/副羽的真实鞭梢次级延迟。
     */
    public static float wingStroke(float phaseRadians, float phaseDelay) {
        float p = phaseRadians - phaseDelay;
        float primary = (float) Math.sin(p);
        float harmonic = 0.22F * (float) Math.sin(2.0F * p - 0.55F);
        return primary + harmonic;
    }
}
