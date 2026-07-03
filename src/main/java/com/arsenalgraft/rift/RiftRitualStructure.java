package com.arsenalgraft.rift;

/** Server-authored snapshot of the physical rift stronghold around the core. */
public record RiftRitualStructure(
        int footprintBlocks,
        int connectedNodes,
        int vesselNodes,
        int pipelineNodes,
        int boundaryNodes,
        int hostDeploymentNodes,
        int maintenanceNodes,
        int stabilizerNodes
) {
    public static final int REQUIRED_FOOTPRINT_BLOCKS = 25;
    public static final int REQUIRED_CONNECTED_NODES = 13;
    public static final RiftRitualStructure NONE =
            new RiftRitualStructure(0, 0, 0, 0, 0, 0, 0, 0);

    public RiftRitualStructure {
        footprintBlocks = clamp(footprintBlocks, 0, 81);
        connectedNodes = clamp(connectedNodes, 0, 32);
        vesselNodes = clamp(vesselNodes, 0, 8);
        pipelineNodes = clamp(pipelineNodes, 0, 8);
        boundaryNodes = clamp(boundaryNodes, 0, 8);
        hostDeploymentNodes = clamp(hostDeploymentNodes, 0, 8);
        maintenanceNodes = clamp(maintenanceNodes, 0, 4);
        stabilizerNodes = clamp(stabilizerNodes, 0, 4);
    }

    public boolean completeStronghold() {
        return footprintBlocks >= REQUIRED_FOOTPRINT_BLOCKS
                && connectedNodes >= REQUIRED_CONNECTED_NODES
                && vesselNodes >= 1
                && pipelineNodes >= 4
                && boundaryNodes >= 4
                && hostDeploymentNodes >= 2
                && maintenanceNodes >= 1
                && stabilizerNodes >= 1;
    }

    public boolean hasAnyNodes() {
        return footprintBlocks > 0 || connectedNodes > 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
