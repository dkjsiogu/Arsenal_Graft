package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 核心的实际空间预算，中心固定在选定区块中心。 */
public record CoreLayout(BlockPos center, RiftRitualRoute route, int stage, boolean lowCeiling, int rotation) {
    // 地面工地保持 5x5 ~ 9x9 区块（终局 144 格不拖慢清场），核心本体直接跃升为遮天蔽日级巨构（S1 即宽 104 格越界覆压工地，S6 宽 164 格凌空遮天）
    private static final int[] WIDTH = {80, 80, 112, 112, 144, 144};
    private static final int[] BODY_WIDTH = {104, 116, 128, 140, 152, 164};

    public CoreLayout {
        if (stage < 1 || stage > 6) throw new IllegalArgumentException("Core stage outside 1..6");
        center = center.immutable();
        rotation = Math.floorMod(rotation, 4);
    }

    public static BlockPos align(BlockPos seed) {
        return new BlockPos((seed.getX() & ~15) + 8, seed.getY(), (seed.getZ() & ~15) + 8);
    }

    public int width() { return WIDTH[stage - 1]; }
    public int bodyWidth() { return BODY_WIDTH[stage - 1] * (lowCeiling ? 3 : 4) / 4; }
    public int chunks() { return (width() / 16) * (width() / 16); }

    /** 本座核心所有后续成长共用的最终选址范围。 */
    public CoreLayout terminal() { return new CoreLayout(center, route, 6, lowCeiling, rotation); }

    public int height() {
        return com.arsenalgraft.rift.model.CoreModelAssembly.of(this).height();
    }

    public AABB bounds() {
        int half = width() / 2;
        return new AABB(center.getX() - half, center.getY(), center.getZ() - half,
                center.getX() + half, center.getY() + height(), center.getZ() + half);
    }

    public AABB challengeBounds() { return bounds().inflate(24, 16, 24); }

    public BlockPos at(int x, int y, int z) {
        return switch (rotation) {
            case 1 -> center.offset(-z - 1, y, x);
            case 2 -> center.offset(-x - 1, y, -z - 1);
            case 3 -> center.offset(z, y, -x - 1);
            default -> center.offset(x, y, z);
        };
    }

    /** at 的逆变换，包含围绕区块边界旋转的一格偏移。 */
    public BlockPos local(BlockPos world) {
        int x = world.getX() - center.getX(), y = world.getY() - center.getY(), z = world.getZ() - center.getZ();
        return switch (rotation) {
            case 1 -> new BlockPos(z, y, -x - 1);
            case 2 -> new BlockPos(-x - 1, y, -z - 1);
            case 3 -> new BlockPos(-z - 1, y, x);
            default -> new BlockPos(x, y, z);
        };
    }

    public BlockPos node(int index) {
        int distance = width() / 2 - 7;
        // 魔法三阶起的高层前线台抬高至 Y=5（净空 Y=5..11，严格低于 PASSAGE_HEIGHT=12 的巨构底沿，避免与遮天巨核相撞）
        int y = route == RiftRitualRoute.MAGIC && stage >= 3 && index >= 3 ? 5 : 1;
        return switch (index) {
            case 1 -> at(0, y, -distance);
            case 2 -> at(distance, y, 0);
            case 3 -> at(0, y, distance);
            case 4 -> at(-distance, y, 0);
            default -> at(0, 1, 0);
        };
    }

    public Vec3 arrival(int index) { return Vec3.atBottomCenterOf(node(index)).add(0, 0.1, 0); }
}
