package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 界门仅占用现有净空与稳定地面，开门不清除原世界的方块或容器。 */
public record RealmGatePlacement(BlockPos feet, Direction normal) {
    public Vec3 center() { return Vec3.atBottomCenterOf(feet).add(0, 2.5, 0); }
    public Vec3 vector() { return Vec3.atLowerCornerOf(normal.getNormal()); }

    public static RealmGatePlacement source(ServerPlayer player) {
        Direction forward = player.getDirection();
        var desired = player.blockPosition().relative(forward, 5);
        var result = around(player.serverLevel(), desired, forward.getOpposite(), 2);
        if (result != null && player.serverLevel().mayInteract(player, result.feet)) return result;
        return null;
    }

    public static RealmGatePlacement around(ServerLevel level, BlockPos desired, Direction normal, int radius) {
        for (int ring = 0; ring <= radius; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                var candidate = new RealmGatePlacement(desired.offset(x, dy, z), normal);
                if (candidate.clear(level)) return candidate;
            }
        }
        return null;
    }

    public boolean clear(ServerLevel level) {
        if (feet.getY() < level.getMinBuildHeight() + 1 || feet.getY() + 6 >= level.getMaxBuildHeight()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, 0, -3), feet.offset(3, 0, 3)))
            if (!level.hasChunkAt(pos)) return false;
        Direction side = normal.getClockWise();
        for (int across = -2; across <= 2; across++) for (int depth = -2; depth <= 2; depth++) {
            BlockPos floor = feet.relative(side, across).relative(normal, depth).below();
            if (!RealmSafeArrival.safeFloor(level, floor)) return false;
            for (int height = 1; height <= 6; height++)
                if (!RealmSafeArrival.safeSpace(level, floor.above(height))) return false;
        }
        Vec3 center = Vec3.atBottomCenterOf(feet);
        AABB box = new AABB(center.x - 2.45, center.y, center.z - 2.45,
                center.x + 2.45, center.y + 5.8, center.z + 2.45);
        return level.getWorldBorder().isWithinBounds(box) && level.noCollision(box);
    }
}
