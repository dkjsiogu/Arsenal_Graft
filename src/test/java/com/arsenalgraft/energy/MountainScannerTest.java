package com.arsenalgraft.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MountainScannerTest {
    @Test
    void relativeCoordinatesUseTheNewAnchorExactlyOnce() {
        assertEquals(new BlockPos(116, 85, -390),
                MountainScanner.relativeTarget(new BlockPos(120, 83, -400), -4, 2, 10));
        assertEquals(BlockPos.ZERO, MountainScanner.relativeTarget(BlockPos.ZERO, 0, 0, 0));
    }

    @Test
    void snapshotCodecPreservesOffsetsAndReportsActualBlockCount() {
        CompoundTag original = new CompoundTag();
        original.putInt("anchorX", 400);
        original.putInt("count", 3);
        original.putIntArray("posX", new int[]{-5, 0, 7});
        original.putIntArray("posY", new int[]{-2, 0, 1});
        original.putIntArray("posZ", new int[]{1, 0, -2});
        byte[] encoded = MountainScanner.compress(original);
        assertNotNull(encoded);
        assertEquals(original, MountainScanner.decompress(encoded));
        assertEquals(3, MountainScanner.blockCount(encoded));
        assertNotEquals(3, encoded.length);
    }

    @Test
    void emptyAndMalformedPayloadsAreRejected() {
        assertNull(MountainScanner.decompress(new byte[0]));
        assertNull(MountainScanner.decompress(new byte[]{1, 2, 3}));
        assertNull(MountainScanner.decompress(new byte[4 * 1024 * 1024 + 1]));
    }
}
