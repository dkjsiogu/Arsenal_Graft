package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Runtime client-side selector for debug rift modular previews. */
public final class RiftDebugPreviewState {
    private static volatile String modularResource = "";
    private static volatile ResourceKey<Level> dimension;
    private static volatile BlockPos altarPos;

    private RiftDebugPreviewState() {
    }

    public static String modularResourcePreview(ResourceKey<Level> currentDimension, BlockPos pos) {
        if (currentDimension == null
                || pos == null
                || modularResource.isBlank()
                || dimension == null
                || altarPos == null
                || !dimension.equals(currentDimension)
                || !altarPos.equals(pos)) {
            return "";
        }
        return modularResource;
    }

    public static void setModularResourcePreview(String resource, ResourceKey<Level> currentDimension, BlockPos pos) {
        String normalized = resource == null ? "" : resource.trim();
        if (normalized.isBlank() || currentDimension == null || pos == null) {
            clear();
            return;
        }
        modularResource = normalized;
        dimension = currentDimension;
        altarPos = pos.immutable();
    }

    public static BlockPos previewAltarPos(ResourceKey<Level> currentDimension) {
        if (currentDimension == null || dimension == null || altarPos == null || !dimension.equals(currentDimension)) {
            return null;
        }
        return altarPos;
    }

    public static void clear() {
        modularResource = "";
        dimension = null;
        altarPos = null;
    }
}
