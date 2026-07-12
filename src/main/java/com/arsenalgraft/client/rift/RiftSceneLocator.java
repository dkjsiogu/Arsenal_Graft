package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

final class RiftSceneLocator {
    private static final int AUTOSHOT_ALTAR_X_OFFSET = 0;
    private static final int AUTOSHOT_ALTAR_Z_OFFSET = 16;
    /**
     * 全量扫描(33x33x7 ≈ 7600 次 getBlockState)失败后的退避窗口:窗口内直接返回空,
     * 不再重扫。调用方(每帧渲染 / 每 tick 音景)失败置空缓存也不会引发逐帧全扫。
     */
    private static final long FAILED_SCAN_BACKOFF_TICKS = 40L;
    // 两个属性只在 JVM 启动参数里设置(全仓 grep 无 System.setProperty),读一次提为常量,
    // 避免每次调用做两遍 Properties 哈希查找。
    private static final boolean AUTOSHOT_SCENE = Boolean.getBoolean("arsenalgraft.riftAutoShot")
            || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot");

    /** 上次全量扫描失败的时刻与维度;仅客户端线程读写。 */
    private static long lastFailedScanGameTime = Long.MIN_VALUE;
    private static ResourceKey<Level> lastFailedScanDimension;

    private RiftSceneLocator() {
    }

    static BlockPos findMechanicalAltar(ClientLevel level, BlockPos center, BlockPos cached) {
        if (AUTOSHOT_SCENE) {
            BlockPos expected = center.offset(AUTOSHOT_ALTAR_X_OFFSET, 0, AUTOSHOT_ALTAR_Z_OFFSET);
            if (level.getBlockState(expected).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                return expected;
            }
        }
        // 缓存命中路径:只做一次 getBlockState 校验祭坛方块仍在。
        if (cached != null && level.getBlockState(cached).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return cached;
        }
        long gameTime = level.getGameTime();
        if (inFailureBackoff(level, gameTime)) {
            return null;
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int y = -3; y <= 3; y++) {
            for (int z = -16; z <= 16; z++) {
                for (int x = -16; x <= 16; x++) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (level.getBlockState(candidate).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                        double distance = candidate.distSqr(center);
                        if (distance < bestDistance) {
                            best = candidate.immutable();
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        if (best == null) {
            lastFailedScanGameTime = gameTime;
            lastFailedScanDimension = level.dimension();
        } else {
            lastFailedScanGameTime = Long.MIN_VALUE;
            lastFailedScanDimension = null;
        }
        return best;
    }

    private static boolean inFailureBackoff(ClientLevel level, long gameTime) {
        if (lastFailedScanDimension == null || lastFailedScanDimension != level.dimension()) {
            return false;
        }
        // gameTime 回退(换存档/重进同维度)视为窗口过期,立即允许重扫。
        return gameTime >= lastFailedScanGameTime
                && gameTime - lastFailedScanGameTime < FAILED_SCAN_BACKOFF_TICKS;
    }
}
