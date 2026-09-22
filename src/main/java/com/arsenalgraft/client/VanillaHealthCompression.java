package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** 仅为尚未被其他模组接管的原版生命层提供显示压缩，以及心形上方那行真实数值的文本合成。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class VanillaHealthCompression {
    private static boolean vanillaHealthLayer;

    private VanillaHealthCompression() {}

    /** 尊重取消事件以及 replaceLayer / wrapLayer 的所有权，不替换或取消任何层。 */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void beforeLayer(RenderGuiLayerEvent.Pre event) {
        vanillaHealthLayer = !event.isCanceled() && event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)
                && event.getLayer().getClass().getNestHost() == GuiLayerManager.class;
    }

    @SubscribeEvent
    public static void afterLayer(RenderGuiLayerEvent.Post event) {
        vanillaHealthLayer = false;
    }

    public static boolean ownsLayer() {
        return vanillaHealthLayer;
    }

    /** 只折算绘制参数；不修改玩家属性、生命值、吸收量或原版受伤闪烁状态。 */
    public static Display display(float maximum, float health, int previous, int absorption) {
        float visibleMaximum = Math.min(20.0F, maximum);
        float ratio = visibleMaximum / maximum;
        int visibleAbsorption = Math.min(20, Mth.ceil(absorption * ratio));
        return new Display(visibleMaximum, scaledHealth(health, maximum), scaledHealth(previous, maximum),
                visibleAbsorption, maximum > 20.0F || absorption > 20);
    }

    /** 压缩后心形上方的真实数值文本（不带本地化标签，标签由客户端渲染层补）。 */
    public static String healthValue(float health, float maximum, int absorption) {
        return Mth.ceil(health) + "/" + Mth.ceil(maximum) + (absorption > 0 ? " +" + absorption : "");
    }

    private static int scaledHealth(float health, float maximum) {
        int visibleMaximum = Mth.ceil(Math.min(20.0F, maximum));
        if (health <= 0) return 0;
        if (health >= maximum) return visibleMaximum;
        // 高血量的少量失血也保留半心缺口，避免 139/140 被折算成满血。
        int upper = maximum > 20.0F ? visibleMaximum - 1 : visibleMaximum;
        return Mth.clamp(Mth.ceil(health * Math.min(1.0F, 20.0F / maximum)), 1, upper);
    }

    public record Display(float maximum, int health, int previous, int absorption, boolean compressed) {
        public int rows() {
            return Mth.ceil((Mth.ceil(maximum / 2.0F) + Mth.ceil(absorption / 2.0F)) / 10.0F);
        }

        /** 心形行加一行真实数值，为随后的护甲层预留正确高度。 */
        public int reservedHeight() {
            return (rows() + 1) * 10;
        }
    }
}
