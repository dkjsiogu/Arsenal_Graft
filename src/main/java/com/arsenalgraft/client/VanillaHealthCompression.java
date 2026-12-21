package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.hud.HudLayout;
import com.arsenalgraft.client.hud.VitalsHud;
import com.arsenalgraft.integration.spell.IronsManaBarCompat;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * 原版生命/护甲层的“接管判断”。
 *
 * <p>自绘生命条只在**原版层仍由 {@link GuiLayerManager} 直接持有**时启用：如果别的模组
 * 替换、包装或注入了生命渲染，这里一律让位，避免把第三方的血条/伤害数字盖掉。
 * 护甲层只有在生命层被我们接管且自身仍是原版层时才取消，护甲读数改画进生命条右端。</p>
 *
 * <p>事件顺序固定为 生命 → 护甲 → 饥饿，因此“本帧是否已接管”用一个整帧标记串起来，
 * 而不是每个 Post 都清零——后者会让护甲层永远看不到生命层的决定。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class VanillaHealthCompression {

    private static boolean healthLayerOwned;
    private static boolean armorVanilla = true;
    private static boolean foodVanilla = true;
    private static boolean customVitals;
    private static boolean armorCanceled;
    private static boolean foodCanceled;
    private static boolean foreignHealthRenderer;

    private VanillaHealthCompression() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void beforeLayer(RenderGuiLayerEvent.Pre event) {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.options.hideGui) {
            healthLayerOwned = false;
            customVitals = false;
            armorCanceled = false;
            foodCanceled = false;
            return;
        }
        if ("irons_spellbooks".equals(event.getName().getNamespace())
                && event.getName().getPath().contains("mana")) {
            IronsManaBarCompat.ensureRelocated();
            if (client == null || client.player == null || client.player.isDeadOrDying()
                    || client.player.tickCount < 5
                    || (customVitals && IronsManaBarCompat.overlapsVitals())) {
                event.setCanceled(true);
            }
            return;
        }
        boolean vanilla = event.getLayer().getClass().getNestHost() == GuiLayerManager.class;
        if (event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) {
            boolean owned = !event.isCanceled() && vanilla && !foreignHealthRenderer;
            healthLayerOwned = owned;
            customVitals = owned;
            if (owned && canHurtPlayer()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    // 直接接管整层：自绘血条后取消原层，连吸收心也不会再画一次。
                    mc.gui.leftHeight += HudLayout.VITALS_ROW_HEIGHT;
                    VitalsHud.render(event.getGuiGraphics(), mc.player);
                    event.setCanceled(true);
                }
            }
            return;
        }
        if (event.getName().equals(VanillaGuiLayers.ARMOR_LEVEL)) {
            armorVanilla = vanilla;
            if (customVitals && vanilla && !event.isCanceled() && canHurtPlayer()) {
                event.setCanceled(true);
                armorCanceled = true;
            }
            return;
        }
        if (event.getName().equals(VanillaGuiLayers.FOOD_LEVEL)) {
            foodVanilla = vanilla;
            if (customVitals && vanilla && !event.isCanceled() && canHurtPlayer()) {
                event.setCanceled(true);
                foodCanceled = true;
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    // 原版食物层会让 rightHeight +10；我们接管后手动让位，气泡/坐骑血条仍在饥饿行上方。
                    mc.gui.rightHeight += 10;
                }
            }
        }
    }

    @SubscribeEvent
    public static void afterLayer(RenderGuiLayerEvent.Post event) {
        if (event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) {
            healthLayerOwned = false;
        } else if (event.getName().equals(VanillaGuiLayers.ARMOR_LEVEL)) {
            armorCanceled = false;
        } else if (event.getName().equals(VanillaGuiLayers.FOOD_LEVEL)) {
            foodCanceled = false;
            customVitals = false;
        }
    }

    /** 生命层归我们绘制（原版红心不再出现）。 */
    public static boolean ownsLayer() {
        return healthLayerOwned;
    }

    /** 第三方血条 Mixin 存在时由兼容插件调用，整套自绘让位。 */
    public static void disableCustomVitals() {
        foreignHealthRenderer = true;
        customVitals = false;
        healthLayerOwned = false;
    }

    /** 兼容插件是否检测到第三方血条渲染。 */
    public static boolean hasForeignHealthRenderer() {
        return foreignHealthRenderer;
    }

    /** 单元测试之间重置单帧/兼容状态，避免静态标记串场。 */
    public static void resetForTest() {
        healthLayerOwned = false;
        armorVanilla = true;
        customVitals = false;
        armorCanceled = false;
        foodVanilla = true;
        foodCanceled = false;
        foreignHealthRenderer = false;
    }

    /** 护甲读数是否已经收进生命条；若第三方接管了护甲层则保持 false，避免重复显示。 */
    public static boolean showsArmorInVitals() {
        return armorVanilla;
    }

    /** 饥饿读数是否已经收进生命条；第三方接管食物层时保持 false。 */
    public static boolean showsHungerInVitals() {
        return foodVanilla;
    }

    /** 本帧护甲层是否真的被取消（验证/测试用）。 */
    public static boolean armorCanceledThisFrame() {
        return armorCanceled;
    }

    /** 本帧食物层是否真的被取消（验证/测试用）。 */
    public static boolean foodCanceledThisFrame() {
        return foodCanceled;
    }

    private static boolean canHurtPlayer() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.gameMode != null && mc.gameMode.canHurtPlayer();
    }
}
