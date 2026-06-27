package com.arsenalgraft.client.renderer;

import net.minecraft.util.Mth;

/**
 * LerpedAngle — Create LerpedFloat 的简化版，专用于关节角平滑追逐。
 *
 * <p>用法：</p>
 * <ol>
 *   <li>每 tick 调 {@link #tick()} 推进</li>
 *   <li>调 {@link #setTarget(float)} 设目标角</li>
 *   <li>渲染帧调 {@link #getValue(float)} 取帧间插值</li>
 * </ol>
 *
 * <p>chaseRate 控制追逐速度：0.18 休闲，0.55 攻击。</p>
 */
public final class LerpedAngle {

    public static final float CHASE_RATE_ATTACK = 0.55f;

    private float current;
    private float target;
    private final float chaseRate;

    public LerpedAngle(float rate) {
        this.chaseRate = Mth.clamp(rate, 0.01f, 0.95f);
    }

    /** 重置当前值和目标值。 */
    public void reset(float value) {
        this.current = value;
        this.target = value;
    }

    /** 设目标角。 */
    public void setTarget(float v) {
        this.target = v;
    }

    /** 每 tick 推进一步。 */
    public void tick() {
        current += (target - current) * chaseRate;
        if (Math.abs(target - current) < 0.0005f) current = target;
    }

    /** 取帧间平滑值。partialTick: 0→1 帧内插值。 */
    public float getValue(float partialTick) {
        return Mth.lerp(partialTick, current, getNext());
    }

    /** 预测下一 tick 的值。 */
    private float getNext() {
        return current + (target - current) * chaseRate;
    }

}
