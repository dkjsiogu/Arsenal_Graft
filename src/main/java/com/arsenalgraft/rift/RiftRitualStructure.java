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

    // ==================== 软数值(生存平衡) ====================
    // 外设不设启动门槛,而是各管一个机制数值;校准原则:满配 = 现状数值(1.0×),
    // 这样既有 autoshot 验收场景(全满配)行为不变。标准位数:管线/界桩 ×4、容器/维护台/稳相器 ×1。

    /** 抽取速率与容器充能倍率:管线把维度力量导入据点。0 根 0.4×,满 4 根 1.0×。 */
    public float extractionMultiplier() {
        return 0.4F + 0.15F * Math.min(pipelineNodes, 4);
    }

    /** 维度反击威胁倍率:界桩把反击压力压回基准。0 根 1.5×,满 4 根 1.0×。 */
    public float threatMultiplier() {
        return 1.5F - 0.125F * Math.min(boundaryNodes, 4);
    }

    /** 单次收取上限倍率:容器在位一次能取走全额。0 个 0.5×,满(标准位 1 个)1.0×。 */
    public float claimMultiplier() {
        return 0.5F + 0.5F * Math.min(vesselNodes, 1);
    }

    /** 维护修复量倍率:无维护台时抢修效率减半。 */
    public float maintenanceMultiplier() {
        return 0.5F + 0.5F * Math.min(maintenanceNodes, 1);
    }

    /** 稳相器在位时 Governor 稳定窗口保持现状,缺失时减半。 */
    public boolean hasStabilizer() {
        return stabilizerNodes >= 1;
    }

    /**
     * 据点能整合的宿主数上限:每座部署点接两名宿主。
     *
     * <p>部署点是宿主接入镇守链路的锚点——没有部署点,附近的宿主只是站在那里的实体,
     * 不计入据点。标准两座的容量(4)高于验收场景的宿主数,因此满配行为与历史一致。
     */
    public int hostCapacity() {
        return Math.min(32, hostDeploymentNodes * 2);
    }

    public boolean hasAnyNodes() {
        return footprintBlocks > 0 || connectedNodes > 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
