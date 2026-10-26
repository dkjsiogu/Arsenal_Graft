package com.arsenalgraft.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves and draws the per-modification list icons under
 * {@code assets/arsenalgraft/textures/gui/modification/&lt;path&gt;.png}, keyed by the template id's
 * path. The texture set is generated offline by {@code tools/generate-modification-icons.cjs}
 * (original 30) and supplemented by {@code tools/generate-modification-icons.py} (the remaining
 * templates, run with {@code python3 tools/generate-modification-icons.py}).
 *
 * <p>Missing textures fall back to drawing nothing (the list row still shows the name), cached so a
 * template without an icon does not spam the texture manager each frame.</p>
 */
public final class ModificationIcons {

    public static final int SIZE = 16;

    /**
     * 紧凑列表/HUD 用的边长。
     *
     * <p>图标源图是 16x16 像素画，{@code blit} 走 GL_NEAREST，缩放**必须取 16 的整数分之一**，
     * 否则采样会不均匀丢行：16→10 每 8 行丢 3 行、16→12 每 4 行丢 1 行，1px 的内部细节
     * （区分 mountain_compress/deploy 的箭头、盾牌的内缘）和描边都会碎掉。
     * HUD 行高 13px、面板行高 13~14px 都放不下 16，因此紧凑档统一取 8（干净的 2:1 抽样）。</p>
     */
    public static final int COMPACT = 8;

    private static final Map<ResourceLocation, ResourceLocation> RESOLVED = new HashMap<>();

    private ModificationIcons() {
    }

    /**
     * Draws the icon for {@code templateId} at the given position and size, or nothing if no icon
     * texture exists for it.
     *
     * @return true if an icon was drawn.
     */
    public static boolean draw(GuiGraphics g, ResourceLocation templateId, int x, int y, int size) {
        if (templateId == null) {
            return false;
        }
        ResourceLocation texture = resolve(templateId);
        if (texture == null) {
            return false;
        }
        RenderSystem.enableBlend();
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF3F505A);
        ArsenalScreenStyle.border1px(g, x - 1, y - 1, size + 2, size + 2, 0xFF70818A);
        // 目标尺寸与采样区域分开；8px 档仍采样完整 16×16 图，不能裁掉右下半幅。
        g.blit(texture, x, y, size, size, 0.0F, 0.0F, SIZE, SIZE, SIZE, SIZE);
        return true;
    }

    /** 只画图标本身，不加浅色方框；HUD 里用这个，避免一排小方块像工具栏。 */
    public static boolean drawBare(GuiGraphics g, ResourceLocation templateId, int x, int y, int size) {
        if (templateId == null) {
            return false;
        }
        ResourceLocation texture = resolve(templateId);
        if (texture == null) {
            return false;
        }
        RenderSystem.enableBlend();
        g.blit(texture, x, y, size, size, 0.0F, 0.0F, SIZE, SIZE, SIZE, SIZE);
        return true;
    }

    private static ResourceLocation resolve(ResourceLocation templateId) {
        if (RESOLVED.containsKey(templateId)) {
            return RESOLVED.get(templateId);
        }
        ResourceLocation candidate = ResourceLocation.fromNamespaceAndPath(templateId.getNamespace(),
                "textures/gui/modification/" + templateId.getPath() + ".png");
        ResourceLocation resolved = textureExists(candidate) ? candidate : null;
        RESOLVED.put(templateId, resolved);
        return resolved;
    }

    private static boolean textureExists(ResourceLocation texture) {
        return Minecraft.getInstance().getResourceManager().getResource(texture).isPresent();
    }

    /** Clears the resolution cache (resource reload). */
    public static void invalidate() {
        RESOLVED.clear();
    }
}
