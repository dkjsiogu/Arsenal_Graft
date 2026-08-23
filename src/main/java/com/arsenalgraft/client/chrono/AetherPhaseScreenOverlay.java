package com.arsenalgraft.client.chrono;

import com.arsenalgraft.chrono.AetherPhaseSubjectiveTime;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 以太相时间缓滞领域——屏幕层。
 *
 * <ul>
 *   <li><b>SUBJECT</b>:从屏幕中心向外放射的<b>速度线</b>,长度与密度按表观世界速率增长。
 *       这是"世界正从你身边冲过去"最直接的画法——你没动,是一切在掠过你。
 *       外加一圈青色暗角,越强越向内收。</li>
 *   <li><b>OBSERVER</b>:四角的静止刻度框 + 极淡暗角。没有放射线——对主人而言什么都没在动,
 *       画面应当是"安静"的,这个留白本身就是与 SUBJECT 的对比。</li>
 * </ul>
 *
 * <p>强度取自 {@link AetherPhaseViewEffects#smoothedSigned()},与镜头效果共用同一份
 * 平滑值,保证进出领域时屏幕与视角同步淡入淡出。</p>
 */
@EventBusSubscriber(modid = "arsenalgraft", value = Dist.CLIENT)
public final class AetherPhaseScreenOverlay {

    private static final int GLOW_RGB = 0x7FE3FF;
    /** 满强度时的放射线条数。 */
    private static final int MAX_STREAKS = 30;
    /** 暗角层数,层数越多渐变越平滑,但每层都是一次 fill。 */
    private static final int VIGNETTE_BANDS = 10;

    private AetherPhaseScreenOverlay() {
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        float signed = AetherPhaseViewEffects.smoothedSigned();
        if (signed == 0.0F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (signed > 0.0F) {
            renderSpeedStreaks(g, w, h, signed, mc, event.getPartialTick());
            renderVignette(g, w, h, signed, 0.42F);
        } else {
            renderStillTicks(g, w, h, -signed);
            renderVignette(g, w, h, -signed, 0.16F);
        }
        RenderSystem.disableBlend();
    }

    /**
     * 径向速度线:每条线从中心某个半径处向外延伸,长度 ∝ 表观世界速率。
     *
     * <p>角度用固定的黄金角步进而不是随机——随机会让线条每帧乱跳成噪点,
     * 固定分布 + 整体缓慢旋转才读得出"向外冲"的方向感。</p>
     */
    private static void renderSpeedStreaks(GuiGraphics g, int w, int h, float strength, Minecraft mc,
                                           net.minecraft.client.DeltaTracker partialTick) {
        AetherPhaseClientField.LocalFrame local = AetherPhaseClientField.localFrame();
        double speed = AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale());
        float time = mc.player.tickCount + partialTick.getGameTimeDeltaPartialTick(false);

        int cx = w / 2;
        int cy = h / 2;
        int count = Math.max(4, (int) (MAX_STREAKS * strength));
        float diag = (float) Math.sqrt(w * w + h * h) * 0.5F;
        // 黄金角:让有限条线在圆周上尽可能均匀且不成明显的对称花纹。
        final double golden = Math.PI * (3.0 - Math.sqrt(5.0));

        for (int i = 0; i < count; i++) {
            double angle = i * golden + time * 0.004 * speed;
            // 每条线的起点半径错开,避免所有线在中心汇成一个亮点。
            float t = (i % 7) / 7.0F;
            float inner = diag * (0.22F + 0.30F * t);
            float len = diag * (0.10F + 0.26F * strength) * (0.6F + 0.4F * t);
            float alpha = strength * (0.30F + 0.16F * (1.0F - t));
            // 实机调参:1px 太细读成划痕,4px + 0.62 alpha 又糊住画面。
            // 收到满强度 2px 半宽、峰值 alpha 0.46——明确可读但不挡视线。
            int half = Math.max(1, Math.round(0.6F + strength * 1.6F));

            g.pose().pushPose();
            g.pose().translate(cx, cy, 0);
            g.pose().mulPose(Axis.ZP.rotation((float) angle));
            // 旋转后沿 +X 画一条横条,等价于从中心朝 angle 方向的放射线。
            // 外端再叠一小段更亮的头,给出明确的运动指向。
            g.fill((int) inner, -half, (int) (inner + len), half, withAlpha(alpha * 0.55F));
            g.fill((int) (inner + len * 0.62F), -half, (int) (inner + len), half, withAlpha(alpha));
            g.pose().popPose();
        }
    }

    /**
     * OBSERVER 的四角刻度:静止的直角框,强调"一切都停住了,只有你在动"。
     */
    private static void renderStillTicks(GuiGraphics g, int w, int h, float strength) {
        int color = withAlpha(strength * 0.5F);
        int m = 14;
        int len = 18;
        int t = 1;
        // 左上、右上、左下、右下四个直角。
        g.fill(m, m, m + len, m + t, color);
        g.fill(m, m, m + t, m + len, color);
        g.fill(w - m - len, m, w - m, m + t, color);
        g.fill(w - m - t, m, w - m, m + len, color);
        g.fill(m, h - m - t, m + len, h - m, color);
        g.fill(m, h - m - len, m + t, h - m, color);
        g.fill(w - m - len, h - m - t, w - m, h - m, color);
        g.fill(w - m - t, h - m - len, w - m, h - m, color);
    }

    /** 边缘暗角:嵌套矩形框逐层加深,越靠边越浓。 */
    private static void renderVignette(GuiGraphics g, int w, int h, float strength, float peak) {
        int band = Math.max(2, Math.min(w, h) / (VIGNETTE_BANDS * 4));
        for (int i = 0; i < VIGNETTE_BANDS; i++) {
            float t = 1.0F - (float) i / VIGNETTE_BANDS;
            int color = withAlpha(strength * peak * t * t * 0.35F);
            int o = i * band;
            g.fill(o, o, w - o, o + band, color);
            g.fill(o, h - o - band, w - o, h - o, color);
            g.fill(o, o + band, o + band, h - o - band, color);
            g.fill(w - o - band, o + band, w - o, h - o - band, color);
        }
    }

    private static int withAlpha(float alpha) {
        int a = (int) (Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return (a << 24) | GLOW_RGB;
    }
}
