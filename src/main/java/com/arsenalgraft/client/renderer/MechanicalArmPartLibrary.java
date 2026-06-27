package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
final class MechanicalArmPartLibrary {
    private static final ResourceLocation DEFAULT_PARTS =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "mechanical_arm/parts/default.json");

    private static ResourceManager loadedFrom;
    private static Map<String, MechanicalArmPartTemplate> templates = Map.of();

    private MechanicalArmPartLibrary() {}

    static void clearCache() {
        loadedFrom = null;
        templates = Map.of();
    }

    static void render(String templateName, MechanicalArmCuboidRenderer boxes,
                       MechanicalArmPartTemplate.Variables variables) {
        MechanicalArmPartTemplate template = templates().get(templateName);
        if (template == null) {
            ArsenalGraft.LOGGER.error("Missing mechanical arm part template: {}", templateName);
            return;
        }
        template.render(boxes, variables);
    }

    private static Map<String, MechanicalArmPartTemplate> templates() {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager resourceManager = mc.getResourceManager();
        if (resourceManager != loadedFrom) {
            templates = load(resourceManager);
            loadedFrom = resourceManager;
        }
        return templates;
    }

    private static Map<String, MechanicalArmPartTemplate> load(ResourceManager resourceManager) {
        try {
            Resource resource = resourceManager.getResourceOrThrow(DEFAULT_PARTS);
            try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                Map<String, MechanicalArmPartTemplate> loaded = MechanicalArmPartTemplate.parse(root);
                ArsenalGraft.LOGGER.debug("Loaded mechanical arm part templates {}: {} entries",
                        DEFAULT_PARTS, loaded.size());
                return loaded;
            }
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to load mechanical arm part templates: {}", DEFAULT_PARTS, ex);
            return Map.of();
        }
    }
}
