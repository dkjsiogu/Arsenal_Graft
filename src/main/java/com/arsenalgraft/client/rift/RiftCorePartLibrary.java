package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/** Client-side cache for rift core JSON assets. */
final class RiftCorePartLibrary {
    private static final ResourceLocation DEFAULT_CORES =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_core/cores/default.json");

    private static ResourceManager loadedFrom;
    private static Library library = new Library(Map.of(), Map.of());

    private RiftCorePartLibrary() {
    }

    static void clearCache() {
        loadedFrom = null;
        library = new Library(Map.of(), Map.of());
    }

    static void render(com.arsenalgraft.rift.RiftRitualRoute.VisualSide side, RiftCuboidRenderer boxes) {
        RiftCorePartTemplate.Core core = library().cores().get(side);
        if (core == null) {
            ArsenalGraft.LOGGER.error("Missing rift core part asset: {}", side);
            return;
        }
        core.render(boxes);
    }

    static RiftCoreModelValidation.Metrics metrics(com.arsenalgraft.rift.RiftRitualRoute.VisualSide side) {
        return library().metrics().get(side);
    }

    private static Library library() {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager resourceManager = mc.getResourceManager();
        if (resourceManager != loadedFrom) {
            library = load(resourceManager);
            loadedFrom = resourceManager;
        }
        return library;
    }

    private static Library load(ResourceManager resourceManager) {
        try {
            Resource resource = resourceManager.getResourceOrThrow(DEFAULT_CORES);
            try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                Map<com.arsenalgraft.rift.RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> loaded =
                        RiftCorePartTemplate.parse(root);
                RiftCoreModelValidation.requireCompleteDefaultCore(loaded);
                EnumMap<com.arsenalgraft.rift.RiftRitualRoute.VisualSide,
                        RiftCoreModelValidation.Metrics> loadedMetrics =
                        new EnumMap<>(com.arsenalgraft.rift.RiftRitualRoute.VisualSide.class);
                for (Map.Entry<com.arsenalgraft.rift.RiftRitualRoute.VisualSide,
                        RiftCorePartTemplate.Core> entry : loaded.entrySet()) {
                    loadedMetrics.put(entry.getKey(), RiftCoreModelValidation.metrics(entry.getValue()));
                }
                ArsenalGraft.LOGGER.info("Loaded rift core part assets {}: {} sides",
                        DEFAULT_CORES, loaded.size());
                return new Library(loaded, Map.copyOf(loadedMetrics));
            }
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to load rift core part assets: {}", DEFAULT_CORES, ex);
            return new Library(Map.of(), Map.of());
        }
    }

    private record Library(
            Map<com.arsenalgraft.rift.RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores,
            Map<com.arsenalgraft.rift.RiftRitualRoute.VisualSide, RiftCoreModelValidation.Metrics> metrics) {
    }
}
