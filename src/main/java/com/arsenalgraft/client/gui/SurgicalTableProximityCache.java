package com.arsenalgraft.client.gui;

import com.arsenalgraft.block.ClinicalSurgicalTableBlock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 客户端手术台邻近判定缓存：按维度、玩家方块坐标与 5-tick 窗口复用结果，
 * 避免终端顶栏、工坊按钮与状态提示每帧重复扫描周围方块；切世界或登出时清空。
 */
public final class SurgicalTableProximityCache {
    private static Level cachedLevel;
    private static BlockPos cachedPosition;
    private static long cachedBucket;
    private static boolean nearby;

    private SurgicalTableProximityCache() {}

    public static boolean isNearby(LocalPlayer player) {
        Level level = player.level();
        BlockPos position = player.blockPosition();
        long bucket = level.getGameTime() / 5;
        if (level != cachedLevel || bucket != cachedBucket || !position.equals(cachedPosition)) {
            nearby = ClinicalSurgicalTableBlock.hasNearbyTable(player, ClinicalSurgicalTableBlock.SURGERY_LINK_RADIUS);
            cachedLevel = level;
            cachedPosition = position;
            cachedBucket = bucket;
        }
        return nearby;
    }

    public static void clear() {
        cachedLevel = null;
        cachedPosition = null;
    }
}
