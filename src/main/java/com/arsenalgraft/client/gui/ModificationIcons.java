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
        g.blit(texture, x, y, 0.0F, 0.0F, size, size, SIZE, SIZE);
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
