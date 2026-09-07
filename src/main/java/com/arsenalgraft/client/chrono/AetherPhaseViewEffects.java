package com.arsenalgraft.client.chrono;

import com.arsenalgraft.chrono.AetherPhaseSubjectiveTime;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * 以太相时间缓滞领域——镜头层。
 *
 * <p>把"时间参考系"直接作用到玩家的视角上,这是两种参考系差异最直观的一层:</p>
 *
 * <ul>
 *   <li><b>被罩住的人(SUBJECT)</b>:世界在加速冲向自己 → FOV <b>推大</b>(视野被压迫、
 *       周边景物向外扯),镜头按"跳帧周期"顿挫(自己的时间一格一格地跳),雾距<b>收紧</b>
 *       (追不上的远景先糊掉)。</li>
 *   <li><b>领域主人(OBSERVER)</b>:世界凝滞 → FOV <b>收窄</b>(专注、隧道视觉),
 *       镜头极缓慢地漂移(自己的时间是唯一还在流动的东西),雾距<b>推远</b>(一切都清晰
 *       而静止)。</li>
 * </ul>
 *
 * <p>所有幅度都刻意压得比较小:视角是玩家操作的基准,过度改动会直接影响可玩性
 * (瞄不准、晕)。这里的目标是"能察觉到不对劲",不是"看不清"。</p>
 */
@EventBusSubscriber(modid = "arsenalgraft", value = Dist.CLIENT)
public final class AetherPhaseViewEffects {

    /** SUBJECT 的 FOV 最大放大比例(满强度时 +18%)。 */
    private static final float SUBJECT_FOV_GAIN = 0.18F;
    /** OBSERVER 的 FOV 最大收窄比例(满强度时 -8%,幅度小于 SUBJECT——主人应当是舒适的一方)。 */
    private static final float OBSERVER_FOV_PULL = 0.08F;
    /** 镜头顿挫的最大 roll 角度(度)。超过 1.5° 就开始晕,不要再加。 */
    private static final float MAX_STUTTER_ROLL = 1.2F;
    /**
     * 强度平滑的半衰期(游戏 tick)。进出领域时用它做指数逼近,避免突变。
     *
     * <p>按<b>真实 tick 增量</b>而不是按帧推进:按帧的话 30fps 与 120fps 的淡入淡出
     * 速度会差 4 倍,同一个效果在不同机器上观感完全不同。</p>
     */
    private static final float HALF_LIFE_TICKS = 2.5F;

    /** 平滑后的当前强度,带符号:正=SUBJECT,负=OBSERVER。 */
    private static float smoothed = 0.0F;

    private AetherPhaseViewEffects() {
    }

    /** 平滑后的带符号强度:正=SUBJECT,负=OBSERVER。 */
    public static float smoothedSigned() {
        return smoothed;
    }

    public static float subjectStrength() {
        return Math.max(0.0F, smoothed);
    }

    public static float observerStrength() {
        return Math.max(0.0F, -smoothed);
    }

    /**
     * 每帧把平滑值推向当前参考系的目标强度。
     *
     * <p>挂在 {@link net.neoforged.neoforge.client.event.RenderFrameEvent.Pre} 上,因为它
     * 每帧必发一次且带 {@link net.minecraft.client.DeltaTracker}——能拿到真实的 tick 增量,
     * 从而让淡入淡出速度与帧率无关。</p>
     */
    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            smoothed = 0.0F;
            return;
        }
        AetherPhaseClientField.LocalFrame local = AetherPhaseClientField.localFrame();
        float target = switch (local.frame()) {
            case SUBJECT -> (float) local.intensity();
            case OBSERVER -> -(float) local.intensity();
            case NONE -> 0.0F;
        };
        float dtTicks = event.getPartialTick().getGameTimeDeltaTicks();
        // 指数逼近:每 HALF_LIFE_TICKS 个 tick 走完剩余差值的一半,与帧率无关。
        float alpha = 1.0F - (float) Math.pow(0.5, dtTicks / HALF_LIFE_TICKS);
        smoothed += (target - smoothed) * alpha;
        if (Math.abs(smoothed) < 0.001F) {
            smoothed = 0.0F;
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ComputeFovModifierEvent event) {
        if (smoothed == 0.0F) {
            return;
        }
        float modifier = event.getNewFovModifier();
        if (smoothed > 0.0F) {
            // 世界在加速扑面而来:视野被推开。
            modifier *= 1.0F + SUBJECT_FOV_GAIN * smoothed;
        } else {
            // 世界凝滞:视野收拢成隧道。
            modifier *= 1.0F - OBSERVER_FOV_PULL * (-smoothed);
        }
        event.setNewFovModifier(modifier);
    }

    /**
     * 镜头顿挫。
     *
     * <p>SUBJECT 的核心观感不是"平滑慢放"而是<b>跳帧</b>:自己每隔
     * {@link AetherPhaseSubjectiveTime#stutterPeriodTicks} 个世界 tick 才推进一次。
     * 用这个周期驱动一个锯齿波去打 roll,观感上就是"世界每跳一步,你的头就被拽一下"。</p>
     *
     * <p>OBSERVER 则给一个极缓慢的正弦漂移——不是顿挫,而是"只有你还在动"的漂浮感。</p>
     */
    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (smoothed == 0.0F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        float time = mc.player.tickCount + (float) event.getPartialTick();
        if (smoothed > 0.0F) {
            AetherPhaseClientField.LocalFrame local = AetherPhaseClientField.localFrame();
            double period = AetherPhaseSubjectiveTime.stutterPeriodTicks(local.timeScale());
            // 锯齿波:在每个跳帧周期内从 1 衰减到 0,周期边界处突然回弹 —— 这就是"顿挫"。
            double phase = (time % period) / period;
            float saw = (float) (1.0 - phase);
            // 相邻周期左右交替,避免朝一个方向持续偏移。
            float sign = ((long) (time / period)) % 2 == 0 ? 1.0F : -1.0F;
            event.setRoll(event.getRoll() + saw * sign * MAX_STUTTER_ROLL * smoothed);
        } else {
            float drift = (float) Math.sin(time * 0.015F) * 0.6F;
            event.setRoll(event.getRoll() + drift * (-smoothed));
        }
    }

    /**
     * 雾:SUBJECT 收紧(远景先被甩掉),OBSERVER 推远(一切清晰而静止)。
     */
    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (smoothed == 0.0F) {
            return;
        }
        if (smoothed > 0.0F) {
            event.scaleFarPlaneDistance(1.0F - 0.35F * smoothed);
            event.setNearPlaneDistance(event.getNearPlaneDistance() * (1.0F - 0.2F * smoothed));
        } else {
            event.scaleFarPlaneDistance(1.0F + 0.25F * (-smoothed));
        }
        event.setCanceled(true);
    }

    /** 雾色:两个参考系都往以太相青色偏,强度不同。 */
    @SubscribeEvent
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (smoothed == 0.0F) {
            return;
        }
        float t = Math.abs(smoothed) * (smoothed > 0.0F ? 0.35F : 0.18F);
        event.setRed(lerp(event.getRed(), 0.20F, t));
        event.setGreen(lerp(event.getGreen(), 0.62F, t));
        event.setBlue(lerp(event.getBlue(), 0.75F, t));
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }
}
