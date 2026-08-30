package com.arsenalgraft.client.mixin;

import com.arsenalgraft.client.chrono.AetherPhaseRenderClock;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 以太相时间场的<b>真实</b>视觉效果:直接改实体的渲染时钟。
 *
 * <p>这里不画任何东西。时间膨胀不该靠"在地上画个法阵"来表示——那是在<b>宣告</b>
 * 有魔法发生;要的是东西<b>真的看起来变慢了</b>。</p>
 *
 * <h2>为什么改的是 partialTick</h2>
 * <p>实体渲染时的位置插值、{@code ageInTicks}(= tickCount + partialTick)驱动的待机动作、
 * 头部摆动,全都从这一个参数派生。把它按时间倍率缩放,实体的<b>整套动作</b>就一起变慢或
 * 变快,而不是只有位移变慢、动作照旧那种割裂感。</p>
 *
 * <p>服务端本来就在按倍率跳过实体 tick(见 {@code AetherPhaseTimeFieldRuntime}),
 * 所以实体的<b>离散位置</b>已经推进得慢了。但只有服务端减速的话,客户端会把两个相隔很远的
 * 位置在一 tick 内插完,看起来是<b>卡顿</b>而不是<b>慢放</b>。这个 mixin 补的正是这一半:
 * 让插值也跟着慢下来,离散的慢变成连续的慢。</p>
 *
 * <h2>两个参考系,一个乘数</h2>
 * <p>倍率由 {@link AetherPhaseRenderClock} 按<b>观察者</b>的参考系给出:</p>
 * <ul>
 *   <li>领域主人看场内实体:乘数 &lt; 1,它们变慢;</li>
 *   <li>被罩住的人看周围一切:乘数 &gt; 1,世界加速,且越靠近场心越快
 *       ——因为他自己的时间倍率越低,世界相对他就越快。</li>
 * </ul>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRenderTimeMixin {

    @ModifyVariable(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), argsOnly = true, index = 3)
    private float arsenalgraft$scaleRenderClock(float partialTick, LivingEntity entity) {
        return AetherPhaseRenderClock.scalePartialTick(entity, partialTick);
    }
}
