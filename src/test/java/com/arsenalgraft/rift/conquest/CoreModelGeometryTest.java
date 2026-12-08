package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.model.CoreModelAsset;
import com.arsenalgraft.rift.model.CoreModelAssembly;
import com.arsenalgraft.rift.model.CoreModelGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 原模型保真、精细碰撞和既有核心存档的回归。 */
class CoreModelGeometryTest {
    @Test
    void fourOfflineCheckingOwnersLeaveSlotsForOnlineChecksAndDismantles() {
        var data = new ConquestSavedData();
        var layout = new CoreLayout(BlockPos.ZERO, RiftRitualRoute.MECHANICAL, 1, true, 0);
        var dimension = ResourceLocation.withDefaultNamespace("overworld");
        for (int i = 0; i < 6; i++) {
            var core = new CoreRecord(new UUID(0, i), dimension, BlockPos.ZERO, layout);
            core.approveDestruction();
            core.begin();
            if (i == 5) core.dismantle();
            data.addCore(core);
        }
        UUID online = new UUID(0, 4);
        var available = data.cores().stream().filter(core -> CoreBuilder.ownerAvailable(core, data, online::equals))
                .limit(4).map(CoreRecord::owner).toList();
        assertEquals(List.of(online, new UUID(0, 5)), available);
        var waiting = data.core(new UUID(0, 0), dimension);
        assertEquals(CoreRecord.Status.CHECKING, waiting.status());
        assertFalse(waiting.problem().isEmpty());
        assertTrue(CoreBuilder.ownerAvailable(waiting, data, waiting.owner()::equals));
        assertTrue(waiting.problem().isEmpty());
    }

    @Test
    void clearanceCoversTheWholeVolumeOnceAndKeepsChunkBatchesContiguous() {
        for (var route : RiftRitualRoute.values()) for (int stage = 1; stage <= 6; stage++) {
            var layout = new CoreLayout(new BlockPos(-24, -20, 40), route, stage, true, 3);
            var scan = new CoreClearance(layout);
            var bounds = layout.bounds();
            assertEquals(layout.width() * layout.width() * layout.height(), scan.volume());
            assertEquals(layout.chunks(), scan.volume() / scan.chunkVolume());
            for (int chunk = 0; chunk < layout.chunks(); chunk++) {
                BlockPos first = scan.position(chunk * scan.chunkVolume());
                BlockPos last = scan.position((chunk + 1) * scan.chunkVolume() - 1);
                assertEquals(new net.minecraft.world.level.ChunkPos(first), new net.minecraft.world.level.ChunkPos(last));
                assertEquals(new BlockPos(first.getX() + 15, (int) bounds.maxY - 1, first.getZ() + 15), last);
                assertTrue(bounds.contains(net.minecraft.world.phys.Vec3.atCenterOf(first)));
                assertTrue(bounds.contains(net.minecraft.world.phys.Vec3.atCenterOf(last)));
            }
            assertThrows(IndexOutOfBoundsException.class, () -> scan.position(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> scan.position(scan.volume()));
            assertEquals(layout.center(), layout.terminal().center());
            assertEquals(144, layout.terminal().width());
            assertEquals(3, layout.terminal().rotation());
        }
        var layout = new CoreLayout(new BlockPos(8, 60, 8), RiftRitualRoute.MECHANICAL, 1, true, 0);
        var scan = new CoreClearance(layout);
        var visited = new java.util.HashSet<BlockPos>();
        for (int index = 0; index < scan.volume(); index++) assertTrue(visited.add(scan.position(index)));
        assertEquals(scan.volume(), visited.size());
    }

    @Test
    void allStagesKeepTheOriginalModelsAndScaleEveryAxisEqually() {
        var counts = Map.of(RiftRitualRoute.MECHANICAL, 425, RiftRitualRoute.FLESH, 282, RiftRitualRoute.MAGIC, 2137);
        for (var route : RiftRitualRoute.values()) for (int stage = 1; stage <= 6; stage++) {
            var layout = new CoreLayout(new BlockPos(-24, 60, 40), route, stage, false, 0);
            var model = CoreModelAssembly.of(layout);
            var source = CoreModelAsset.original(route);
            assertEquals(counts.get(route), source.size());
            assertEquals(source.size(), model.original().size());
            for (int i = 0; i < source.size(); i++) {
                var before = source.get(i); var after = model.original().get(i);
                assertEquals(before.sx() * model.scale(), after.sx(), 1e-5);
                assertEquals(before.sy() * model.scale(), after.sy(), 1e-5);
                assertEquals(before.sz() * model.scale(), after.sz(), 1e-5);
                assertEquals(before.pitch(), after.pitch()); assertEquals(before.yaw(), after.yaw()); assertEquals(before.roll(), after.roll());
                assertEquals(before.group(), after.group()); assertEquals(before.material(), after.material());
            }
            var lowLayout = new CoreLayout(layout.center(), route, stage, true, 0);
            var low = CoreModelAssembly.of(lowLayout);
            assertEquals(model.scale() * 0.75f, low.scale(), 1e-5);
            assertTrue(low.height() < model.height());
            for (var candidate : List.of(layout, lowLayout)) {
                var assembly = CoreModelAssembly.of(candidate);
                var bounds = CoreModelGeometry.bounds(assembly.original());
                assertEquals(candidate.bodyWidth(), Math.max(bounds.getXsize(), bounds.getZsize()), 1e-4);
                assertTrue(assembly.additions().stream().anyMatch(part -> part.tags().contains("added_detail")),
                        () -> "缺少表面细节 " + candidate);
            }
            assertTrue(model.geometry().bounds().maxY < layout.height());
        }
        assertTrue(CoreModelAsset.original(RiftRitualRoute.MECHANICAL).stream()
                .anyMatch(part -> part.group().equals("world anchor pressure feet")));
        assertTrue(CoreModelAsset.original(RiftRitualRoute.MECHANICAL).stream()
                .noneMatch(part -> part.group().contains("tri-phase")));
    }

    @Test
    void rotatedBeamDoesNotFillEmptyCornersOfItsBoundingBox() {
        var part = new CoreModelAsset.Part("beam", "iron", null, Set.of(), false, false,
                0.5f, 0.5f, 0.5f, 3, 1, 0.5f, 0, 45, 0);
        var geometry = new CoreModelGeometry(List.of(part));
        assertTrue(geometry.bounds().maxX > 1 && geometry.bounds().maxZ > 1);
        assertEquals(0, geometry.mask(1, 0, 1));
        long center = geometry.mask(0, 0, 0);
        assertNotEquals(0, center); assertNotEquals(-1L, center);
        assertFalse(CoreModelGeometry.shape(center).isEmpty());
        assertEquals(center, CoreModelGeometry.rotateMask(CoreModelGeometry.rotateMask(center, 1), 3));
        assertEquals(center, geometry.occupied().get(BlockPos.ZERO.asLong()));
        assertEquals(0, geometry.mask(1, 0, 1));
    }

    @Test
    void organsAndPipesKeepTheirEmptyCornersAfterRotationAndCaching() {
        for (String tag : List.of("ellipsoid", "round_tube")) {
            var part = new CoreModelAsset.Part("curved", "bone", null, Set.of(tag), false, false,
                    0, 0, 0, 4, 6, 4, 90, 0, 0);
            var geometry = new CoreModelGeometry(List.of(part));
            assertEquals(-1L, geometry.mask(0, 0, 0));
            assertNotEquals(-1L, geometry.mask(1, 1, 1));
            assertEquals(0, geometry.mask(2, 2, 0));
            long boundary = geometry.mask(1, 1, 0);
            assertNotEquals(0, boundary);
            assertEquals(boundary, geometry.occupied().get(new BlockPos(1, 1, 0).asLong()));
            assertEquals(0, geometry.mask(2, 2, 0));
        }
        var organ = com.arsenalgraft.rift.model.CoreModelShape.ELLIPSOID;
        assertTrue(organ.contains(0, 1, 0));
        assertFalse(organ.contains(.05, 1, 0));
        assertFalse(organ.contains(0, 1.01, 0));
    }

    @Test
    void stretchedMembraneDoesNotFillTheHollowBetweenItsRaisedCorners() {
        var part = new CoreModelAsset.Part("web", "bio_tissue", null, Set.of("membrane"), false, false,
                .5f, 0, .5f, 1, 10, 1, 0, 0, 0);
        var geometry = new CoreModelGeometry(List.of(part));
        long raisedCorners = geometry.mask(0, 3, 0);
        assertNotEquals(0, raisedCorners);
        assertNotEquals(-1L, raisedCorners, "膜面上缘内凹，不能以八个格角代替内部采样");
        assertTrue(com.arsenalgraft.rift.model.CoreModelShape.MEMBRANE.contains(1, .8, 0));
        assertFalse(com.arsenalgraft.rift.model.CoreModelShape.MEMBRANE.contains(0, .8, 0));
    }

    @Test
    void modelSolidsLeaveTheEntireWalkingAndBossClearanceOpen() {
        var conflicts = new java.util.ArrayList<String>();
        for (var route : RiftRitualRoute.values()) for (int stage = 1; stage <= 6; stage++) for (boolean low : List.of(false, true)) {
            var layout = new CoreLayout(new BlockPos(-24, 60, 40), route, stage, low, 3);
            var blueprint = CoreBlueprint.create(layout);
            var geometry = CoreModelAssembly.of(layout).geometry();
            for (BlockPos pos : blueprint.clearance()) {
                BlockPos local = layout.local(pos);
                if (geometry.mask(local.getX(), local.getY(), local.getZ()) != 0) {
                    conflicts.add(route + " S" + stage + " low=" + low + " 模型侵入通路 " + local);
                    break;
                }
            }
            assertTrue(blueprint.blocks().containsValue(CoreBlueprint.Part.MODEL));
        }
        assertTrue(conflicts.isEmpty(), conflicts.toString());
    }

    @Test
    void localCoordinatesAndSubBlockMasksRotateTogetherAcrossNegativeChunks() {
        long corner = 1L;
        assertEquals(1L << 3, CoreModelGeometry.rotateMask(corner, 1));
        assertEquals(1L << 15, CoreModelGeometry.rotateMask(corner, 2));
        assertEquals(1L << 12, CoreModelGeometry.rotateMask(corner, 3));
        for (int rotation = 0; rotation < 4; rotation++) {
            var layout = new CoreLayout(new BlockPos(-24, -20, 40), RiftRitualRoute.MAGIC, 6, false, rotation);
            for (BlockPos local : List.of(new BlockPos(-72, 0, 71), new BlockPos(0, 8, -1), new BlockPos(71, 35, -72))) {
                assertEquals(local, layout.local(layout.at(local.getX(), local.getY(), local.getZ())));
            }
        }
    }

    @Test
    void modelProxyIsInvisibleAndRevisionSurvivesWithoutChangingOwnershipOrStage() {
        for (var route : RiftRitualRoute.values()) {
            var proxy = ArsenalBlocks.corePart(route, CoreBlueprint.Part.MODEL).defaultBlockState();
            assertEquals(RenderShape.INVISIBLE, proxy.getRenderShape());
            assertTrue(proxy.propagatesSkylightDown(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
            assertEquals(0, proxy.getLightBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        }
        UUID owner = UUID.randomUUID();
        var layout = new CoreLayout(new BlockPos(8, 100, 8), RiftRitualRoute.MECHANICAL, 6, true, 2);
        var core = new CoreRecord(owner, ResourceLocation.withDefaultNamespace("overworld"), layout.center(), layout);
        core.status = CoreRecord.Status.READY;
        core.builtStage = 6;
        core.modelRevision = CoreModelAssembly.REVISION;
        var saved = core.save(true);
        var loaded = CoreRecord.load(saved);
        assertEquals(owner, loaded.owner()); assertEquals(core.id(), loaded.id());
        assertEquals(layout, loaded.layout()); assertEquals(6, loaded.builtStage());
        assertEquals(CoreModelAssembly.REVISION, loaded.modelRevision());
        saved.remove("ModelRevision");
        assertEquals(0, CoreRecord.load(saved).modelRevision());

        var data = new ConquestSavedData();
        var retired = new CoreRecord(owner, core.dimension(), layout.center(), layout);
        retired.status = CoreRecord.Status.RETIRED;
        retired.placed.put(layout.center().asLong(), ResourceLocation.withDefaultNamespace("stone"));
        data.addCore(retired);
        data.addCore(core);
        assertNull(data.collisionLayout(core.dimension(), layout.center()));
        core.placed.put(layout.center().above().asLong(), ResourceLocation.withDefaultNamespace("stone"));
        var rotated = new CoreLayout(layout.center(), layout.route(), layout.stage(), true, 1);
        var rebuilt = new CoreRecord(UUID.randomUUID(), core.dimension(), rotated.center(), rotated);
        rebuilt.placed.put(layout.center().asLong(), ResourceLocation.withDefaultNamespace("stone"));
        data.addCore(rebuilt);
        assertEquals(rotated, data.collisionLayout(core.dimension(), layout.center()));
        assertEquals(layout, data.collisionLayout(core.dimension(), layout.center().above()));
    }
}
