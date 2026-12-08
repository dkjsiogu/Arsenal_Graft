package com.arsenalgraft.rift.model;

import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/** 碰撞代理从核心布局定位公共模型，不需要方块实体或逐块同步几何。 */
public final class CoreModelCollision {
    private static volatile ClientLayouts client = new ClientLayouts("", List.of());

    private CoreModelCollision() {}

    public static void acceptClient(CompoundTag snapshot) {
        List<CoreLayout> layouts = new ArrayList<>();
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            CompoundTag core = (CompoundTag) entry;
            if (core.getInt("PlacedCount") > 0 && !CoreRecord.Status.RETIRED.name().equals(core.getString("Status"))) {
                layouts.add(CoreRecord.loadLayout(core.getCompound("Layout")));
            }
        }
        client = new ClientLayouts(snapshot.getString("Dimension"), List.copyOf(layouts));
    }

    public static void clearClient() { client = new ClientLayouts("", List.of()); }

    public static VoxelShape shape(BlockGetter world, BlockPos pos) {
        CoreLayout layout = null;
        if (world instanceof ServerLevel level) {
            layout = ConquestSavedData.get(level.getServer()).collisionLayout(level.dimension().location(), pos);
        } else if (world instanceof Level level && level.isClientSide) {
            Vec3 point = Vec3.atCenterOf(pos);
            ClientLayouts view = client;
            if (view.dimension.equals(level.dimension().location().toString())) {
                for (CoreLayout candidate : view.layouts) {
                    if (candidate.bounds().contains(point)) { layout = candidate; break; }
                }
            }
        }
        if (layout == null) return Shapes.block();
        BlockPos local = layout.local(pos);
        long mask = CoreModelAssembly.of(layout).geometry().mask(local.getX(), local.getY(), local.getZ());
        return CoreModelGeometry.shape(CoreModelGeometry.rotateMask(mask, layout.rotation()));
    }

    private record ClientLayouts(String dimension, List<CoreLayout> layouts) {}
}
