package com.arsenalgraft.client.rift;

/**
 * 镇守视觉的验收录制开关。
 *
 * <p>渲染器需要知道"现在要不要录验收帧",但它们不该为此依赖 {@code RiftAcceptanceAutoShot}——
 * 那是验收脚手架,而依赖方向反了会把 6 个生产渲染器钉死在测试代码上,
 * 也让脚手架无法从发布 jar 里剥离。
 *
 * <p>开关本身只是几个系统属性,下沉到这里之后两边都读同一份事实。
 */
public final class RiftVisualValidationSwitch {
    private static final boolean ENABLED =
            Boolean.getBoolean("arsenalgraft.riftAutoShot")
                    || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot")
                    || Boolean.getBoolean("arsenalgraft.magicCoreVisualShot")
                    || !System.getProperty("arsenalgraft.modularResourcePreview", "").isBlank();

    private RiftVisualValidationSwitch() {
    }

    /**
     * 验收录制是否启用。生产路径用它短路各 {@code recordGlobal} 调用,
     * 避免每帧分配 Frame record;autoshot 模式下恒真,录制与断言行为不变。
     */
    public static boolean recordingEnabled() {
        return ENABLED;
    }
}
