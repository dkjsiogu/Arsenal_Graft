package com.arsenalgraft.client.hud;

import com.arsenalgraft.client.VanillaHealthCompression;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * 自绘生命/护甲/饥饿仪表。
 *
 * <p>原版是“左红心、右鸡腿”两套图标各占半边；高生命值时红心还要压缩成一行，玩家看到
 * 的数字与图标数量对不上。这里把同一行拆成两条同尺寸仪表：左半生命（含受伤残影与吸收盾），
 * 右半饥饿（含饱和度细线），护甲读数抬到生命条上方一行——正好是原版护甲层让出来的位置。
 * 两条仪表拼起来仍与快捷栏同宽，视觉上是一条完整的“生命体征带”。</p>
 *
 * <p>血条不改变任何生命/吸收/饥饿/闪烁数值，只改变显示。生命、护甲、食物三层是否被
 * 第三方模组接管由 {@link VanillaHealthCompression} 判断；被接管的那一段让位，不重复画。</p>
 */
public final class VitalsHud {

    private static final int HEALTH_COLOR = 0xFFA84444;
    private static final int GHOST_COLOR = 0xFFE8D6D0;
    private static final int HUNGER_COLOR = 0xFFB8894A;
    private static final int ARMOR_COLOR = 0xFF9FB6BE;
    private static final int BONE = 0xFFE6E1D8;

    private static float ghostHealth = -1.0F;
    private static float lastHealth = -1.0F;
    private static float flash = 0.0F;
    private static long lastFrameNanos = 0L;
    private static boolean healing = false;

    private VitalsHud() {
    }

    /** 由生命层事件调用；此时 leftHeight 已按 {@link HudLayout#VITALS_ROW_HEIGHT} 让出位置。 */
    public static void render(GuiGraphics g, Player player) {
        Minecraft mc = Minecraft.getInstance();
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        int screenW = g.guiWidth();
        int x = HudLayout.vitalsX(screenW);
        int y = HudLayout.vitalsY(g.guiHeight());
        float max = Math.max(1.0F, player.getMaxHealth());
        float health = Mth.clamp(player.getHealth(), 0.0F, max);
        update(health, max);

        HudSkin.panel(g, x, y, HudLayout.VITALS_W, HudLayout.VITALS_H);
        // 一条很轻的铜色顶线，给“器械”一点温度；不压过内容。
        g.fill(x + 6, y + 2, x + HudLayout.VITALS_W - 6, y + 3, 0x667A5232);

        drawHealth(g, mc.font, player, HudLayout.healthX(screenW), y + 5,
                HudLayout.HEALTH_W, 12, health, max);
        if (VanillaHealthCompression.showsHungerInVitals()) {
            drawHunger(g, mc.font, player, HudLayout.hungerX(screenW), y + 5,
                    HudLayout.HUNGER_W, 12);
        }
        if (VanillaHealthCompression.showsArmorInVitals()) {
            drawArmor(g, mc.font, player, HudLayout.armorX(screenW), y);
        }
    }

    private static void drawHealth(GuiGraphics g, Font font, Player player, int x, int y, int w, int h,
                                   float health, float max) {
        float ratio = health / max;
        float ghostRatio = Mth.clamp(ghostHealth / max, 0.0F, 1.0F);
        float absorbRatio = Math.min(1.0F, Math.max(0.0F, player.getAbsorptionAmount()) / max);
        g.fill(x, y, x + w, y + h, 0xFF070A0C);
        HudSkin.fill(g, x + 1, y + 1, w - 2, h - 2, ghostRatio, GHOST_COLOR, 0.30F);
        HudSkin.fill(g, x + 1, y + 1, w - 2, h - 2, ratio, HEALTH_COLOR, 1.0F);
        if (absorbRatio > 0.0F) {
            int shieldW = Math.round((w - 2) * absorbRatio);
            g.fill(x + 1, y + h - 2, x + 1 + shieldW, y + h - 1, 0xE0D8B45A);
        }
        // 低血量不整条闪烁，只让心形与数字变暖，避免战斗时抢视线。
        boolean low = ratio <= 0.25F;
        HudSkin.icon(g, HudSkin.ICON_HEART, x + 4, y + 2, 8, low ? 0.7F + 0.3F * lowPulse() : 1.0F);
        String value = Mth.ceil(health) + "/" + Mth.ceil(max);
        g.drawString(font, Component.literal(trim(font, value, w - 18)), x + 14, y + 2,
                low ? 0xFFFFC9C0 : BONE, false);
    }

    private static void drawHunger(GuiGraphics g, Font font, Player player, int x, int y, int w, int h) {
        int food = player.getFoodData().getFoodLevel();
        float saturation = Mth.clamp(player.getFoodData().getSaturationLevel(), 0.0F, 20.0F);
        float ratio = Mth.clamp(food / 20.0F, 0.0F, 1.0F);
        g.fill(x, y, x + w, y + h, 0xFF070A0C);
        HudSkin.fill(g, x + 1, y + 1, w - 2, h - 2, ratio,
                food <= 6 ? 0xFFC0503C : HUNGER_COLOR, 1.0F);
        int satW = Math.round((w - 2) * (saturation / 20.0F));
        if (satW > 0) {
            g.fill(x + 1, y + 1, x + 1 + satW, y + 2, 0xB0E6C88A);
        }
        HudSkin.icon(g, HudSkin.ICON_HUNGER, x + 4, y + 2, 8,
                food <= 6 ? 0.7F + 0.3F * lowPulse() : 1.0F);
        String value = food + "/20";
        g.drawString(font, Component.literal(trim(font, value, w - 18)), x + 14, y + 2,
                food <= 6 ? 0xFFFFC9C0 : 0xFFE6C88A, false);
    }

    /** 护甲段：一条 2px 竖向色条 + 右对齐数字；不再单独浮在血条上方。 */
    private static void drawArmor(GuiGraphics g, Font font, Player player, int x, int y) {
        int armor = player.getArmorValue();
        int color = armor > 0 ? ARMOR_COLOR : 0xFF3F4A4E;
        g.fill(x - 1, y + 5, x, y + 17, 0xFF2A363C);
        // 4x5 的小盾形，比一条色条更容易读成“护甲”。
        g.fill(x + 2, y + 7, x + 6, y + 8, color);
        g.fill(x + 1, y + 8, x + 7, y + 10, color);
        g.fill(x + 2, y + 10, x + 6, y + 12, color);
        g.fill(x + 3, y + 12, x + 5, y + 13, color);
        String text = Integer.toString(armor);
        int tx = x + HudLayout.ARMOR_W - 1 - font.width(text);
        g.drawString(font, Component.literal(text), tx, y + 7,
                armor > 0 ? BONE : 0xFF6B7478, false);
    }

    private static String trim(Font font, String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return com.arsenalgraft.client.gui.ClientTextUtil.trimToWidth(font, text, width);
    }

    /** 掉血闪白、回血淡绿、残影缓慢回落，帧率无关。 */
    private static void update(float health, float max) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.0F : Math.min(0.1F, (now - lastFrameNanos) / 1_000_000_000.0F);
        lastFrameNanos = now;
        if (ghostHealth < 0.0F || health > lastHealth) {
            ghostHealth = health;
        }
        if (lastHealth >= 0.0F && health < lastHealth - 0.01F) {
            flash = 1.0F;
        }
        healing = lastHealth >= 0.0F && health > lastHealth + 0.01F;
        lastHealth = health;
        // 残影每秒回落 18 点，高血量下也不会拖太久。
        ghostHealth = Math.max(health, ghostHealth - dt * 18.0F);
        flash = Math.max(0.0F, flash - dt * 2.6F);
    }

    private static float lowPulse() {
        double phase = (System.currentTimeMillis() % 900L) / 900.0;
        return (float) (0.5 + 0.5 * Math.sin(phase * Math.PI * 2.0));
    }

    private static int withAlpha(int argb, int alpha) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    /** 供布局验收/测试读取。 */
    public static boolean healingPulseActive() {
        return healing;
    }
}
