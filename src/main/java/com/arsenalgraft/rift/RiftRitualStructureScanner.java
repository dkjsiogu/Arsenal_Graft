package com.arsenalgraft.rift;

import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Scans the physical multiblock nodes connected to a rift altar. */
public final class RiftRitualStructureScanner {
    public static final BlockPos[] VESSEL_OFFSETS = {
            new BlockPos(2, 0, 0)
    };
    public static final BlockPos[] PIPELINE_OFFSETS = {
            new BlockPos(1, 0, 0),
            new BlockPos(-1, 0, 0),
            new BlockPos(0, 0, 1),
            new BlockPos(0, 0, -1)
    };
    public static final BlockPos[] BOUNDARY_OFFSETS = {
            new BlockPos(2, 0, 2),
            new BlockPos(2, 0, -2),
            new BlockPos(-2, 0, 2),
            new BlockPos(-2, 0, -2)
    };
    public static final BlockPos[] HOST_DEPLOYMENT_OFFSETS = {
            new BlockPos(0, 0, 3),
            new BlockPos(0, 0, -3)
    };
    public static final BlockPos[] MAINTENANCE_OFFSETS = {
            new BlockPos(-3, 0, 1)
    };
    public static final BlockPos[] STABILIZER_OFFSETS = {
            new BlockPos(4, 0, 0)
    };

    private RiftRitualStructureScanner() {
    }

    public static RiftRitualStructure scan(Level level, BlockPos altarPos) {
        if (level == null || altarPos == null) {
            return RiftRitualStructure.NONE;
        }
        int footprint = countFootprint(level, altarPos);
        int vessels = countNodes(level, altarPos, VESSEL_OFFSETS, ArsenalBlocks.RIFT_VESSEL.get());
        int pipelines = countNodes(level, altarPos, PIPELINE_OFFSETS, ArsenalBlocks.RIFT_PIPELINE_NODE.get());
        int boundaries = countNodes(level, altarPos, BOUNDARY_OFFSETS, ArsenalBlocks.RIFT_BOUNDARY_PYLON.get());
        int hosts = countNodes(level, altarPos, HOST_DEPLOYMENT_OFFSETS,
                ArsenalBlocks.RIFT_HOST_DEPLOYMENT_NODE.get());
        int maintenance = countNodes(level, altarPos, MAINTENANCE_OFFSETS,
                ArsenalBlocks.RIFT_MAINTENANCE_TABLE.get());
        int stabilizers = countNodes(level, altarPos, STABILIZER_OFFSETS,
                ArsenalBlocks.RIFT_STABILIZER_NODE.get());
        int connected = vessels + pipelines + boundaries + hosts + maintenance + stabilizers;
        return new RiftRitualStructure(footprint, connected, vessels, pipelines, boundaries,
                hosts, maintenance, stabilizers);
    }

    private static int countFootprint(Level level, BlockPos altarPos) {
        int count = 0;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (!level.getBlockState(altarPos.offset(x, -1, z)).isAir()) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int countNodes(Level level, BlockPos altarPos, BlockPos[] offsets, Block expected) {
        int count = 0;
        for (BlockPos offset : offsets) {
            if (level.getBlockState(altarPos.offset(offset)).is(expected)) {
                count++;
            }
        }
        return count;
    }
}
