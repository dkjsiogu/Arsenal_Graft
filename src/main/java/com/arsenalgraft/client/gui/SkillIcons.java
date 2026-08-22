package com.arsenalgraft.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * 技能图标解析与绘制：{@code assets/arsenalgraft/textures/gui/skill/<path>.png}。
 * 与改造图标同一套离线生成政策：缺失时不画，富文本名仍然保留。
 */
public final class SkillIcons {

    private static final Map<ResourceLocation, ResourceLocation> RESOLVED = new HashMap<>();

    private SkillIcons() {
    }

    public static boolean draw(GuiGraphics g, ResourceLocation skillId, int x, int y, int size) {
        if (skillId == null) {
            return false;
        }
        ResourceLocation texture = resolve(skillId);
        if (texture == null) {
            return false;
        }
        RenderSystem.enableBlend();
        g.blit(texture, x, y, 0.0F, 0.0F, size, size, 16, 16);
        return true;
    }

    private static ResourceLocation resolve(ResourceLocation skillId) {
        if (RESOLVED.containsKey(skillId)) {
            return RESOLVED.get(skillId);
        }
        ResourceLocation candidate = ResourceLocation.fromNamespaceAndPath(skillId.getNamespace(),
                "textures/gui/skill/" + skillId.getPath() + ".png");
        ResourceLocation resolved = textureExists(candidate) ? candidate : null;
        RESOLVED.put(skillId, resolved);
        return resolved;
    }

    private static boolean textureExists(ResourceLocation texture) {
        return Minecraft.getInstance().getResourceManager().getResource(texture).isPresent();
    }

    public static void invalidate() {
        RESOLVED.clear();
    }
}
