package com.arsenalgraft.rift.conquest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** 按区块连续扫描实际侵占体积；只保存游标，不分配数百万个坐标。 */
public final class CoreClearance {
    private final int minX, minY, minZ, chunksWide, chunkVolume, volume;

    public CoreClearance(CoreLayout layout) {
        AABB bounds = layout.bounds();
        minX = (int) bounds.minX;
        minY = (int) bounds.minY;
        minZ = (int) bounds.minZ;
        chunksWide = layout.width() / 16;
        chunkVolume = 256 * (int) bounds.getYsize();
        volume = chunksWide * chunksWide * chunkVolume;
    }

    public int volume() { return volume; }
    public int chunkVolume() { return chunkVolume; }

    /** 从持久游标定位方块；相邻区块不会因按整层遍历而反复加载。 */
    public BlockPos position(int index) {
        java.util.Objects.checkIndex(index, volume);
        int chunk = index / chunkVolume, local = index % chunkVolume;
        return new BlockPos(minX + (chunk % chunksWide) * 16 + (local & 15),
                minY + (local >> 8), minZ + (chunk / chunksWide) * 16 + (local >> 4 & 15));
    }
}
