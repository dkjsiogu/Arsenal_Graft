package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** Client-side cache for rift core JSON assets. */
final class RiftCorePartLibrary {
    static final String MAGIC_CORE_MODULAR_SKELETON = "magic_core_modular_skeleton";

    private static final ResourceLocation DEFAULT_CORES =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_core/cores/default.json");

    private static ResourceManager loadedFrom;
    private static Library library = new Library(Map.of(), Map.of(), Map.of(), Map.of());

    private RiftCorePartLibrary() {
    }

    static void clearCache() {
        loadedFrom = null;
        library = new Library(Map.of(), Map.of(), Map.of(), Map.of());
    }

    static void render(com.arsenalgraft.rift.RiftRitualRoute.VisualSide side,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        RiftCorePartTemplate.Core core = library().cores().get(side);
        if (core == null) {
            ArsenalGraft.LOGGER.error("Missing rift core part asset: {}", side);
            return;
        }
        core.render(poseStack, buffer, packedLight);
    }

    /**
     * 方向③:渲染单个 modular resource(如 single_rune_pylon)。
     * 用于 runClientModularResourcePreview 实机里程碑验证,只画指定资源的 cuboid,不叠加整座核心动态层。
     *
     * @param localCameraPos 转换到 BER 局部空间的相机位置(与 cuboid/beam 端点同空间),
     *                       供魔法骨架的 camera-facing 光束使用。
     */
    static void renderModularResource(String name,
                                      PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                      Vec3 localCameraPos) {
        RiftCorePartTemplate.Core core = library().modularResources().get(name);
        if (core == null) {
            ArsenalGraft.LOGGER.warn("Missing modular resource: {}", name);
            return;
        }
        core.render(poseStack, buffer, packedLight);
        if (MAGIC_CORE_MODULAR_SKELETON.equals(name)) {
            RiftMagicCorePrimitiveRenderer.render(poseStack, buffer, localCameraPos);
        }
    }

    static void renderMagicModularCore(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                       Vec3 localCameraPos) {
        renderModularResource(MAGIC_CORE_MODULAR_SKELETON, poseStack, buffer, packedLight, localCameraPos);
    }

    static RiftCoreModelValidation.Metrics metrics(com.arsenalgraft.rift.RiftRitualRoute.VisualSide side) {
        return library().metrics().get(side);
    }

    static RiftCoreModelValidation.Metrics magicModularCoreMetrics() {
        return library().modularMetrics().get(MAGIC_CORE_MODULAR_SKELETON);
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
                Map<String, RiftCorePartTemplate.Core> modular =
                        RiftCorePartTemplate.parseModularResources(root);
                Map<String, RiftCoreModelValidation.Metrics> modularMetrics = new HashMap<>();
                for (Map.Entry<String, RiftCorePartTemplate.Core> entry : modular.entrySet()) {
                    modularMetrics.put(entry.getKey(), RiftCoreModelValidation.metrics(entry.getValue()));
                }
                ArsenalGraft.LOGGER.info("Loaded rift core part assets {}: {} sides, {} modular resources",
                        DEFAULT_CORES, loaded.size(), modular.size());
                return new Library(loaded, Map.copyOf(loadedMetrics), modular, Map.copyOf(modularMetrics));
            }
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to load rift core part assets: {}", DEFAULT_CORES, ex);
            return new Library(Map.of(), Map.of(), Map.of(), Map.of());
        }
    }

    private record Library(
            Map<com.arsenalgraft.rift.RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores,
            Map<com.arsenalgraft.rift.RiftRitualRoute.VisualSide, RiftCoreModelValidation.Metrics> metrics,
            Map<String, RiftCorePartTemplate.Core> modularResources,
            Map<String, RiftCoreModelValidation.Metrics> modularMetrics) {
    }
}
