package com.arsenalgraft.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;

/** 首次塑形只处理入口；已存在的世界和玩家建筑不会在重访时重建。 */
public final class RealmLanding {
    private RealmLanding() {}

    static void initialize(ServerLevel level, RealmRecord record) {
        var data = (ServerLevelData) level.getLevelData();
        if (data.isInitialized()) return;
        var site = record.kind() == RealmRecord.Kind.HOME
                ? new RealmLandingSite(new BlockPos(0, 80, 0), net.minecraft.core.Direction.NORTH)
                : record.source().equals(net.minecraft.world.level.Level.END.location())
                ? RealmLandingSite.end(level) : RealmLandingSite.choose(level);
        BlockPos center = site.feet();
        int radius = record.kind() == RealmRecord.Kind.HOME ? 12 : 4;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (x * x + z * z > radius * radius) continue;
            BlockPos floor = center.offset(x, -1, z);
            level.setBlock(floor, (Math.abs(x) % 6 == 0 || Math.abs(z) % 6 == 0
                    ? Blocks.SMOOTH_QUARTZ : Blocks.CALCITE).defaultBlockState(), 3);
            if ((Math.abs(x) == 6 || Math.abs(z) == 6) && x * z == 0)
                level.setBlock(floor, Blocks.SEA_LANTERN.defaultBlockState(), 3);
            for (int h = 0; h < 7; h++) level.setBlock(center.offset(x, h, z), Blocks.AIR.defaultBlockState(), 3);
            if (record.kind() == RealmRecord.Kind.HOME && x * x + z * z <= (radius - 2) * (radius - 2))
                level.setBlock(floor.below(), Blocks.AMETHYST_BLOCK.defaultBlockState(), 3);
        }
        level.setDefaultSpawnPos(center, site.forward().toYRot());
        data.setInitialized(true);
    }

    /** 通用改造材质的门框；门面由真实目标世界渲染。 */
    public static void frame(ServerLevel level, BlockPos foot) {
        for (int x = -3; x <= 2; x++) for (int y = -1; y <= 5; y++) {
            if (x != -3 && x != 2 && y != -1 && y != 5) continue;
            level.setBlockAndUpdate(foot.offset(x, y, 0),
                    (y == -1 || y == 5 ? Blocks.SMOOTH_QUARTZ : y % 2 == 0 ? Blocks.AMETHYST_BLOCK
                            : Blocks.CALCITE).defaultBlockState());
        }
        for (int x : new int[]{-3, 2}) level.setBlockAndUpdate(foot.offset(x, 5, 0), Blocks.SEA_LANTERN.defaultBlockState());
    }
}
