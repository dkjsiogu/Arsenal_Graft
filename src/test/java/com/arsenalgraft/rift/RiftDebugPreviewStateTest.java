package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RiftDebugPreviewStateTest {
    @AfterEach
    void tearDown() {
        RiftDebugPreviewState.clear();
    }

    @Test
    void previewOnlyAppliesToSelectedAltarPosition() {
        BlockPos debugAltar = new BlockPos(10, 64, 20);
        BlockPos normalAltar = debugAltar.offset(1, 0, 0);

        RiftDebugPreviewState.setModularResourcePreview(" cuboid_solid_diagnostic_strip ",
                Level.OVERWORLD, debugAltar);

        assertEquals("cuboid_solid_diagnostic_strip",
                RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, debugAltar));
        assertEquals("", RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, normalAltar));
    }

    @Test
    void previewOnlyAppliesToSelectedDimension() {
        BlockPos debugAltar = new BlockPos(10, 64, 20);

        RiftDebugPreviewState.setModularResourcePreview("cuboid_solid_diagnostic_strip",
                Level.OVERWORLD, debugAltar);

        assertEquals("cuboid_solid_diagnostic_strip",
                RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, debugAltar));
        assertEquals("", RiftDebugPreviewState.modularResourcePreview(Level.NETHER, debugAltar));
    }

    @Test
    void blankResourceClearsDebugPreview() {
        BlockPos debugAltar = new BlockPos(10, 64, 20);
        RiftDebugPreviewState.setModularResourcePreview("cuboid_solid_diagnostic_strip",
                Level.OVERWORLD, debugAltar);

        RiftDebugPreviewState.setModularResourcePreview(" ", Level.OVERWORLD, debugAltar);

        assertEquals("", RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, debugAltar));
    }

    @Test
    void nullPositionCannotEnableGlobalPreview() {
        BlockPos normalAltar = new BlockPos(10, 64, 20);

        RiftDebugPreviewState.setModularResourcePreview("cuboid_solid_diagnostic_strip",
                Level.OVERWORLD, null);

        assertEquals("", RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, normalAltar));
    }

    @Test
    void nullDimensionCannotEnableGlobalPreview() {
        BlockPos normalAltar = new BlockPos(10, 64, 20);

        RiftDebugPreviewState.setModularResourcePreview("cuboid_solid_diagnostic_strip",
                null, normalAltar);

        assertEquals("", RiftDebugPreviewState.modularResourcePreview(Level.OVERWORLD, normalAltar));
    }
}
