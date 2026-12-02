package com.arsenalgraft.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

/**
 * HUD 与终端共享的像素皮肤。
 *
 * <p>贴图全部由 {@code tools/generate-hud-art.py} 生成，16px 网格：面板是 4px 角的
 * 九宫格，仪表框是 2px 角的九宫格，填充是一张可着色的灰度渐变。九宫格只拉伸边和心，
 * 角保持 4px 原样，因此面板在任意尺寸下都不会把像素画拉糊。</p>
 *
 * <p>所有绘制都允许传入 alpha：HUD 闲置时会整体降到 62%，但不消失——玩家不需要为了
 * 看清世界去记一个开关。</p>
 */
public final class HudSkin {

    private static final String ROOT = "textures/gui/hud/";

    public static final ResourceLocation FRAME = id("frame");
    public static final ResourceLocation FRAME_INSET = id("frame_inset");
    public static final ResourceLocation BUTTON = id("button");
    public static final ResourceLocation BUTTON_HOVER = id("button_hover");
    public static final ResourceLocation BUTTON_PRIMARY = id("button_primary");
    public static final ResourceLocation BUTTON_PRIMARY_HOVER = id("button_primary_hover");
    public static final ResourceLocation BUTTON_DISABLED = id("button_disabled");
    public static final ResourceLocation BAR_FRAME = id("bar_frame");

    public static final ResourceLocation ICON_HEART = id("icon_heart");
    public static final ResourceLocation ICON_ARMOR = id("icon_armor");
    public static final ResourceLocation ICON_HUNGER = id("icon_hunger");
    public static final ResourceLocation ICON_ARCANE = id("icon_arcane");
    public static final ResourceLocation ICON_AETHER = id("icon_aether");
    public static final ResourceLocation ICON_GRAFT = id("icon_graft");
    public static final ResourceLocation ICON_CHIP = id("icon_chip");
    public static final ResourceLocation ICON_RIFT = id("icon_rift");
    public static final ResourceLocation ICON_GENE = id("icon_gene");
    public static final ResourceLocation ICON_LASER = id("icon_laser");
    public static final ResourceLocation ICON_MISSILE = id("icon_missile");
    public static final ResourceLocation ICON_HEAT = id("icon_heat");
    public static final ResourceLocation ICON_TABLE = id("icon_table");

    private static final int CORNER = 4;
    private static final int BAR_CORNER = 2;
    private static final Map<ResourceLocation, Boolean> AVAILABLE = new HashMap<>();

    private HudSkin() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", ROOT + path + ".png");
    }

    /** 资源包重载后清掉存在性缓存。 */
    public static void invalidate() {
        AVAILABLE.clear();
    }

    public static boolean exists(ResourceLocation texture) {
        return AVAILABLE.computeIfAbsent(texture,
                key -> Minecraft.getInstance().getResourceManager().getResource(key).isPresent());
    }

    /** 主面板：带切角、铆钉与顶部强调线的装甲板。 */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, 1.0F);
    }

    public static void panel(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        if (!nineSlice(g, FRAME, x, y, w, h, CORNER, alpha)) {
            fallback(g, x, y, w, h, 0xFF0E1316, 0xFF2A363C, alpha);
        }
    }

    /** 内容框：无铆钉、无强调线，用来包列表/详情这类“面板里的面板”。 */
    public static void inset(GuiGraphics g, int x, int y, int w, int h) {
        inset(g, x, y, w, h, 1.0F);
    }

    public static void inset(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        if (!nineSlice(g, FRAME_INSET, x, y, w, h, CORNER, alpha)) {
            fallback(g, x, y, w, h, 0xFF10181D, 0xFF2A363C, alpha);
        }
    }

    public static void button(GuiGraphics g, int x, int y, int w, int h,
                              boolean hovered, boolean active, float alpha) {
        button(g, x, y, w, h, hovered, active, false, alpha);
    }

    public static void button(GuiGraphics g, int x, int y, int w, int h,
                              boolean hovered, boolean active, boolean primary, float alpha) {
        ResourceLocation texture = !active ? BUTTON_DISABLED
                : primary ? (hovered ? BUTTON_PRIMARY_HOVER : BUTTON_PRIMARY)
                          : (hovered ? BUTTON_HOVER : BUTTON);
        if (!nineSlice(g, texture, x, y, w, h, CORNER, alpha)) {
            int fill = !active ? 0xFF0E1418 : primary ? (hovered ? 0xFF1B4954 : 0xFF13353F)
                    : hovered ? 0xFF22313A : 0xFF172229;
            int border = primary ? 0xFF5BC6D2 : hovered ? 0xFFD2924E : 0xFF344650;
            fallback(g, x, y, w, h, fill, border, alpha);
        }
    }

    /**
     * 仪表：底槽 + 填充 + 边框。ratio 只裁填充，框永远完整。
     *
     * @param color 填充着色（ARGB 的 RGB 部分；alpha 由 tint 控制）
     */
    public static void bar(GuiGraphics g, int x, int y, int w, int h, float ratio, int color) {
        bar(g, x, y, w, h, ratio, color, 1.0F);
    }

    public static void bar(GuiGraphics g, int x, int y, int w, int h, float ratio, int color, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        int innerW = w - 4;
        int innerH = h - 4;
        barTrack(g, x, y, w, h, alpha);
        fill(g, x + 2, y + 2, innerW, innerH, ratio, color, alpha);
        barFrame(g, x, y, w, h, alpha);
    }

    /** 仪表底槽（框内深色）。 */
    public static void barTrack(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        // 上一层的 shader color 可能是黑的；fill 的顶点色会被它乘掉，先归零到白。
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, alphaColor(0xFF05080A, alpha));
    }

    /** 只画仪表框，压在所有填充层上面。 */
    public static void barFrame(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        if (!nineSlice(g, BAR_FRAME, x, y, w, h, BAR_CORNER, alpha, false)) {
            fallback(g, x, y, w, h, 0x00000000, 0xFF2A363C, alpha);
        }
    }

    /** 只画一段着色填充，不画框；用于伤害残影/吸收盾这类叠加层。 */
    public static void fill(GuiGraphics g, int x, int y, int w, int h, float ratio, int color, float alpha) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int clipped = Mth.clamp(Math.round(w * Math.max(0.0F, Math.min(1.0F, ratio))), 0, w);
        if (clipped <= 0) {
            return;
        }
        // 纯色纵向渐变：16px 贴图在长条上平铺时，边缘像素会被最近邻采样放大成
        // 周期性色带（实机血条上表现为一条条黑/亮红竖纹），所以仪表填充不走贴图。
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableBlend();
        int top = shade(color, 1.10F);
        int bottom = shade(color, 0.55F);
        g.fillGradient(x, y, x + clipped, y + h, alphaColor(top, alpha), alphaColor(bottom, alpha));
        g.fill(x, y, x + clipped, y + 1, alphaColor(shade(color, 1.28F), alpha));
        g.fill(x, y + h - 1, x + clipped, y + h, alphaColor(shade(color, 0.46F), alpha));
    }

    private static int shade(int argb, float factor) {
        int r = Mth.clamp(Math.round(((argb >> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((argb >> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** 画 16x16 图标；size 建议 8 或 16（整数分之一，避免非整数采样）。 */
    public static boolean icon(GuiGraphics g, ResourceLocation texture, int x, int y, int size) {
        return icon(g, texture, x, y, size, 1.0F);
    }

    public static boolean icon(GuiGraphics g, ResourceLocation texture, int x, int y, int size, float alpha) {
        if (!exists(texture)) {
            return false;
        }
        RenderSystem.enableBlend();
        g.setColor(1.0F, 1.0F, 1.0F, alpha);
        g.blit(texture, x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        return true;
    }

    /** 给 ARGB 颜色换一个 alpha。 */
    public static int alphaColor(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Mth.clamp(alpha, 0.0F, 1.0F));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static boolean nineSlice(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h,
                                     int corner, float alpha) {
        return nineSlice(g, texture, x, y, w, h, corner, alpha, true);
    }

    private static boolean nineSlice(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h,
                                     int corner, float alpha, boolean drawCenter) {
        if (w < corner * 2 || h < corner * 2 || !exists(texture)) {
            return false;
        }
        RenderSystem.enableBlend();
        g.setColor(1.0F, 1.0F, 1.0F, alpha);
        int u = 16;
        int v = 16;
        int innerW = w - corner * 2;
        int innerH = h - corner * 2;
        int texInner = 16 - corner * 2;
        // 心（单次拉伸；心是平涂，不会出现可见的重复纹理）。
        // 仪表框的心本来就是透明的，直接不画，避免半透明贴图在中心叠出方块纹。
        if (drawCenter) {
            g.blit(texture, x + corner, y + corner, innerW, innerH,
                    corner, corner, texInner, texInner, u, v);
        }
        // 上下边
        g.blit(texture, x + corner, y, innerW, corner, corner, 0.0F, texInner, corner, u, v);
        g.blit(texture, x + corner, y + h - corner, innerW, corner,
                corner, 16 - corner, texInner, corner, u, v);
        // 左右边
        g.blit(texture, x, y + corner, corner, innerH, 0.0F, corner, corner, texInner, u, v);
        g.blit(texture, x + w - corner, y + corner, corner, innerH,
                16 - corner, corner, corner, texInner, u, v);
        // 四角
        g.blit(texture, x, y, corner, corner, 0.0F, 0.0F, corner, corner, u, v);
        g.blit(texture, x + w - corner, y, corner, corner,
                16 - corner, 0.0F, corner, corner, u, v);
        g.blit(texture, x, y + h - corner, corner, corner,
                0.0F, 16 - corner, corner, corner, u, v);
        g.blit(texture, x + w - corner, y + h - corner, corner, corner,
                16 - corner, 16 - corner, corner, corner, u, v);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        return true;
    }

    private static void fallback(GuiGraphics g, int x, int y, int w, int h, int fill, int border, float alpha) {
        g.fill(x, y, x + w, y + h, alphaColor(fill, alpha));
        g.fill(x, y, x + w, y + 1, alphaColor(border, alpha));
        g.fill(x, y + h - 1, x + w, y + h, alphaColor(border, alpha));
        g.fill(x, y, x + 1, y + h, alphaColor(border, alpha));
        g.fill(x + w - 1, y, x + w, y + h, alphaColor(border, alpha));
    }
}
