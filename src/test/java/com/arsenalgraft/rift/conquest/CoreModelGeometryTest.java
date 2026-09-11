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
    }
}
