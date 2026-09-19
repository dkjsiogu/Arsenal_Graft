package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 回程只寻找已有安全落脚点，不以清场或覆盖建筑修复传送位置。 */
public final class RealmSafeArrival {
    private RealmSafeArrival() {}

    public static Vec3 find(ServerLevel level, BlockPos desired, Entity player) {
        for (int ring = 0; ring <= 8; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
            for (int delta = 0; delta <= 24; delta++) {
                int dy = delta % 2 == 0 ? delta / 2 : -(delta + 1) / 2;
                BlockPos feet = desired.offset(x, dy, z), floor = feet.below();
                if (level.isOutsideBuildHeight(floor) || level.isOutsideBuildHeight(feet.above()) || !level.hasChunkAt(feet)) continue;
                if (!safeFloor(level, floor) || !safeSpace(level, feet) || !safeSpace(level, feet.above())) continue;
                Vec3 point = Vec3.atBottomCenterOf(feet);
                var box = player.getDimensions(player.getPose()).makeBoundingBox(point);
                if (level.getWorldBorder().isWithinBounds(box) && level.noCollision(player, box)) return point;
            }
        }
        return null;
    }

    static boolean safeFloor(ServerLevel level, BlockPos floor) {
        var support = level.getBlockState(floor);
        return support.isFaceSturdy(level, floor, Direction.UP) && !support.is(Blocks.MAGMA_BLOCK)
                && !support.is(Blocks.CAMPFIRE) && !support.is(Blocks.SOUL_CAMPFIRE) && !support.is(Blocks.CACTUS)
                && !support.is(Blocks.POWDER_SNOW);
    }

    static boolean safeSpace(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && !state.is(Blocks.FIRE) && !state.is(Blocks.SOUL_FIRE)
                && !state.is(Blocks.SWEET_BERRY_BUSH) && !state.is(Blocks.WITHER_ROSE);
    }
}
