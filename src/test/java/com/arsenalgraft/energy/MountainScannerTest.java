package com.arsenalgraft.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MountainScannerTest {
    @Test
    void deployPreflightsAllSlicesAndRollsBackOnMidBuildConflict() {
        BlockState stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        WorldBorder border = new WorldBorder();
        LevelAccessor level = (LevelAccessor) Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(),
                new Class<?>[]{LevelAccessor.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "holderLookup" -> BuiltInRegistries.BLOCK.asLookup();
                    case "isOutsideBuildHeight" -> false;
                    case "hasChunk" -> true;
                    case "getWorldBorder" -> border;
                    case "getBlockState" -> blocks.getOrDefault((BlockPos) args[0], air);
                    case "setBlock" -> {
                        blocks.put((BlockPos) args[0], (BlockState) args[1]);
                        yield true;
                    }
                    default -> throw new AssertionError(method);
                });
        CompoundTag snapshot = new CompoundTag();
        CompoundTag palette = new CompoundTag();
        palette.put("0", NbtUtils.writeBlockState(stone));
        snapshot.put("palette", palette);
        snapshot.putInt("count", 4);
        snapshot.putIntArray("posX", new int[]{0, 1, 2, 3});
        for (String key : new String[]{"posY", "posZ", "indices"}) snapshot.putIntArray(key, new int[4]);
        byte[] bytes = MountainScanner.compress(snapshot);
        AtomicInteger charged = new AtomicInteger();
        var job = new MountainScanner.Deployment(level, BlockPos.ZERO, bytes, () -> true, charged::set);
        job.advance(2);
        assertTrue(blocks.isEmpty());
        job.advance(2);
        assertEquals(stone, blocks.get(BlockPos.ZERO));
        assertEquals(0, charged.get());
        BlockPos obstacle = BlockPos.ZERO.east(3);
        blocks.put(obstacle, dirt);
        while (!job.done) job.advance(1);
        assertEquals(0, charged.get());
        assertEquals(dirt, blocks.get(obstacle));
        for (int x = 0; x < 3; x++) assertEquals(air, blocks.get(BlockPos.ZERO.east(x)));
        blocks.clear();
        var open = new MountainScanner.Deployment(level, BlockPos.ZERO, bytes, () -> true, charged::set);
        open.advance(4);
        assertTrue(open.done);
        assertEquals(4, charged.get());
    }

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
        String digest = MountainScanner.digest(encoded);
        assertEquals(64, digest.length());
        assertEquals(digest, MountainScanner.digest(encoded.clone()));
        byte[] mutated = encoded.clone();
        mutated[0] ^= 0x5A;
        assertNotEquals(digest, MountainScanner.digest(mutated));
    }

    @Test
    void newSnapshotsUseGzipAndOldDeflatedSnapshotsStillLoad() throws IOException {
        CompoundTag original = new CompoundTag();
        original.putInt("count", 57_777);
        original.putIntArray("indices", new int[]{1, 2, 1});
        byte[] current = MountainScanner.compress(original);
        assertNotNull(current);
        assertEquals(0x1f, Byte.toUnsignedInt(current[0]));
        assertEquals(0x8b, Byte.toUnsignedInt(current[1]));

        ByteArrayOutputStream legacy = new ByteArrayOutputStream();
        try (DeflaterOutputStream outer = new DeflaterOutputStream(legacy)) {
            NbtIo.writeCompressed(original, outer);
        }
        assertEquals(original, MountainScanner.decompress(legacy.toByteArray()));
        assertEquals(57_777, MountainScanner.blockCount(legacy.toByteArray()));
    }

    @Test
    void emptyAndMalformedPayloadsAreRejected() {
        assertNull(MountainScanner.decompress(new byte[0]));
        assertNull(MountainScanner.decompress(new byte[]{1, 2, 3}));
        assertNull(MountainScanner.decompress(new byte[4 * 1024 * 1024 + 1]));
    }
}
