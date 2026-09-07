package com.arsenalgraft.client.chrono;

import com.arsenalgraft.chrono.AetherPhaseSubjectiveTime;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 以太相时间场的动画时钟——按世界时间增量累积 ageInTicks，不改变位置插值。
 *
 * <p>这是整个效果的唯一出口。它<b>不画任何东西</b>:没有穹顶、没有钟盘、没有残影框、
 * 没有屏幕条纹。时间膨胀的表现方式就是<b>东西真的看起来变慢/变快了</b>,而不是在旁边
 * 挂一个宣告"这里有魔法"的图形。</p>
 *
 * <h2>参考系决定方向</h2>
 * <p>同一条物理事实(场内实体以 s 倍速推进)在两个参考系里给出相反的乘数:</p>
 * <ul>
 *   <li><b>领域主人</b>:自己 s=1,别人 s&lt;1 → 看别人的乘数就是别人的 s,小于 1,变慢。</li>
 *   <li><b>被罩住的人</b>:自己 s&lt;1,世界 s=1 → 在他的时间刻度里世界推进了 1/s 倍,
 *       乘数大于 1,变快;而且越靠近场心他自己的 s 越低,世界就越快。</li>
 * </ul>
 *
 * <p>换算见 {@link AetherPhaseSubjectiveTime}——这一层只负责把它接到渲染上。</p>
 */
public final class AetherPhaseRenderClock {

    /**
     * 渲染倍率的下限。
     *
     * <p>不取 0:完全静止会让实体在原地"冻住"到看不出还活着,读起来像卡死而不像慢放。
     * 留一点残余流动,观感上是"极慢"而不是"坏了"。</p>
     */
    private static final float MIN_SCALE = 0.06F;

    /** 渲染倍率的上限,与表观速率上限一致,避免加速侧糊成一片。 */
    private static final float MAX_SCALE = (float) AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED;
    private static final Map<Entity, AnimationClock> CLOCKS = new WeakHashMap<>();

    private AetherPhaseRenderClock() {
    }

    /** 累积动画时间；不缩放位置插值的 0..1 参数，避免每 tick 回跳或越界外推。 */
    public static float animationTime(Entity entity, float partialTick) {
        float scale = renderScaleFor(entity);
        if (scale == 1.0F && !CLOCKS.containsKey(entity)) return entity.tickCount + partialTick;
        double now = entity.level().getGameTime() + (double) partialTick;
        AnimationClock clock = CLOCKS.computeIfAbsent(entity,
                ignored -> new AnimationClock(entity.tickCount + partialTick, now));
        return clock.advance(now, scale);
    }

    public static void clear() {
        CLOCKS.clear();
    }

    /** 连续时间积分原语，与实体位置插值及实体 tickCount 独立。 */
    public static final class AnimationClock {
        private double time;
        private double lastWorldTime;

        public AnimationClock(double initialTime, double worldTime) {
            time = initialTime;
            lastWorldTime = worldTime;
        }

        public float advance(double worldTime, double scale) {
            double delta = Math.max(0, Math.min(5, worldTime - lastWorldTime));
            time += delta * scale;
            lastWorldTime = worldTime;
            return (float) time;
        }
    }

    /**
     * 某个实体在本地玩家眼中的渲染倍率。1.0 = 不改。
     *
     * <p>注意本地玩家自己永远返回 1.0:改自己的插值会让第一人称手臂与镜头一起抖,
     * 而"我的时间"在我自己的参考系里从定义上就是正常的。</p>
     */
    public static float renderScaleFor(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == null || mc.player == null || AetherPhaseClientField.isEmpty()) {
            return 1.0F;
        }
        if (entity == mc.player) {
            return 1.0F;
        }
        AetherPhaseClientField.LocalFrame local = AetherPhaseClientField.localFrame();
        return switch (local.frame()) {
            // 主人看别人:乘数就是那个实体自己的时间倍率。离场心越近越慢。
            case OBSERVER -> clamp((float) AetherPhaseClientField.renderScaleFor(entity));
            // 被罩住的人看一切:世界相对自己加速,倍数 = 1/自己的倍率。
            // 越靠近场心自己越慢,于是世界越快——正是"越靠近他速度越快"。
            case SUBJECT -> clamp((float) AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale()));
            case NONE -> 1.0F;
        };
    }

    private static float clamp(float v) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, v));
    }
}
